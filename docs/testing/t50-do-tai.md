# T50 — Đo tải Device API của edge bằng k6

Issue #52 (TV6). Trạng thái: **đã đo xong phần server ngày 24/11/2026, mọi kịch bản đạt**; kết quả ở mục 9. TV1 lấy số liệu ở mục 9.2 cho Mục 14 "Đo tải (T50)". Thời gian phản hồi cả lượt quét ở kiosk (≤ 2 s) **chưa đo**, tách sang issue #112.

## 1. Mục tiêu và phạm vi

Kiểm chứng **phần server** của NFR-PER-01 / QA-01 (Mục 3), tức Device API của edge mà kiosk gọi: mỗi nhà máy 800 lượt quét trong 30 phút, hai nhà máy chạy đồng thời 1.600 lượt. Thêm hai kịch bản (phương án B đã chọn): tải đỉnh lúc đổi ca và kiosk xả outbox sau khi có mạng lại.

Không làm trong T50:

- Không đo thời gian phản hồi cả lượt quét ở kiosk. QA-01 đo từ khi kiosk nhận dữ liệu QR tới khi hiển thị kết quả, gồm xác minh QR cục bộ, `scan-claims`, ghi outbox IndexedDB, mở cổng và hiển thị. k6 không chạy được trình duyệt, và UI camera của kiosk (T41, PR #97) chưa merge. Mốc 2 s cả lượt vì vậy **chưa đo**; việc đo tách sang issue #112.
- Không tăng tải tới khi hệ thống vỡ (phương án C). Chỉ làm nếu còn thời gian sau khi xong B.
- Không sửa backend. Nếu đo ra chậm thì ghi lại và mở issue riêng.
- Không sửa Mục 14 (TV1) và Mục 3 (TV3). Góp ý bằng comment.

## 2. Đo gì, ngưỡng nào

Mốc 2 s là cho **cả lượt quét ở kiosk**: xác minh cục bộ, `scan-claims`, mở cổng, hiển thị. Riêng `scan-claims`, hợp đồng (`docs/api/openapi.yaml`, quy tắc fail-open) cho kiosk chờ tối đa **800 ms**. Quá 800 ms thì kiosk coi là offline và mở cổng theo kết quả cục bộ, mất phần chống dùng lại mã giữa các kiosk. Vì vậy ngưỡng của server là 800 ms, không phải 2 s.

Ngưỡng do k6 chấm (đặt trong `lib/scenarios.js`, trượt thì k6 thoát mã 99):

| Chỉ số k6 | Ngưỡng đạt | Ghi chú |
|---|---|---|
| `http_req_duration{endpoint:scan-claims,site:…}`: p95 | < 800 ms | Mỗi nhà máy một ngưỡng. Tóm tắt có thêm p50, p90, p99, max |
| `http_req_duration{endpoint:scan-claims,site:BD,window:flush}`: p95 (chỉ S4) | < 800 ms | Lượt quét trong 30 s đầu kể từ lúc kiosk bắt đầu xả outbox |
| `scan_claims_over_kiosk_timeout{site:…}` và `{site:BD,window:flush}` (S4) | < 1 % | Tỉ lệ claim quá 800 ms, tức số lượt kiosk thật sẽ chuyển fail-open và mất lớp chống dùng lại mã giữa các kiosk. Chấm thêm tỉ lệ này để kết luận không chỉ dựa vào p95 |
| `checks{scenario:…}` | > 99 % | Mỗi scenario k6 một ngưỡng, để lỗi của 8 lô outbox không bị hàng nghìn check khác pha loãng. Trượt thì dừng sau 1 phút |
| `http_req_failed{scenario:…}` | < 1 % | Như trên |
| `events_accepted{site:…,phase:…}` | ≥ 99 % số sự kiện mong đợi | Số `eventId` edge trả trong `accepted` |
| `dropped_iterations` | = 0 | k6 không thiếu VU, đủ số lượt quét đã định |

Chỉ báo, không chấm: `http_req_duration` của `events:batch` (gửi nền, không nằm trên đường 2 s), `backlog_flush_duration` (S4: một kiosk gửi hết outbox tồn mất bao lâu).

Đối chiếu DB (`count.sql`, sau khi outbox edge về 0):

| Kiểm | Đạt khi |
|---|---|
| 0 mất | `edge.edge_event` = `events_accepted` của k6; `edge.outbox` chưa gửi = 0; `core.attendance_event` = edge BD + edge LA |
| 0 trùng | Số dòng = số nhân viên khác nhau (mỗi nhân viên quét một lần mỗi kịch bản; `event_id` đã UNIQUE nên không dùng để kiểm trùng được) |
| Độ trễ edge → core (chỉ báo) | `core.received_at − edge.outbox.created_at`: relay outbox (chu kỳ 2 s), RabbitMQ, consumer. Chỉ đo được ở nhà máy BD vì edge BD và core chung DB |
| Độ trễ quét → core (chỉ báo) | `core.received_at − scannedAt`, chỉ sự kiện online: thêm `scan-claims` và `events:batch`. Đo được cho cả hai nhà máy |

## 3. Môi trường

- Stack riêng cho đo tải, project compose `tmc-t50`. `./run.sh up` dựng `postgres`, `rabbitmq`, `backend` (core + edge BD), `postgres-edge2` và `backend-edge2` (edge LA, DB riêng). Không dựng proxy và turnstile-mock vì k6 gọi thẳng edge trong network của compose.
- `./run.sh seed` nạp `seed-loadtest.sql` (**TEST ONLY**):
  - public key `keyVersion 1` của `docs/api/test-vectors/qr-v1.json` vào `core.signing_key`, như T48 đã làm. Nếu `keyVersion 1` đã là khóa khác (ví dụ khóa thật của T42) thì báo lỗi và dừng;
  - kiosk giả `BD-K03`, `BD-K04`, `LA-K01`…`LA-K04` vào `core.kiosk`, key dạng `t50-kiosk-key-<id>` (hash SHA-256 giống seed dev).

  Ảnh chụp cấu hình mang chúng xuống hai edge trong ≤ 60 s. Mọi lệnh trong `run.sh` luôn nhắm project `tmc-t50`, nên không nạp nhầm khóa test vào stack demo.
- `run.sh` ghép thêm `code/infra/t50/compose.t50.yml` vào `docker-compose.yml`:
  - bỏ mọi port ra host, vì k6 gọi edge trong network của compose còn `seed` và `count` dùng `compose exec`. Nhờ vậy stack đo tải chạy được khi stack demo hoặc project khác đang giữ 5432, 5672, 8080;
  - đặt tag image `tmc-backend:t50`, nên `./run.sh up` không ghi đè image `tmc-backend:local` của stack demo.
- k6 chạy bằng image Docker `grafana/k6:2.4.0` (bản đầu tiên có Ed25519 trong WebCrypto), nối vào network `tmc-t50_default`, gọi `http://backend:8080` và `http://backend-edge2:8080`.
- Mọi thứ (k6, backend, PostgreSQL, RabbitMQ) chạy trên **một laptop**, nên k6 tranh CPU với hệ thống được đo. Số đo vì vậy là giới hạn trên thận trọng, không phải số của server thật. Cấu hình máy ở mục 9.1.

## 4. Kịch bản

Mỗi nhà máy giả định **4 kiosk** (4 cổng). Mục 3 chưa có số cổng nên đây là giả định của T50. Mỗi nhân viên quét một lần (IN). Mỗi kịch bản dùng dải `employeeId` riêng để đếm riêng trong DB.

| Mã | Tải | Nhà máy | Thời lượng | Dải employeeId | Kiểm chứng |
|---|---|---|---|---|---|
| S0 | Chạy khói: 30 lượt trong 1 phút | BD + LA | 1 phút | BD 500001–500030, LA 600001–600030 | Stack, khóa ký, kiosk giả đã xuống hai edge. Không đạt thì không chạy S1–S4 |
| S1 | 800 lượt đều trong 30 phút (0,44 lượt/s) | BD | 30 phút | 510001–510800 | Đúng đề, một nhà máy |
| S2 | Mỗi nhà máy 800 lượt đều trong 30 phút, tổng 1.600 | BD + LA đồng thời | 30 phút | BD 520001–520800, LA 620001–620800 | Đúng đề, hai nhà máy |
| S3 | Mỗi nhà máy 800 lượt dồn trong 5 phút (≈ 2,7 lượt/s, gấp 6 lần trung bình) | BD + LA đồng thời | 5 phút | BD 530001–530800, LA 630001–630800 | Tải đỉnh đổi ca. Mốc 5 phút là giả định |
| S4 | Quét như S3 ở BD. Ở giây thứ 60, 4 kiosk BD có mạng lại sau 10 phút mất mạng, mỗi kiosk xả 200 sự kiện tồn (`recordedOffline: true`) bằng 2 lô 100 gửi tuần tự | BD | 5 phút | Tồn 540001–540800, quét mới 541001–541800 | Xả outbox không làm `scan-claims` chậm quá 800 ms (cửa sổ `window:flush`); core nhận đủ 800 sự kiện tồn |

Chạy theo thứ tự S0 → S4 trên cùng một stack: tải nhỏ trước, đạt rồi mới tăng. Tổng khoảng 75 phút chạy thật.

**Căn cứ của tải đỉnh S3.** 800 lượt trong 5 phút là khoảng 2,7 lượt/s mỗi nhà máy. Chia cho 4 cổng thì mỗi cổng khoảng 0,67 người/s, tức một người mỗi 1,5 s, gần mức tối đa một cổng xoay cho người đi qua. Vì vậy S3 gần với trần thực tế của lúc đổi ca. Tải rải đều trong 5 phút; đầu ca thật thường dồn lên rồi giảm dần (mô phỏng được bằng `ramping-arrival-rate`), T50 chưa làm.

**Cửa sổ quan sát của S4.** Gửi 800 sự kiện chỉ mất vài giây. Nếu chỉ lấy p95 trên cả 800 lượt quét của 5 phút thì vài lượt rơi vào lúc xả sẽ bị che mất. Vì vậy lượt quét trong 30 s đầu kể từ lúc xả được gắn tag `window:flush` và có ngưỡng p95 riêng. 30 s phủ dư cả lúc kiosk gửi lô lẫn lúc relay của edge (2 s một lần, mỗi lần lặp tới khi outbox rỗng) đẩy 800 dòng outbox lên RabbitMQ trên cùng database. Lần đo ở mục 9 cho thấy hai giai đoạn này chỉ kéo dài khoảng 4–5 s.

## 5. Một lượt quét trong k6

Làm giống kiosk thật (hợp đồng `scan-claims` và `events:batch`, cách làm của `code/infra/t48/kiosk-sim.mjs`):

1. Chọn kiosk theo vòng (`iterationInTest % 4`), dùng `X-Kiosk-Key` và `gateId` của kiosk đó.
2. Ký mã QR v1 mới bằng Ed25519 (WebCrypto của k6, khóa TEST ONLY) với `timeStep` hiện tại và nonce ngẫu nhiên 8 byte.
3. `POST /api/kiosk/scan-claims` với `eventId` mới. Timeout của k6 là 10 s, để đo được cả lượt quá 800 ms thay vì cắt ngang.
4. Nếu 201: `POST /api/kiosk/events:batch` với lô 1 sự kiện GRANTED. Kiosk gửi lô ngay sau mỗi lượt quét khi đang online.

Mọi sự kiện đều là GRANTED vì đây là trường hợp nặng nhất: edge xác minh lại chữ ký khi nhận lô. Ở S4, mỗi VU của scenario `backlog` là một kiosk: ký trước 200 sự kiện (rải đều trong 10 phút mất mạng), rồi gửi từng lô 100, lô sau chỉ gửi khi lô trước được nhận.

**Chống số liệu "đẹp mà sai".** Nếu cấu hình sai, mọi request có thể bị từ chối rất nhanh (400, 401) và p95 trông rất đẹp. Để tránh việc đó:

- Trước khi tạo tải, `setup()` của k6 lấy trường `decoded` của các ca hợp lệ (`expected.valid = true`) trong `docs/api/test-vectors/qr-v1.json`, mã hóa và ký lại, rồi so từng ký tự với `code` của ca đó. Ed25519 là ký tất định nên phải khớp tuyệt đối. Lệch, hoặc không ký được, thì dừng ngay (exit 108).
- Check của k6 kiểm kết quả cụ thể chứ không chỉ "status < 400":
  - `scan-claims` phải trả 201 và `kioskId` đúng kiosk đã gửi;
  - `events:batch` phải trả 200 và mọi `eventId` vừa gửi phải nằm trong `accepted`.
- Ngưỡng gồm tỉ lệ check đạt và `events_accepted` theo từng scenario, không chỉ thời gian phản hồi.
- Sau mỗi kịch bản, `count.sql` đối chiếu số dòng ở edge và core với `events_accepted` của k6.

Đã kiểm các phép chặn này có bắt được lỗi thật:

| Cố ý làm sai | Kết quả |
|---|---|
| Sửa một ký tự của một mã mong đợi trong test vector | Tự kiểm dừng, exit 108, chỉ đúng ca bị sửa |
| Chạy tự kiểm bằng k6 2.3.0 (không có Ed25519) | Dừng, exit 108 (`NotSupportedError`) |
| Chạy S0 trên stack chưa nạp seed | Trượt `checks` và `http_req_failed` của cả hai scenario (0 % đạt), `events_accepted` = 0, exit 99, dù p95 của `scan-claims` chỉ khoảng 15 ms |
| Nạp seed khi `keyVersion 1` đã là khóa khác | `RAISE EXCEPTION`, psql exit 3, không ghi gì |

## 6. File và cách tổ chức code

Script tách theo trách nhiệm. Mỗi file một việc, `load.js` chỉ ghép lại:

| File | Nội dung |
|---|---|
| `code/infra/t50/load.js` | Điểm vào k6: chọn kịch bản theo `SCENARIO=S0…S4`, `setup()` tự kiểm QR, hàm `scan` và `flushBacklog` |
| `code/infra/t50/lib/contract.js` | Hằng số của hợp đồng: 800 ms chờ claim, lô tối đa 100 sự kiện |
| `code/infra/t50/lib/qr.js` | Mã hóa và ký QR v1 theo `docs/api/qr-format.md`. Không gọi mạng |
| `code/infra/t50/lib/qr-vectors.js` | Đọc file test vector, chọn khóa test (`TEST_KEY_VERSION = 1`), tự kiểm bộ mã hóa |
| `code/infra/t50/lib/test-signer.js` | Phát mã QR mới cho một lượt quét bằng khóa test, nhập khóa một lần mỗi VU |
| `code/infra/t50/lib/kiosk-client.js` | Gọi `scan-claims` và `events:batch` như một kiosk: header, tag, check, metric |
| `code/infra/t50/lib/sites.js` | Hai nhà máy: URL edge, 4 kiosk/cổng mỗi bên |
| `code/infra/t50/lib/scenarios.js` | Bảng S0–S4 dạng dữ liệu, ngưỡng, đổi sang options của k6. Thêm kịch bản không phải sửa logic |
| `code/infra/t50/qr-selftest.js` | Chạy riêng phần tự kiểm QR, không cần stack |
| `code/infra/t50/run.sh` | `up`, `seed`, `selftest`, `S0`…`S4`, `count`, `down`; luôn nhắm project `tmc-t50` |
| `code/infra/t50/compose.t50.yml` | Ghép thêm vào `docker-compose.yml`: bỏ port ra host, tag image `tmc-backend:t50` |
| `code/infra/t50/results/` | Tóm tắt k6 của các lần chạy lại (gitignored) |
| `code/infra/t50/seed-loadtest.sql` | TEST ONLY: khóa ký test + 6 kiosk giả |
| `code/infra/t50/count.sql` | Đối chiếu edge/core theo dải `employeeId`, hai loại độ trễ |
| `docs/testing/t50/S0…S4-summary.json` | Tóm tắt k6 (`--summary-export`) của lượt đo ở mục 9, làm bằng chứng |
| `docs/testing/t50-do-tai.md` | File này: thiết kế, cách chạy lại, kết quả |

Comment trong code bằng tiếng Việt như `code/infra/t48/kiosk-sim.mjs`; tên biến, hàm bằng tiếng Anh. Không có số "ma thuật": 800 ms, 4 kiosk, mốc 5 phút, cửa sổ 30 s đều là hằng số có tên và ghi nguồn (hợp đồng, giả định).

## 7. Các phương án đã cân nhắc

- **Phạm vi:** A (chỉ S1, S2), B (thêm S3, S4), C (B + tăng tải tới khi vỡ). TV6 chọn **B**. A cho số liệu dễ đạt, ít ý nghĩa. C phụ thuộc nhiều vào laptop.
- **Cách có mã QR hợp lệ:**
  - k6 tự ký Ed25519 mỗi lượt quét: **chọn**. Giống kiosk thật, mã luôn trong cửa sổ ±1 bước.
  - Node sinh trước file mã theo từng bước 30 s: chỉ dùng **dự phòng** nếu bản k6 khóa không ký được Ed25519 (không cần đến, k6 2.4.0 ký được).
  - Mở rộng `kiosk-sim.mjs` thay cho k6: **bỏ**. `docs/design/tech-stack.md` đã chọn k6, và tự tính p95 dễ sai.
- **Cách chạy k6:** image Docker khóa phiên bản (**chọn**: không cài gì lên máy, ai chạy lại cũng ra cùng bản) hoặc cài k6 bằng winget.

## 8. Các lựa chọn TV6 tự quyết (soát lại khi review)

- Ngưỡng `scan-claims` là 800 ms theo quy tắc fail-open của hợp đồng, không lấy 2 s.
- 4 kiosk mỗi nhà máy; đỉnh = 800 lượt trong 5 phút; kiosk mất mạng 10 phút trước khi xả. Đều là giả định, báo cáo phải ghi rõ.
- Mọi lượt quét là GRANTED và gửi lô 1 sự kiện ngay sau claim.
- Tỉ lệ lỗi < 1 % là ngưỡng đạt, kỳ vọng thực tế là 0.
- Cửa sổ quan sát lúc xả outbox là 30 s.

## 9. Kết quả

### 9.1 Máy đo

| Mục | Giá trị |
|---|---|
| CPU | Intel Core i7-12700H, 14 nhân / 20 luồng |
| RAM | 32 GB |
| Hệ điều hành | Windows 11 Pro build 26200 |
| Docker | Docker Desktop 4.51.0, engine 28.5.2, WSL2 kernel 6.18; VM được 20 CPU, 15,4 GB RAM |
| Phần mềm | k6 2.4.0, JDK Temurin 21.0.13, PostgreSQL 16.15, RabbitMQ 3.13.7, image backend build từ nhánh `code/tv6-t50-k6` |
| Ghi chú | Mọi container cùng chạy trên laptop này. Trong lúc đo còn một container không liên quan của người đo, dùng khoảng 10 % một nhân CPU và 1,2 GB RAM |

### 9.2 Số liệu

Chạy ngày 24/11/2026 từ 00:53 đến 02:06 (giờ Việt Nam), lần lượt S0 → S4 trên một stack `tmc-t50` vừa dựng lại từ đầu, commit `52e96f7`. Cả 5 kịch bản đạt mọi ngưỡng (k6 exit 0). Bằng chứng: `docs/testing/t50/<S>-summary.json` (tóm tắt k6) và `docs/testing/t50/<S>-count.txt` (đối chiếu DB). Đơn vị ms.

Ngưỡng `scan_claims_over_kiosk_timeout` < 1 % (mục 2) được thêm sau lượt đo này, theo review PR #110. Vì vậy các file tóm tắt chưa có dòng ngưỡng đó, nhưng metric đã được ghi: `passes` (số lượt quá 800 ms) bằng 0 ở mọi kịch bản, kể cả cửa sổ `window:flush` của S4, nên ngưỡng mới vẫn đạt.

**`scan-claims`** (ngưỡng p95 < 800 ms):

| Kịch bản | Nhà máy | Số lượt | p50 | p95 | p99 | max | Lượt > 800 ms |
|---|---|---|---|---|---|---|---|
| S1 | BD | 800 | 9,4 | 14 | 19 | 28 | 0 |
| S2 | BD | 800 | 8,1 | 10 | 12 | 22 | 0 |
| S2 | LA | 800 | 8,5 | 12 | 17 | 42 | 0 |
| S3 | BD | 800 | 7,3 | 8,9 | 13 | 28 | 0 |
| S3 | LA | 800 | 7,4 | 9,0 | 12 | 28 | 0 |
| S4 | BD, cả 5 phút | 800 | 7,0 | 8,6 | 11 | 37 | 0 |
| S4 | BD, 30 s đầu lúc xả outbox (`window:flush`) | 80 | 7,1 | 9,6 | 23 | 31 | 0 |

**Lỗi và số sự kiện:** ở mọi kịch bản, tỉ lệ check đạt 100 %, `http_req_failed` 0 %, `dropped_iterations` 0, `events_accepted` đúng bằng số mong đợi (800 mỗi nhà máy mỗi kịch bản, thêm 800 sự kiện tồn ở S4).

**`events:batch`:**

| Loại lô | p50 | p95 | max | Ghi chú |
|---|---|---|---|---|
| Lô 1 sự kiện ngay sau lượt quét (S1–S4) | 5,6–8,0 | 7,5–13 | 30 | Theo từng kịch bản và nhà máy |
| Lô 100 sự kiện tồn (S4, 8 lô) | 491 | 501 | 501 | Khoảng 5 ms mỗi sự kiện: xác minh lại chữ ký và ghi `edge_event` + `outbox` |
| Một kiosk xả hết 200 sự kiện tồn (`backlog_flush_duration`, 4 kiosk) | 986 | 988 | 988 | 2 lô tuần tự |

**Đối chiếu DB:** mọi dải `employeeId` đều có `edge.edge_event` = số nhân viên khác nhau = `events_accepted` của k6, `edge.outbox` chưa gửi = 0, và core có đủ sự kiện của cả hai nhà máy. Tức **0 mất, 0 trùng**: 800 / 800 cho mỗi nhà máy ở S1–S3, và cả 800 lượt quét mới lẫn 800 sự kiện tồn ở S4.

**Độ trễ tới core** (từ `count.sql`):

| Kịch bản | Đại lượng | p50 | p95 | max |
|---|---|---|---|---|
| S1 | edge BD → core | 1.003 | 1.902 | 2.007 |
| S2 | edge BD → core | 1.002 | 1.907 | 2.004 |
| S3 | edge BD → core | 1.023 | 1.922 | 2.040 |
| S2 | quét → core, LA | 1.015 | 1.911 | 2.017 |
| S3 | quét → core, LA | 1.047 | 1.945 | 2.042 |
| S4 | edge BD → core, sự kiện tồn | 2.418 | 3.329 | 3.436 |

Edge → core gần như phân bố đều từ 0 đến 2 s: sự kiện chờ lần chạy kế tiếp của relay (chu kỳ 2 s), còn RabbitMQ và consumer chỉ thêm vài chục ms. Ở S4, edge nhận 800 sự kiện tồn trong khoảng 1 s và core nhận đủ trong 3,4 s sau đó.

**Nhận xét:**

- `scan-claims` có p95 dưới 15 ms ở cả S1–S4, tức khoảng 1/50 ngân sách 800 ms. Lượt chậm nhất (42 ms) cũng còn xa ngưỡng. Không lượt nào khiến kiosk phải chuyển sang offline.
- Tăng tải từ 0,44 lên 2,7 lượt/s mỗi nhà máy (S1 → S3), hay thêm nhà máy thứ hai (S2), không làm thời gian phản hồi tăng. Ở mức tải này, server chưa phải nút cổ chai.
- Xả 800 sự kiện tồn cùng lúc (S4) không làm `scan-claims` chậm đi: p95 trong cửa sổ xả là 9,6 ms so với 8,6 ms của cả kịch bản.
- Lượt chạy khói S0, chạy ngay sau khi backend khởi động, có p99 160 ms và max 217 ms, là vài request đầu lúc JVM và pool kết nối còn nguội. Từ S1 trở đi không còn hiện tượng này.
- **Rủi ro khởi động nguội cho buổi demo.** Khi review, TV1 chạy lại S0 trên máy khác (Linux, Docker 28) ngay sau `up`, `seed` và 70 s chờ ảnh chụp cấu hình. p95 vẫn thấp (BD 41 ms, LA 37 ms), nhưng BD có p99 581 ms và max **798 ms**, LA có max 619 ms, tức sát ngưỡng 800 ms. Trên máy chậm hơn, vài lượt quét đầu sau khi edge khởi động có thể quá 800 ms và kiosk đi nhánh fail-open. Trước buổi demo nên quét vài lượt khởi động sau khi bật backend.
- Thời gian phản hồi cả lượt quét ở kiosk (≤ 2 s theo QA-01) **chưa đo** (mục 1, issue #112). T50 chỉ cho biết phần server: `scan-claims` p95 dưới 15 ms. Ước tính, không phải số đo: nếu cộng thêm thời gian mở cổng của turnstile-mock (giá trị cấu hình mặc định 120 ms; mock không chạy trong stack đo tải) thì còn hơn 1,8 s cho xác minh QR cục bộ, ghi outbox IndexedDB và hiển thị. Báo cáo không nên ghi mốc 2 s là đã đạt cho tới khi #112 có số đo.
- Giới hạn:
  - Một laptop chạy cả bên tạo tải lẫn hệ thống được đo, và mạng là network ảo của Docker chứ không phải LAN nhà máy.
  - k6 gọi thẳng `http://backend:8080`, không qua proxy HTTPS (nginx, T46) mà điện thoại kiosk thật đi qua. Số đo vì vậy chưa gồm TLS và một chặng proxy.
  - Số liệu chứng minh thiết kế đủ sức ở mức tải đề bài và gấp 6 lần, chưa phải dung lượng tối đa (phương án C chưa làm).

Một lượt đo trước đó (23/11, 23:38 – 24/11, 00:50) bị bỏ: script của lần chạy bị dừng giữa chừng vẫn chạy ngầm và tạo thêm tải S2–S4 chồng lên. Phép kiểm "0 trùng" của `count.sql` phát hiện ra việc này (số dòng gấp đôi số nhân viên). Lượt đó mọi ngưỡng vẫn đạt, nhưng không dùng làm bằng chứng.

### 9.3 Cách đọc file tóm tắt JSON

`docs/testing/t50/<S>-summary.json` theo định dạng cũ của `--summary-export`:

- Trong `thresholds`, giá trị `false` nghĩa là **không trượt** (đạt). Ví dụ `"p(95)<800": false` là đạt.
- Với metric kiểu Rate như `scan_claims_over_kiosk_timeout`, `passes` là số lượt **chậm hơn** 800 ms, `fails` là số lượt nhanh hơn.

## 10. Cách chạy lại

Cần Docker Desktop và Git Bash (hoặc Docker và shell Linux/macOS), Docker Compose 2.24 trở lên. Không cần cài k6. Stack đo tải không mở port nào ra host, nên chạy được cả khi stack demo đang chạy.

```bash
cd code/infra/t50
./run.sh selftest                 # bộ mã hóa QR khớp test vector: 5/5; không cần stack
./run.sh up                       # dựng stack tmc-t50 (lần đầu build image tmc-backend:t50)
./run.sh seed                     # tự chờ backend tạo xong bảng, nạp khóa test + kiosk giả; rồi chờ khoảng 60 s cho ảnh chụp cấu hình
./run.sh S0                       # chạy khói, phải đạt mọi ngưỡng trước khi chạy tiếp
./run.sh S1                       # rồi S2, S3, S4
./run.sh count bd 510001 510800   # đối chiếu DB theo dải employeeId của kịch bản (mục 4)
./run.sh count la 620001 620800   # edge LA có DB riêng; số của core luôn đọc ở bd
./run.sh down                     # xóa stack đo tải cùng volume
```

Chạy lại một kịch bản trên cùng stack sẽ trùng dải `employeeId` và làm sai số đếm. Muốn chạy lại thì `./run.sh down`, `up`, `seed` rồi chạy từ S0.

Mỗi kịch bản ghi tóm tắt k6 ra `code/infra/t50/results/<S>-summary.json` (gitignored), không ghi đè bằng chứng đã commit trong `docs/testing/t50/`. Muốn thay bằng chứng thì chép tay file từ `results/` sang, rồi sửa số liệu ở mục 9. `run.sh` xóa file tóm tắt cũ trước khi chạy và báo lỗi nếu k6 không ghi được file mới, vì k6 vẫn thoát 0 trong trường hợp đó. Trên Linux, `run.sh` chạy k6 bằng uid của người gọi để ghi được vào thư mục repo.

## 11. Sau khi chạy

- Sửa issue #52 theo thiết kế này: thêm S2, tỉ lệ lỗi và số sự kiện ghi thành công vào "Xong khi"; ngưỡng 800 ms; phụ thuộc thật là khóa ký (T42), dùng tạm khóa TEST ONLY.
- Comment cho TV3 (Mục 3, dòng 146–148: "p95 chỉ thành tiêu chí khi nhóm thống nhất cách hiểu 2 s") và TV1 (Mục 14) kèm số liệu.
- Phần đo thời gian phản hồi cả lượt ở kiosk tách sang issue #112 (review PR #110); "Xong khi" của #52 ghi rõ việc tách này.
- PR `code/tv6-t50-k6`, ghi `Closes #52`.
