# Backend — Spring Boot

Java 21, Spring Boot 4.1.2, Spring Modulith 2.1.1, springdoc-openapi 3.2.0, Maven Wrapper. Hợp đồng API: [`docs/api/openapi.yaml`](../../docs/api/openapi.yaml) (viết tay, contract-first).

Khung T40 có cấu trúc package, Flyway V1, security, profile, Dockerfile, test kiến trúc, CI và đồng bộ cấu hình core → edge. T42 hiện thực đăng nhập/phiên và cấp QR Ed25519; các phần API còn lại thuộc T43–T44. Chạy thật: `/actuator/health`, xác thực, và `POST /api/admin/kiosks/{id}/revoke`.

## Hai vai, một codebase

| Profile | Vai | Làm gì |
|---|---|---|
| `core` | Trung tâm | Đăng nhập (session cookie), ký QR Ed25519, API admin, consumer RabbitMQ ghi `core.attendance_event` (`ON CONFLICT (event_id) DO NOTHING`) |
| `edge` | Mỗi nhà máy | Device API cho kiosk (`/api/kiosk/**`, header `X-Kiosk-Key`), ghi `edge.edge_event` + `edge.outbox` trong một giao dịch, relay outbox lên RabbitMQ |
| `dev` | Máy dev | Trỏ vào PostgreSQL/RabbitMQ của `code/infra`, thêm dữ liệu mẫu (`db/dev`) |

Demo: `SPRING_PROFILES_ACTIVE=core,edge` trong một container. Một PostgreSQL, hai schema `core` và `edge`.

Code vai edge không đọc bảng `core` và ngược lại, nên tách edge ra máy khác (ADR-06) không phải sửa code. Hai vai chỉ nói chuyện qua RabbitMQ:

| Chiều | Gửi gì | Cách |
|---|---|---|
| edge → core | Sự kiện chấm công | Transactional outbox, exchange `tmc.attendance` (ADR-07, T43) |
| core → edge | Ảnh chụp cấu hình: public key, kiosk, nhân viên bị thu hồi | Module `edgesync`: exchange fanout `tmc.edge-config`, mỗi edge một queue `edge.<site-id>.config` chỉ giữ message mới nhất. Core gửi khi khởi động, sau mỗi thay đổi (ví dụ thu hồi kiosk) và mỗi 60 giây. Edge áp bản có `epoch` khác hoặc cùng `epoch` mà `version` lớn hơn vào `edge.kiosk`, `edge.public_key`, `edge.revoked_employee` |

Khi core hoặc RabbitMQ chết, edge vẫn chạy bằng bản sao gần nhất; chỉ thay đổi mới (thu hồi, xoay khóa) đến trễ.

`epoch` là UUID trong `core.edge_config_epoch`, sinh khi tạo database core. Tạo lại database core thì sequence version chạy lại từ 1, nhưng epoch đổi nên edge vẫn áp bản mới. Core gửi có publisher confirm; broker nack hoặc không confirm trong 5 giây thì chỉ log WARN, lần gửi định kỳ bù. Kiosk được tạo lại với id mới mà giữ API key cũ: dòng cũ ở `edge.kiosk` bị REVOKED và đổi hash thành `revoked:<id>` để không chặn UNIQUE.

**Giới hạn bảo mật (demo):** ai có tài khoản RabbitMQ thì gửi được ảnh chụp giả, ví dụ để mở lại kiosk đã thu hồi; với sự kiện chấm công cũng vậy. Demo dùng một broker và một tài khoản chung nên chấp nhận. Triển khai thật cần:
- Mỗi edge một user RabbitMQ: chỉ được đọc queue `edge.<site-id>.config` của mình và ghi vào `tmc.attendance`, không được ghi vào `tmc.edge-config`. Chỉ core được ghi vào exchange đó.
- TLS cho kết nối AMQP giữa nhà máy và trung tâm.
- Nếu cần chặt hơn: core ký ảnh chụp bằng Ed25519, edge kiểm chữ ký bằng public key cấu hình sẵn trước khi áp.

## Chạy

Cần JDK 21 (`JAVA_HOME` trỏ tới JDK 21) và Docker.

### Khóa ký QR

Core cần một private key Ed25519 ở định dạng PKCS#8 DER và một public key tương ứng trong `core.signing_key`. Mỗi môi trường tạo cặp khóa riêng; không dùng khóa trong test vectors và không commit private key. Schema đã có trong V1, không cần sửa migration.

