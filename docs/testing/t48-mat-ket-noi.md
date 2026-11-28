# T48 — Kiểm thử mất kết nối tại từng điểm đứt

Task T48, issue #50 (TV1). Bằng chứng cho Mục 12 "Issue 1: Mất kết nối khi đang xử lý giao dịch" (T57, TV6).

**Tiêu chí đạt (issue #50):** 0 bản ghi mất, 0 bản ghi trùng.

- **0 mất:** mỗi lượt quét đã được kiosk ghi vào outbox (tức là đã hoặc sẽ mở cổng) có mặt ở `edge.edge_event` và `core.attendance_event`.
- **0 trùng:** mỗi `eventId` chỉ có một dòng ở edge và ở core, kể cả khi kiosk hoặc relay đã gửi lại. Đếm thêm theo `(qr_time_step, nonce)` để chắc không có hai dòng cho cùng một mã.

Trạng thái ngày 28/11/2026: điểm đứt (a), (b), (c) đã có test tự động và đã chạy thật trên stack Docker Compose (17/11). Các kịch bản trên điện thoại (dừng backend, tải lại trang kiosk khi offline, tắt Wi-Fi kiosk) đã chạy tay ngày 28/11 trên stack dựng từ clone mới, xem [mục 5](#5-chạy-trên-điện-thoại-28112026).

## 1. Điểm đứt và cách kiểm

```
 điện thoại B (kiosk)                          edge (backend vai edge)                 core (backend vai core)
 quét → verify → [a1] ghi IndexedDB outbox [a2] → mở cổng
        outbox ──── POST events:batch ────────→ edge_event + edge.outbox (1 giao dịch)
                    ←──── 200 BatchResult [b] ──    relay ── publish + confirm [c] ──→ RabbitMQ ──→ core.attendance_event
```

| Điểm đứt | Chuyện gì xảy ra | Cơ chế giữ "0 mất, 0 trùng" | Kiểm bằng |
|---|---|---|---|
| (a1) Trước / trong lúc ghi outbox | Trang chết hoặc IndexedDB lỗi khi đang ghi | Ghi nonce + sự kiện trong một giao dịch IndexedDB; lỗi thì rollback và **không mở cổng** | Vitest K-a1 |
| (a2) Sau khi ghi outbox, trước khi gửi | Edge tắt / mất Wi-Fi / tải lại trang | Outbox bền trong IndexedDB; cổng vẫn mở (fail-open); đồng bộ lại khi có mạng | Vitest K-a2, K-demo; live L1 |
| (b) Edge đã ghi lô, kiosk mất response | Đứt TCP hoặc timeout sau khi edge commit | Kiosk chỉ xóa eventId có trong `accepted ∪ duplicates ∪ rejected`; gửi lại thì edge trả `duplicates` (`ON CONFLICT (event_id) DO NOTHING`) | Vitest K-b1…K-b3; JUnit `eventBatchIsIdempotentAndReachesCore` (đã có); live L2 |
| (c) Edge → core | RabbitMQ tắt, hoặc core tắt | Transactional outbox ở edge (ADR-07); relay chỉ đánh dấu `published_at` sau publisher confirm; queue durable; core `ON CONFLICT (event_id) DO NOTHING` | JUnit `brokerOutage…` (mới), `republishedOutboxRowIsNotDuplicatedAtCore` (đã có); live L3, L4 |

## 2. Test tự động phía kiosk (Vitest)

File: [`code/kiosk/src/scan/connectionLoss.test.ts`](../../code/kiosk/src/scan/connectionLoss.test.ts), 7 test.

**Thiết lập chung.** `Outbox`, `syncOutbox`, `createHttpBatchSender`, `createHttpScanClaimer`, `createScanner`, `createKioskRuntime` chạy thật trên fake-indexeddb. Chỉ edge là giả (`FakeEdge`): lưu theo `eventId` như `edge.edge_event`, có các chế độ `up`, `down` (lỗi kết nối như `docker compose stop backend` hoặc tắt Wi-Fi), `lose-response` (edge commit rồi đứt kết nối), `timeout` (edge commit nhưng trả lời quá timeout của kiosk). Mã QR được ký mới cho mỗi lượt quét bằng khóa TEST ONLY trong `docs/api/test-vectors/qr-v1.json`. Mọi test kết thúc bằng cùng một kiểm tra: tập `eventId` ở edge **bằng đúng** tập `eventId` của các lượt đã mở cổng, không thừa, không thiếu.

Các test đơn lẻ đã có (không lặp lại ở đây): ghi outbox hỏng thì không mở cổng (`scan.test.ts`), rollback khi trùng eventId, chỉ xóa `accepted ∪ duplicates ∪ rejected`, lỗi cả lô giữ outbox (`outbox.test.ts`), trạng thái online/offline của runtime với `sync` giả (`runtime.test.ts`).

| Mã | Điểm đứt | Bước | Kỳ vọng | Thực tế |
|---|---|---|---|---|
| K-a1 | (a1) | Lệnh ghi vào store `outbox` hỏng (`AbortError`, như trang bị đóng) **sau khi** nonce đã ghi trong cùng giao dịch → tải lại trang → quét lại đúng mã đó → đồng bộ | Lượt đầu `unavailable / outbox-unavailable`, cổng không mở; sau khi tải lại outbox = 0 và nonce **không** bị đánh dấu đã dùng; quét lại được cho qua; edge có đúng 1 dòng | Đạt |
| K-a2 | (a2) | Edge `down`, quét 5 mã (claim offline) → đồng bộ lỗi → tải lại trang → edge `up` → đồng bộ | 5 lượt `granted`, cổng mở, `recordedOffline = true`; đồng bộ lần 1 `retry-later`, outbox 5, edge 0; sau tải lại outbox vẫn 5; lần 2 `drained 5`, edge nhận đúng 5 sự kiện (không gửi thừa) | Đạt |
| K-b1 | (b) | 3 sự kiện; edge `lose-response` → đồng bộ → edge `up` → đồng bộ | Lần 1 `retry-later (network: TypeError)`, outbox giữ 3 dù edge đã ghi 3; lần 2 edge trả `duplicates` = cả 3, outbox 0; edge nhận 6 lượt nhưng chỉ có 3 dòng | Đạt |
| K-b2 | (b) | Như K-b1 với `timeout` (edge commit, kiosk hết 50 ms) | Lần 1 `retry-later (network: TimeoutError)`; còn lại như K-b1 | Đạt |
| K-b3 | (b) | 250 sự kiện; lô 1 bình thường, lô 2 mất response → đồng bộ lại | Lần 1 `retry-later`, `sent = 100`, outbox 150, edge 200 dòng; lần 2: lô 100 thành `duplicates`, lô 50 `accepted`; cuối cùng 250 dòng, outbox 0, edge nhận 350 lượt | Đạt |
| K-b4 | (a2)+(b) | 320 sự kiện; mạng chập chờn: lần lượt `down`, `lose-response`, `up`, `timeout`, `lose-response`, `up`, `down` cho từng lô, đồng bộ tới khi outbox rỗng | Có gửi lại thật (edge nhận > 320 lượt) nhưng edge có đúng 320 dòng | Đạt |
| K-demo | (a2) qua runtime | Runtime chạy timer đồng bộ (20 ms trong test, 30 s thật). Quét 2 mã online → edge `down` (= `docker compose stop backend`) → quét 10 mã → edge `up`, không bấm gì | 12 lượt đều mở cổng; khi edge tắt `status()` = `online: false, outboxSize: 10`; khi edge bật lại timer tự đồng bộ, `online: true, outboxSize: 0`; edge có đúng 12 dòng, 10 dòng `recordedOffline = true` | Đạt |

**Bằng chứng:** `npm test` trong `code/kiosk`: 5 file, **211 test đạt** (trước T48: 204; T48 thêm 7). `npm run typecheck` sạch.

## 3. Test tự động phía backend (JUnit + Testcontainers)

File: [`code/backend/src/test/java/vn/edu/hcmut/tmc/TmcApplicationTests.java`](../../code/backend/src/test/java/vn/edu/hcmut/tmc/TmcApplicationTests.java). PostgreSQL 16 và RabbitMQ 3.13 thật (Testcontainers), context `core,edge`.

Đã có từ T43/T47, dùng lại làm bằng chứng:

- `eventBatchIsIdempotentAndReachesCore` — điểm đứt (b) ở phía server: gửi lại y hệt một lô (kiosk mất response) thì 2 sự kiện đã nhận thành `duplicates`, `edge.edge_event`, `edge.outbox`, `core.attendance_event` mỗi bảng đúng 2 dòng.
- `republishedOutboxRowIsNotDuplicatedAtCore` — điểm đứt (c), relay gửi lại (mất confirm, edge khởi động lại): đặt lại `published_at = NULL`, relay publish lần hai, core vẫn 1 dòng.

Thêm mới cho T48:

| Mã | Điểm đứt | Thiết lập | Bước | Kỳ vọng | Thực tế |
|---|---|---|---|---|---|
| B-c1 `brokerOutageKeepsEventsInEdgeOutboxAndRelaysEachOnceAfterRecovery` | (c) RabbitMQ không phản hồi | Container RabbitMQ của Testcontainers bị `docker pause` (broker treo, TCP không đóng: trường hợp khó nhất cho publisher confirm) | Pause → kiosk gửi lô 20 sự kiện (15 GRANTED ký mới, 5 DENIED) → chờ 8 s (≥ 3 lượt relay) → unpause → chờ → kiosk gửi lại cả lô | Khi broker treo: edge vẫn trả 200, `accepted = 20`; 20 dòng `edge.outbox` chưa gửi suốt 8 s; core 0 dòng. Sau khi broker về: outbox chưa gửi = 0, core = 20. Gửi lại cả lô: `duplicates = 20`, `accepted = 0`, 5 s sau core vẫn 20, `count(DISTINCT event_id) = 20` | Đạt (16,8 s). Log edge: `Chưa publish được outbox 1 … Không nhận được confirm trong PT5S` trong lúc broker treo |

**Bằng chứng:** `./mvnw -B verify` trong `code/backend`: **97 test đạt**, 0 lỗi, 0 bỏ qua (`TmcApplicationTests` 22 test, T48 thêm 1).

## 4. Chạy thật trên Docker Compose (live)

### 4.1 Cách chạy lại

Stack: `code/infra/docker-compose.yml` (postgres, rabbitmq, backend `core,edge`, thêm `backend-edge2` + `postgres-edge2` với `--profile edge2`). Kiosk được giả lập bằng [`code/infra/t48/kiosk-sim.mjs`](../../code/infra/t48/kiosk-sim.mjs) (Node ≥ 18, không cần cài gì): cùng quy tắc với `src/outbox` của kiosk (ghi outbox trước, lô ≤ 100, chỉ xóa `accepted ∪ duplicates ∪ rejected`, lỗi mạng/5xx thì giữ lô), mỗi lượt quét ký một mã QR mới. Đếm bằng [`code/infra/t48/count.sql`](../../code/infra/t48/count.sql) theo `employeeId` của lượt chạy.

```bash
cd code/infra && cp .env.example .env
docker compose --profile edge2 up -d --build
# Edge chỉ nhận GRANTED nếu xác minh được chữ ký. T42 chưa seed khóa ký nên phải thêm public key TEST ONLY
# (keyVersion 1 của docs/api/test-vectors/qr-v1.json) vào core.signing_key; ảnh chụp cấu hình mang nó xuống
# hai edge trong ≤ 60 s. CHỈ làm trên stack thử, không dùng khóa này cho demo.
docker compose exec -T postgres psql -U tmc -d tmc_attendance -c "INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after) VALUES (1, decode(translate('ZA94wMdYBwrC0BhEcsbXEFZFmnc1qQTfPEUSa_rBBmM','-_','+/') || '=', 'base64'), 'ACTIVE', '2026-11-01T00:00:00Z', '2027-11-01T00:00:00Z') ON CONFLICT DO NOTHING;"

# L1: kịch bản chính (terminal 1 chạy kiosk, terminal 2 dừng / bật backend)
node t48/kiosk-sim.mjs --base http://127.0.0.1:8080 --employee 300001 --count 150 --interval-ms 200
docker compose stop backend      # sau ~6 s
docker compose start backend     # sau ~15 s nữa
docker compose exec -T postgres psql -U tmc -d tmc_attendance -v emp=300001 < t48/count.sql

# L2: mất ack, cứ 3 lô thì kiosk-sim bỏ response dù edge đã trả 200
node t48/kiosk-sim.mjs --base http://127.0.0.1:8080 --employee 300002 --count 300 --lose-ack-every 3
docker compose exec -T postgres psql -U tmc -d tmc_attendance -v emp=300002 < t48/count.sql

# L3: core tắt, kiosk gửi vào edge2 (LA, port 8090)
docker compose stop backend
node t48/kiosk-sim.mjs --base http://127.0.0.1:8090 --employee 300003 --count 100
docker compose exec -T rabbitmq rabbitmqctl list_queues name messages   # core.attendance-events = 100
docker compose start backend
docker compose exec -T postgres-edge2 psql -U tmc -d tmc_attendance -v emp=300003 < t48/count.sql   # phía edge2
docker compose exec -T postgres psql -U tmc -d tmc_attendance -v emp=300003 < t48/count.sql         # phía core

# L4: RabbitMQ tắt, kiosk gửi vào edge BD
docker compose stop rabbitmq
node t48/kiosk-sim.mjs --base http://127.0.0.1:8080 --employee 300004 --count 100
docker compose exec -T postgres psql -U tmc -d tmc_attendance -v emp=300004 < t48/count.sql   # outbox chưa gửi = 100, core = 0
docker compose start rabbitmq
docker compose exec -T postgres psql -U tmc -d tmc_attendance -v emp=300004 < t48/count.sql   # sau ~30 s: outbox 0, core 100
```

`--employee` chỉ để tách số đếm từng lượt; đổi số khác cũng được, miễn mỗi lượt một số. `-U` và `-d` lấy theo `POSTGRES_USER`, `POSTGRES_DB` trong `.env`.

**Proxy HTTPS (từ PR #100, T46).** `docker compose up` giờ khởi động thêm service `proxy` (nginx HTTPS cho điện thoại). Nếu `code/infra/certs/` chưa có cert mkcert, `proxy` dừng ngay sau khi chạy; backend, edge2, PostgreSQL và RabbitMQ vẫn chạy bình thường nên các lượt L0–L4 ở trên không bị ảnh hưởng (kiosk-sim gọi thẳng `127.0.0.1:8080`/`8090`). Muốn có proxy thì tạo cert theo [`code/infra/README.md`](../../code/infra/README.md) mục 2.

Lần chạy ghi dưới đây dùng project riêng `docker compose -p tmc-t48` và file override đổi port (`127.0.0.1:28080` cho backend, `28090` cho edge2, `25432`/`25672` cho PostgreSQL/RabbitMQ) để không đụng stack khác trên máy; ngoài port, cấu hình giống hệt file compose của repo. Xong thì `docker compose -p tmc-t48 down -v`.

### 4.2 Kết quả (chạy ngày 17/11/2026, Windows 11 + Docker Desktop)

Probe trước khi thêm khóa test: 8 lượt quét → 3 DENIED `accepted`, 5 GRANTED `rejected` với `signature-invalid`. Tức là **khi chưa có T42 (chưa seed khóa ký), stack không nhận sự kiện GRANTED**; các số dưới đây chạy sau khi thêm public key test như mục 4.1.

| Mã | Điểm đứt | Bước | Kiosk-sim | `edge.edge_event` (dòng / distinct eventId / distinct mã) | `edge.outbox` chưa gửi | `core.attendance_event` (dòng / distinct eventId / distinct mã) | Kết luận |
|---|---|---|---|---|---|---|---|
| L0 | — (đối chứng) | 60 lượt quét, không đứt | 60 accepted | 60 / 60 / 60 | 0 | 60 / 60 / 60 | 0 mất, 0 trùng |
| L1 | (a2) **kịch bản chính** | 150 lượt quét, 1 lượt / 200 ms; `docker compose stop backend` ở giây ~7, `start` ở giây ~24 | Offline từ giây 8,1 tới 53,5 (backend khởi động lại mất ~30 s); outbox tăng tới **114** rồi về 0; 113 sự kiện `recordedOffline`; 154 lần gửi lỗi kết nối; 150 accepted, 0 duplicates | 150 / 150 / 150 | 0 | 150 / 150 / 150 | 0 mất, 0 trùng |
| L2 | (b) | 300 lượt quét; cứ 3 lô thì kiosk-sim bỏ response dù edge đã trả 200 (mất ack) | 75 ack bị bỏ; 388 sự kiện gửi đi cho 300 lượt quét; edge trả 212 accepted + **88 duplicates** | 300 / 300 / 300 | 0 | 300 / 300 / 300 | 0 mất, 0 trùng |
| L3 | (c) core tắt, `--profile edge2` | `docker compose stop backend` (tắt core và edge BD) → kiosk-sim gửi 100 lượt quét vào edge2 (LA) → `start backend` | 100 accepted ở edge2 | edge2: 100 / 100 / 100 | 0 (relay đã đưa lên RabbitMQ) | Trong lúc core tắt: 0 dòng, queue `core.attendance-events` = **100 message**, DLQ = 0. Sau `start` (29 s): 100 / 100 / 100, queue = 0 | 0 mất, 0 trùng |
| L4 | (c) RabbitMQ tắt | `docker compose stop rabbitmq` → 100 lượt quét vào edge BD → `start rabbitmq` | 100 accepted (edge vẫn nhận khi broker tắt) | 100 / 100 / 100 | Trong lúc tắt: **100**; sau `start` (29 s): 0 | Trong lúc tắt: 0; sau: 100 / 100 / 100. 17 dòng log `Chưa publish được outbox …` | 0 mất, 0 trùng |

Tổng cả lượt chạy: edge BD 613 dòng, edge2 100 dòng, core 713 dòng. Số này gồm cả 3 sự kiện DENIED của lượt probe (đã `accepted`, đi tới core); riêng L0–L4 là 710 sự kiện (edge BD 610 = 60 + 150 + 300 + 100, edge2 100); ở mọi `employeeId`, số dòng = số `eventId` khác nhau = số mã `(qr_time_step, nonce)` khác nhau. Không có message nào vào DLQ.

Ghi chú khi đọc số:

- L1 không có `duplicates` vì `docker compose stop` tắt backend êm (graceful shutdown): lô đang chạy dở hoặc xong hẳn, không có lô "đã ghi mà mất ack". Trường hợp đó do L2 (live) và K-b1…K-b4 (Vitest) kiểm.
- L1 "154 lần gửi lỗi" và 9621 sự kiện gửi đi: kiosk-sim thử gửi lại cả outbox sau mỗi lượt quét trong lúc offline, giống `requestSync` sau mỗi `enqueue` của runtime kiosk. Không ảnh hưởng tính đúng, chỉ tốn request khi offline lâu. Nếu muốn giảm có thể thêm backoff ở runtime (gợi ý cho T44, không thuộc T48).
- `recordedOffline` ở kiosk-sim lấy theo trạng thái gửi lô gần nhất; kiosk thật đặt cờ này theo kết quả `scan-claims` (fail-open), xem `scanner.ts`.
- Trong L3 relay của edge2 đánh dấu `published_at` ngay vì RabbitMQ vẫn chạy và confirm; sự kiện nằm bền trong queue durable cho tới khi core lên lại. Nếu muốn đo cả việc edge2 giữ outbox thì tắt RabbitMQ như L4.

## 5. Chạy trên điện thoại (28/11/2026)

Khang (TV6) chạy tay theo file kiểm thử thủ công M2 của Khoa (TV2), nhóm B. Stack dựng từ clone mới `main` @ `784f7bf`. Kiosk là điện thoại Android (Chrome), mã QR của nhân viên hiện trên Chrome của laptop. Kết quả gốc: comment của TV6 ở issue #50; Mục 14 của báo cáo (Bảng `tab:impl-t48-phone`). Ảnh và video nằm trong thư mục Drive chung của nhóm.

Ba kịch bản P1–P3 dự kiến trước đây ứng với các ca của nhóm B như sau:

| Mã | Điểm đứt | Ca nhóm B | Thực tế | Kết quả |
|---|---|---|---|---|
| P1 | (a2) tắt Wi-Fi điện thoại kiosk | B6 | Tắt Wi-Fi, quét 3 lượt: kiosk vẫn ghi outbox; cổng mô phỏng **không** mở vì điện thoại không gọi được `/gates/.../open` khi mất mạng. Có mạng lại thì cả 3 sự kiện về core trong một lô | Đạt (0 mất) |
| P2 | (a2) dừng backend, quét bằng camera | B1, B2, B4 | `docker stop` backend → kiosk chuyển ngoại tuyến; 3 lượt quét được cho qua (fail-open), khung "Offline: đã ghi outbox", cổng mô phỏng mở, số chờ gửi tăng. Ở lần dừng thứ hai (2 lượt), bật backend lúc 15:26:35, 2 sự kiện về core lúc 15:26:52 (17 s), số chờ về 0 | Đạt |
| P3 | (a1) tải lại trang kiosk khi đang offline | B3 | Tải lại trang khi backend vẫn tắt: trang vẫn mở, số chờ gửi giữ nguyên | Đạt |

Tổng nhóm B: 6 lượt quét offline. `core.attendance_event` từ 5 lên 11 dòng, 6 dòng `recorded_offline`, 0 trùng `event_id`, `edge.outbox` không còn dòng chưa gửi, mỗi cặp (nhân viên, `qr_time_step`) đúng một dòng. Kết quả: **0 bản ghi mất, 0 bản ghi trùng**.

Ghi chú khi demo:

- Khi backend tắt, web-portal không lấy được mã mới, nên mỗi lượt dừng backend chỉ dùng được mã đang hiện (khoảng 30 s). Muốn có nhiều lượt offline thì dừng backend nhiều lần hoặc dùng nhiều nhân viên. Triển khai thật không gặp vì điện thoại nhân viên lấy mã từ core, không qua edge.
- Sau khi bật lại Wi-Fi, điện thoại Android mất khoảng 7 phút mới tới được laptop (IP mới, MAC ngẫu nhiên); thông lại sau khi tắt dữ liệu di động và VPN. Sự kiện vẫn nằm an toàn trong outbox. Hôm demo nên tắt 4G trên điện thoại kiosk.
- Camera đọc QR trên màn hình laptop chậm; phóng to QR 150–200% và tăng độ sáng màn hình.

Bước thêm public key test ở mục 4.1 chỉ dùng cho lần chạy 17/11; từ T42 mỗi môi trường tự tạo khóa theo mục "Provision khóa ký QR" trong `code/infra/README.md`.

## 6. Tóm tắt cho Mục 12 (T57)

- **Chạy trên điện thoại (28/11):** 6 lượt quét offline trên kiosk Android (dừng backend, tải lại trang khi offline, tắt Wi-Fi), 0 mất, 0 trùng; xem mục 5.
- Ba điểm đứt đều có cơ chế riêng và có bằng chứng: (a) outbox IndexedDB ghi trước khi mở cổng, giao dịch nguyên tử với cache nonce; (b) idempotent theo `eventId` ở edge, kiosk chỉ xóa khi có ack; (c) transactional outbox ở edge + publisher confirm + queue durable + idempotent ở core.
- Đã kiểm tự động 8 tình huống mới (7 Vitest, 1 JUnit) và 5 lượt chạy thật (L0–L4) với tổng 710 sự kiện tới core (713 nếu tính cả 3 sự kiện DENIED của lượt probe, xem mục 4.2): **0 mất, 0 trùng** ở mọi lượt.
- Giao hàng là at-least-once ở cả hai chặng; chống trùng nằm ở ràng buộc DB (`UNIQUE`/`PRIMARY KEY` trên `event_id` + `ON CONFLICT DO NOTHING`), không dựa vào việc mạng có ổn định hay không.
