# Chốt kiến trúc code và tech stack M2

Người đề xuất: TV1 · 10/11/2026 · Trạng thái: **đề xuất, chờ nhóm chốt ở T36**

Tài liệu này chọn công nghệ cho phần hiện thực M2 (module ghi nhận sự kiện chấm công), giải thích vì sao chọn phương án này mà không chọn phương án khác, và ghi rõ báo cáo M1 đã nói gì về từng điểm. Nguyên tắc chung: **không mở lại quyết định báo cáo đã chốt**. Chỉ chọn thêm những gì báo cáo chưa nói, và chọn phương án rẻ nhất mà vẫn chứng minh được kiến trúc.

## 1. Báo cáo M1 đã chốt những gì

| Điểm | Báo cáo nói gì | Ở đâu |
|---|---|---|
| Kiểu kiến trúc | **Service-based**, 80/100. Modular Monolith xếp thứ 2 (76), Event-driven 72, Microservices và Space-based 71, Layered 63 | Mục 5, ADR-01 |
| Container | Web Portal, Kiosk, **Core Service** (trung tâm), **Edge Service** (mỗi nhà máy), PostgreSQL, RabbitMQ | Mục 6, sơ đồ container |
| Stack | **Spring Boot, React, PostgreSQL, RabbitMQ, Docker Compose**, chọn theo kỹ năng thành viên | RB-08 (Mục 1) |
| Ngân sách | Không có ngân sách hạ tầng, demo chạy trên 1 laptop bằng Docker Compose | RB-09 |
| Edge → trung tâm | RabbitMQ, transactional outbox ở edge, publisher confirm, Shovel qua VPN, consumer chống trùng theo `eventId`. Đã loại REST đồng bộ, Kafka, replication PostgreSQL | ADR-07 |
| Kiosk → edge | HTTP trong LAN, gửi lô tối đa 100 sự kiện, edge trả danh sách `eventId` đã nhận | ADR-07, UC-23, Mục 6 |
| Outbox kiosk | IndexedDB của trình duyệt | Mục 7, bảng demo vs thật |
| **Demo** | **Một container `backend` (8080) đóng cả vai edge lẫn trung tâm**, dùng chung 1 PostgreSQL và 1 RabbitMQ. Muốn thử edge → trung tâm thì chạy thêm 1 container `backend` với vai edge | Mục 7.x "Môi trường demo" |
| Package backend | `identity`, `qr`, `gate`, `attendance`, `reporting`, `integration.hr`, `audit` | `code/backend/README.md` |
| Dependency Inversion | `TurnstileGateway`, `HrPayrollClient` là interface, đổi qua lại giữa mock và hệ thống thật | Mục 9, `code/README.md` |

Báo cáo **không nói** về: phiên bản Java/Spring, cách tổ chức code bên trong service, định dạng QR, xác thực, hợp đồng API, cơ chế đẩy trạng thái cho trang mô phỏng cổng, công cụ test và đo tải, CI. Mục 2 bên dưới chọn các điểm này.

## 2. Quyết định

### 2.1. Kiến trúc code: một codebase, hai vai (profile `core` và `edge`)

**Chọn:** Một project Spring Boot `code/backend`, chia package theo domain, chạy được ở hai vai bằng Spring profile:

- `edge`: Device API cho kiosk (nhận lô sự kiện, kiểm tra mã đã dùng giữa các kiosk, phát public key và danh sách thu hồi), lưu sự kiện kèm bảng outbox trong cùng giao dịch, publish lên RabbitMQ.
- `core`: đăng nhập, ký QR Ed25519, consumer sự kiện từ RabbitMQ (chống trùng theo `eventId`), audit, các API cho web portal.
- Demo mặc định: bật **cả hai profile trong 1 container**, đúng như Mục 7 đã viết. Muốn demo edge → trung tâm thì chạy thêm container thứ hai với `SPRING_PROFILES_ACTIVE=edge`, không phải viết thêm code.

Ranh giới giữa các module được **kiểm tra bằng test** (Spring Modulith `verify()` hoặc ArchUnit): `attendance` không được gọi thẳng vào bên trong `qr`, phía edge không được truy cập bảng của core. Chạy `mvn verify` mà vi phạm thì CI đỏ.

**Không chọn:**