Từ `code/backend`, tạo private key cục bộ và lấy câu lệnh SQL để thêm public key:

```powershell
New-Item ..\infra\secrets -ItemType Directory -Force
java .\scripts\generate-qr-signing-key.java 1 ..\infra\secrets\tmc-qr-private-key.pk8
```

Sau khi Flyway tạo schema, chạy câu `INSERT` mà script in ra. `key_version` phải khớp với `TMC_QR_KEY_VERSION`; khi xoay khóa, dùng phiên bản mới thay vì tái sử dụng phiên bản đã thu hồi. Compose mount `code/infra/secrets/` chỉ đọc vào `/run/secrets`; `.env.example` đã đặt đường dẫn mặc định. Chạy backend trực tiếp từ máy thì đặt `TMC_QR_PRIVATE_KEY_PATH` trỏ tới file trên host. Nếu file hoặc dòng public key chưa được provision, endpoint cấp QR báo lỗi cấu hình thay vì phát mã không thể xác minh.

```powershell
# 1. Hạ tầng
cd code/infra
if (!(Test-Path .env)) { Copy-Item .env.example .env }
docker compose up -d postgres rabbitmq

# 2. Tạo khóa từ code/backend, thiết lập biến môi trường cho tiến trình backend local
cd ..\backend
New-Item ..\infra\secrets -ItemType Directory -Force
java .\scripts\generate-qr-signing-key.java 1 ..\infra\secrets\tmc-qr-private-key.pk8
$env:TMC_QR_PRIVATE_KEY_PATH = (Resolve-Path ..\infra\secrets\tmc-qr-private-key.pk8).Path
$env:TMC_QR_KEY_VERSION = "1"

# 3. Khởi động backend lần đầu để Flyway tạo schema; sau đó dừng app, chạy SQL mà script in ra
#    trong PostgreSQL rồi khởi động lại backend với lệnh bên dưới
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=core,edge,dev
# hoặc: .\mvnw.cmd package -DskipTests; if ($LASTEXITCODE -eq 0) { java -jar target/backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=core,edge,dev }

curl localhost:8080/actuator/health        # {"status":"UP",...}
# Swagger UI: http://localhost:8080/swagger-ui.html
```

Chạy cả backend bằng compose: `docker compose up -d --build` trong `code/infra`. Compose tự thêm dữ liệu mẫu (`db/dev`) để demo đăng nhập được ngay. Thêm edge thứ hai (cổng 8090, chỉ vai edge, mã nhà máy `LA`, database riêng `postgres-edge2`): `docker compose --profile edge2 up -d`. Edge này bắt đầu với database trống và nhận kiosk, public key từ core qua ảnh chụp cấu hình.

Dữ liệu mẫu của profile `dev` (không phải secret): tài khoản `E001` / `E002` / `E003` / `G001` / `A001`, mật khẩu `dev-password`; nhân viên đã thu hồi `E900`; kiosk `BD-K01` với key `dev-kiosk-key-BD-K01`. Xem `src/main/resources/db/dev/R__dev_seed.sql`.

## Test

```bash
./mvnw verify      # test kiến trúc + test tích hợp (Testcontainers PostgreSQL 16 + RabbitMQ 3.13, cần Docker)
```

- `src/test/java/vn/edu/hcmut/tmc/ArchitectureTest.java`: ranh giới module. `ApplicationModules.verify()` (Spring Modulith) cấm module này dùng package con của module khác và cấm vòng phụ thuộc; ArchUnit cấm `qr.domain`, `attendance.domain` import Spring/JPA và cấm `attendance` gọi vào bên trong `qr`. Vi phạm thì CI đỏ.
- `TmcApplicationTests.java`: khởi động `core,edge` trên Testcontainers, Flyway chạy V1, kiểm tra đăng nhập/session/CSRF, cấp và xác minh chữ ký QR, keyset/ETag, X-Kiosk-Key, thu hồi và đồng bộ cấu hình.
- `EdgeOnlyContextTests.java`, `CoreOnlyContextTests.java`: mỗi vai khởi động được một mình (edge không có đăng nhập, vẫn phục vụ `/api/kiosk/**` và health). Ba context dùng chung một cặp container.

## Ghi chú cho T42–T44

- Bảo mật web: `csrf.spa()`; cookie `XSRF-TOKEN` chứa token thô, client gửi nguyên giá trị trong header `X-XSRF-TOKEN`. Login đổi session ID và CSRF token; client đọc lại cookie sau đăng nhập. `POST /api/auth/logout` luôn 204, thiếu/sai CSRF thì 403. `/api/kiosk/**` chỉ nhận `X-Kiosk-Key`, bỏ qua session cookie.
- `scan-claims` (T43): body `{eventId, code, gateId}`, server tự giải `code`, kiểm chữ ký và cửa sổ ±1 bước. Lỗi mã → 400 `qr-malformed` / `key-unknown` / `signature-invalid` / `qr-expired`, nhân viên bị thu hồi → 403. Claim trùng khóa: 201 chỉ khi cùng `kiosk_id` và `event_id`, còn lại 409; vi phạm UNIQUE khi claim đồng thời phải thành 409, không phải 500. Chi tiết ở `ScanClaimService`.
- `events:batch` (T43): lỗi của từng sự kiện vào `rejected[]` với HTTP 200; chỉ lô rỗng, quá 100, thiếu `events` hoặc JSON hỏng mới là 400. Sự kiện GRANTED được kiểm lại `code` (chữ ký, khớp trường); sự kiện DENIED nhận kể cả khi `code` sai (bản ghi audit, employeeId chưa xác minh). Kiosk xóa `accepted ∪ duplicates ∪ rejected` khỏi outbox.
  - Nghiệm thu T43: một sự kiện sai kiểu JSON (ví dụ `"employeeId":"abc"`) phải vào `rejected[]`, không làm cả lô 400. Hiện `EventBatchRequest` còn là `List<AttendanceEventDto>` nên Jackson làm hỏng cả lô; T43 đổi phần tử sang `JsonNode` và bỏ `@Disabled` ở test `wrongJsonTypeInOneEventIsRejectedNotWholeBatch`.
- Kiosk (T44): chỉ fail-open khi timeout 800 ms, lỗi kết nối hoặc 502/503/504. Làm mới key và revocations ít nhất 5 phút một lần; quá `maxConfigAge` (24 giờ) không làm mới được thì từ chối mọi lần quét.

CI: `.github/workflows/backend-ci.yml` chạy `./mvnw -B verify` khi có thay đổi trong `code/backend/**`.

## Package

Gốc `vn.edu.hcmut.tmc`. Mỗi package con trực tiếp là một module của Spring Modulith.

| Package | Vai | Nội dung |
|---|---|---|
| `shared` | chung | `Profiles`, `Roles`, `config` (SecurityConfig, Clock), `problem` (ProblemTypes, ProblemDetailsHandler), `security` (KioskPrincipal). Module mở |
| `identity` | core | Đăng nhập, `GET /api/me`, nhân viên, `EmployeeUserDetails` |
| `qr` | core (+ keys cho edge) | `api/` controller · `application/` `IssueQrCode`, `ListPublicKeys` · `domain/` `QrSigner`, `SigningKeyCatalog`, `QrPayload`, `TimeStep` (Java thuần) · `infrastructure/` `Ed25519QrSigner`, `CoreSigningKeyCatalog`, keyset ở `edge.public_key` |
| `attendance` | edge + core | `api/` `POST /api/kiosk/events:batch` · `application/` `IngestEventBatch`, `RecordAttendance` · `domain/` `AttendanceEvent`, port `EventStore`, `EventPublisher`, `AttendanceLedger` · `infrastructure/` JdbcClient, RabbitMQ |
| `gate` | edge (+ admin ở core) | Sổ kiosk gốc (`core.kiosk`) và bản sao (`edge.kiosk`), bộ lọc `X-Kiosk-Key`, scan-claims, revocations, thu hồi kiosk, `TurnstileGateway` (interface) |
| `edgesync` | core → edge | `EdgeConfigSnapshot`, `EdgeConfigPublisher` (core), `EdgeConfigListener` (edge). Module chỉ vận chuyển: module sở hữu dữ liệu cài `EdgeConfigContributor` (core) và `EdgeConfigApplier` (edge) |
| `audit` | core | `AuditLog`, chỉ ghi thêm vào `core.audit_log` |

`reporting` và `integration.hr` (`HrPayrollClient`) chỉ mô tả trong báo cáo, chưa có code.

Lỗi trả theo RFC 9457, `type = https://tmc.example/problems/<slug>`; danh sách slug và HTTP status ở `shared/problem/ProblemTypes.java`, khớp `openapi.yaml`.