| Phương án | Vì sao không |
|---|---|
| Maven multi-module, 2 app riêng (`core-service`, `edge-service`) + module chung | Đúng chữ "service" hơn, nhưng gấp đôi cấu hình (2 `pom`, 2 Dockerfile, 2 security config) cho 6 người trong 3 tuần. Báo cáo Mục 7 đã viết demo dùng 1 container đóng 2 vai, nên làm 2 app là đi ngược báo cáo và tốn thêm khoảng nửa ngày mà không chứng minh thêm điều gì |
| Một app thuần modular monolith, bỏ vai edge | Rẻ nhất, nhưng mất phần edge → trung tâm của ADR-01/ADR-07 và mâu thuẫn với kiểu Service-based đã chọn |
| Microservices (mỗi package 1 service) | ADR-01 đã loại vì chi phí vận hành; tải chỉ khoảng 1.600 sự kiện/30 phút |

**Đánh đổi phải ghi trong báo cáo:** vì edge và core chung codebase, ranh giới giữa chúng dựa vào test kiến trúc chứ không phải ranh giới mạng. Điều này chấp nhận được vì khi triển khai thật, chúng vẫn là 2 tiến trình trên 2 máy (ADR-06); cái chung chỉ là mã nguồn.

**Bổ sung khi làm T40 (11/11):** edge cần public key, sổ kiosk và danh sách nhân viên bị thu hồi, vốn thuộc core. Để edge không đọc bảng `core`, core gửi **ảnh chụp cấu hình** xuống edge qua RabbitMQ (module `edgesync`): exchange fanout `tmc.edge-config`, mỗi edge một queue chỉ giữ bản mới nhất, gửi khi khởi động, sau mỗi thay đổi và mỗi 60 giây; mỗi ảnh chụp mang `epoch` (UUID của database core) và `version`; edge áp bản có `epoch` khác bản đang giữ hoặc `version` lớn hơn, nên reset database core không làm edge kẹt ở cấu hình cũ. Đây là chiều ngược lại của ADR-07, không thêm hạ tầng mới. Không chọn cho edge đọc thẳng `core.*` (hỏng khi tách máy theo ADR-06) hay gọi REST đồng bộ sang core (edge phụ thuộc core còn sống).

**Bên trong mỗi module:** chỉ `qr` và `attendance` (2 module code thật ở M2) chia theo kiểu ports & adapters nhẹ:

```
attendance/
  api/            # controller, DTO (adapter vào)
  application/    # use case: IngestEventBatch, DetectDuplicateScan
  domain/         # AttendanceEvent, EventId, quy tắc chống trùng (không import Spring)
  infrastructure/ # JPA/JDBC repository, RabbitMQ publisher (adapter ra)
```

Các module khác (`identity`, `gate`, `audit`) chỉ cần controller + service + repository. `reporting` và `integration.hr` chỉ là interface và mô tả trong báo cáo. Không áp hexagonal cho mọi thứ, vì phần chỉ có CRUD thì thêm lớp chỉ tốn công. Cách chia này cũng là bằng chứng có sẵn cho T60/T61 (SOLID theo lớp thật): `domain` không phụ thuộc framework (DIP), mỗi use case một lớp (SRP), `TurnstileGateway`/`EventPublisher` là interface (DIP, OCP).

### 2.2. Ngôn ngữ và framework

| Chọn | Không chọn | Vì sao |
|---|---|---|
| **Java 21 LTS** | Java 25 LTS, Java 17 | Máy đã có JDK 21, image Docker `eclipse-temurin:21` phổ biến. Có virtual threads. Java 25 mới hơn nhưng chưa cài và không có lợi ích cụ thể cho M2. Java 17 thì thiếu virtual threads |
| **Spring Boot 4.1.x** (bản ổn định mới nhất hiện là 4.1.2) | Spring Boot 3.5 | 3.5 đã hết hỗ trợ bản miễn phí giữa năm 2026. Mở project mới trên bản hết hỗ trợ thì không có lý do. Spring Initializr mặc định đã là 4.x. Lưu ý: tài liệu trên mạng phần lớn viết cho 3.x, khác chủ yếu ở Jackson 3 và một số tên package. Nếu nhóm gặp khó thì lùi về 3.5 cũng không ảnh hưởng kiến trúc |
| **Spring MVC + virtual threads** | WebFlux (reactive) | Tải nhỏ; MVC dễ đọc, dễ test, cả nhóm quen. Bật `spring.threads.virtual.enabled=true` là đủ cho I/O chờ DB/broker |
| **Maven + Maven Wrapper** (`mvnw`) | Gradle | README và tiêu chí T40 đã ghi `mvn verify`. Có `mvnw` thì máy không cần cài sẵn Maven (máy TV1 hiện chưa cài) |

### 2.3. QR động và chữ ký

| Chọn | Không chọn | Vì sao |
|---|---|---|
| **Ed25519 có sẵn trong JDK** (`KeyPairGenerator.getInstance("Ed25519")`), kiosk xác minh bằng **WebCrypto**, `@noble/ed25519` (khoảng 4 KB) cho trình duyệt cũ | BouncyCastle; HMAC | JDK hỗ trợ EdDSA từ Java 15, không cần thêm thư viện. HMAC buộc kiosk giữ secret (rủi ro reviewer đã nêu); TV1 đã chốt Ed25519 ngày 06/11 |
| **Payload gọn tự định nghĩa:** `v1.<base64url(payload)>.<base64url(sig)>`, payload = `employeeId, timeStep, keyVersion, nonce` dạng nhị phân (khoảng 100 ký tự) | JWT/JWS | JWT có header JSON và tên trường nên dài gấp 2–3 lần, làm QR dày hơn và webcam/điện thoại khó đọc. JWT còn có rủi ro nhầm thuật toán (`alg`). Định dạng tự định nghĩa có số phiên bản `v1` để đổi sau |
| Khóa riêng nằm ở core (file PKCS#8 mount qua volume, không commit), public key + `keyVersion` phát cho kiosk qua `GET /api/kiosk/keys` | Lưu khóa trong DB | Đơn giản nhất mà vẫn tách khóa khỏi image. Triển khai thật thì nêu HSM/KMS trong báo cáo, không làm |

### 2.4. Dữ liệu

| Chọn | Không chọn | Vì sao |
|---|---|---|
| **PostgreSQL 16** (RB-08) | — | Đã chốt |
| **Flyway** quản lý schema | `ddl-auto=update` của Hibernate | Schema có phiên bản, review được trong PR, chạy lại giống nhau trên CI và Testcontainers |
| **Spring Data JPA** cho bảng cấu hình (employee, kiosk, key) + **`JdbcClient`** cho ghi sự kiện: `INSERT ... ON CONFLICT (event_id) DO NOTHING RETURNING event_id` | Chỉ dùng JPA cho mọi thứ | Chống trùng nằm ở ràng buộc `UNIQUE` của DB nên đúng cả khi 2 request chạy song song. Một câu SQL vừa ghi vừa trả về `eventId` mới, đúng thứ ADR-07 cần để trả ack cho kiosk. Làm bằng JPA phải `find` rồi `save` nên vẫn có race |
| **Transactional outbox** ở edge: lưu sự kiện + dòng outbox trong 1 giao dịch, job publish có publisher confirm | Publish thẳng lên RabbitMQ trong request | ADR-07 đã mô tả đúng cách này. Publish thẳng thì có thể ghi DB xong mà mất message, hoặc ngược lại |

### 2.5. Messaging

**Chọn:** RabbitMQ 3.13 + Spring AMQP (ADR-07, RB-08): queue durable, message persistent, dead-letter queue cho sự kiện sai định dạng. Demo 1 broker; Shovel chỉ cấu hình khi chạy container edge thứ hai.

**Không chọn:** Kafka (ADR-07 đã loại vì quá nặng so với tải). Spring Modulith event publication registry: có thể dùng cho sự kiện nội bộ trong core, nhưng không thay được RabbitMQ ở chặng edge → trung tâm.

### 2.6. API và hợp đồng (T39)

| Chọn | Không chọn | Vì sao |
|---|---|---|
| **Contract-first**: `docs/api/openapi.yaml` viết tay, review trong PR T39 | Code-first (sinh spec từ controller) | Backend, kiosk và web portal làm song song từ ngày 11/11. Phải có hợp đồng trước thì 3 bên mới không chờ nhau. Tiêu chí T39 cũng ghi "backend và kiosk dùng chung" |
| **springdoc-openapi** hiện Swagger UI khi chạy | — | Có ngay trang thử API khi demo và khi viết báo cáo |
| **openapi-typescript** sinh type cho kiosk/web portal (0 KB lúc chạy) | openapi-generator sinh client đầy đủ | Chỉ cần type; client sinh ra nặng và khó đọc. `fetch` + type là đủ |
| Lỗi theo **RFC 9457 Problem Details** (`ProblemDetail` có sẵn trong Spring) | Tự đặt format lỗi | Có sẵn, chuẩn, kiosk đọc được `type` để hiện đúng lý do từ chối |

### 2.7. Xác thực

| Ai | Chọn | Không chọn | Vì sao |
|---|---|---|---|
| Nhân viên (web portal) | **Session cookie HttpOnly** của Spring Security, đăng nhập bằng mã NV + mật khẩu | JWT tự quản; SSO/Keycloak | Không SSO đã chốt. Web portal gọi API qua proxy cùng origin nên cookie dùng được, không phải lưu token trong JavaScript. Keycloak tốn thêm 1 container và nhiều ngày cấu hình |
| Kiosk (thiết bị) | **API key theo thiết bị** gửi qua header, kiểm tra ở Device API, thu hồi được | mTLS | Đủ để demo kiosk bị thu hồi (T49). mTLS là phương án cho triển khai thật, chỉ nêu trong báo cáo |
| Phân quyền | Vai trò `EMPLOYEE`, `GUARD`, `ADMIN` + `@PreAuthorize` | RBAC động lưu DB | ADR-09 mô tả RBAC đầy đủ; M2 chỉ cần đủ cho module được code |

### 2.8. Đẩy trạng thái realtime

**Chọn:** **SSE** (`SseEmitter`) cho trang mô phỏng cổng và bảng điều khiển demo. Luồng dữ liệu chỉ một chiều server → trình duyệt, chạy trên HTTP thường, trình duyệt tự kết nối lại.

**Không chọn:** WebSocket (cần 2 chiều thì mới đáng, thêm STOMP/cấu hình). Polling 1 giây giữ làm phương án dự phòng nếu SSE gặp vấn đề qua proxy.

### 2.9. Frontend (đã chốt 09/11, nhắc lại cho đủ)

React 19 + TypeScript + Vite 8, shadcn/ui + Tailwind v4, `tokens.css` dùng chung, `qrcode.react` (điện thoại A), `jsQR` (kiosk; giải mã khung hình camera qua canvas, không phụ thuộc BarcodeDetector), WebCrypto Ed25519, `vite-plugin-pwa`, mkcert, proxy cùng origin `/api` và `/gates`.

Outbox kiosk dùng **`idb`** (khoảng 1 KB, bọc Promise quanh IndexedDB). Không dùng Dexie (khoảng 25 KB), vì outbox chỉ có 1 bảng và 4 thao tác.

### 2.10. Mock

`turnstile-mock` và `hr-mock` là 2 app Spring Boot rất nhỏ, đúng như README. Trang mô phỏng cổng là file tĩnh trong `turnstile-mock/src/main/resources/static`. Viết bằng Spring Boot thì cả nhóm chỉ cần một ngôn ngữ phía server và dùng chung cách viết Dockerfile.

Có cân nhắc viết mock bằng Node/Express (nhẹ hơn khoảng 150 MB RAM mỗi container), nhưng không chọn: laptop chạy được, và thêm một ngôn ngữ thì có người phải học.

### 2.11. Kiểm thử và đo

| Chọn | Không chọn | Vì sao |
|---|---|---|
| JUnit 5 + AssertJ + **Testcontainers 2.x** (PostgreSQL, RabbitMQ) | H2 in-memory | `ON CONFLICT` và hành vi giao dịch phải test trên PostgreSQL thật. T47 đã ghi Testcontainers |
| **Spring Modulith `verify()` / ArchUnit** | Chỉ review bằng mắt | Ranh giới module thành test tự động; dùng làm bằng chứng cho Module view (T59) và SOLID (T60) |
| **Vitest + fake-indexeddb** cho logic xác minh và outbox ở kiosk | Test E2E toàn bộ bằng Playwright | Logic quan trọng nhất (ghi outbox trước khi mở cổng, chỉ xóa khi có ack) test được ở mức unit, nhanh và ổn định. Playwright chỉ để chụp ảnh demo nếu còn thời gian |
| **k6** cho T50 (800 lượt/30 phút) | JMeter | k6 là 1 file chạy, kịch bản viết bằng JS, ra số liệu p95 rõ ràng. JMeter nặng và dùng GUI |

### 2.12. Build, chạy, CI

- **Dockerfile multi-stage** (build bằng `eclipse-temurin:21-jdk`, chạy bằng `eclipse-temurin:21-jre`, có layered jar). Không dùng Jib hay Buildpacks: Dockerfile ai đọc cũng hiểu, và TV6 cần nó cho allocation view.
- **Docker Compose** (RB-08): thêm `backend`, `turnstile-mock`, `hr-mock`. Profile `edge2` để bật container edge thứ hai khi cần.
- **GitHub Actions**: `./mvnw verify` (có Testcontainers) cho backend, `npm ci && npm test && npm run build` cho kiosk và web portal. Repo public nên chạy miễn phí.
- **Quan sát:** Actuator `health` và `info`, log JSON có sẵn trong Spring Boot (`logging.structured.format.console=ecs`). Không dựng Prometheus/Grafana, chỉ nêu trong báo cáo.

## 3. Tổng hợp stack

| Lớp | Công nghệ |
|---|---|
| Backend | Java 21, Spring Boot 4.1, Spring MVC + virtual threads, Spring Security (session + API key thiết bị), Spring Data JPA + JdbcClient, Flyway, Spring AMQP, springdoc-openapi, Actuator, Spring Modulith (verify) |
| Dữ liệu | PostgreSQL 16, RabbitMQ 3.13 (durable, DLQ, Shovel khi cần) |
| Chữ ký | Ed25519 (JDK, WebCrypto, `@noble/ed25519` dự phòng) |
| Frontend | React 19, TypeScript, Vite 8, Tailwind v4, shadcn/ui, `qrcode.react`, `jsQR` (kiosk QR decoding), `idb`, `vite-plugin-pwa`, openapi-typescript |
| Mock | Spring Boot nhỏ (`turnstile-mock` + trang mô phỏng cổng tĩnh, `hr-mock`) |
| Test | JUnit 5, Testcontainers, ArchUnit/Modulith, Vitest, fake-indexeddb, k6 |
| Hạ tầng | Docker Compose, Dockerfile multi-stage, mkcert, GitHub Actions |

Tất cả đều miễn phí và mã nguồn mở. Không cần dịch vụ cloud nào.

## 4. Chỗ báo cáo phải sửa cho khớp (chủ mục tự sửa)

| Chỗ | Đang ghi | Phải sửa thành | Ai |
|---|---|---|---|
| Mục 7, bảng demo vs thật, dòng kiosk | Kiosk chạy trên trình duyệt laptop, webcam làm máy quét | Kiosk là PWA trên điện thoại B, camera điện thoại quét; HTTPS LAN bằng mkcert | TV6 (T56) |
| Mục 7, dòng reverse proxy | Không có | Có proxy cùng origin (`/api`, `/gates`) vì kiosk chạy HTTPS | TV6 (T56) |
| Mục 7, "edge–trung tâm chỉ thử khi chạy thêm container" | Đúng hướng | Ghi rõ: cùng image, `SPRING_PROFILES_ACTIVE=edge` | TV6 (T56) |
| Mục 6, Core Service, luồng quét / sinh QR | HMAC, "điều chỉnh" | Ed25519; bỏ "điều chỉnh" (đã có trong CONTEXT) | TV5 (T55) |
| Mục 5 / ADR-01, "Điều kiện kiểm chứng" | Chung chung | Thêm: một codebase hai vai, ranh giới kiểm bằng test kiến trúc | TV4 (T54) |
| Mục 9 | Bảng SOLID còn HMAC | Lấy lớp thật: `IngestEventBatch`, `TurnstileGateway`, `QrSigner` | TV1 (T60) |
| `CONTEXT.md` | "webcam làm máy quét" | Theo lựa chọn 09/11 (đã sửa 11/11) | TV1 |

## 5. Việc tiếp theo (cập nhật 11/11)

1. ~~T39~~ PR #73: viết `docs/api/openapi.yaml` (lấy mã QR, lấy key + danh sách thu hồi, nhận lô sự kiện, trạng thái cổng, SSE).
2. ~~T40~~ PR #74: dựng `code/backend` theo mục 2.1 (2 profile, Flyway V1, Security, Actuator, Dockerfile, test kiến trúc, CI `mvnw verify`).
3. T41: khởi tạo kiosk, web portal, `turnstile-mock` theo mục 2.9 và 2.10.
