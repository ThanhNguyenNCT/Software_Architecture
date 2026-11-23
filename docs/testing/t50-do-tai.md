# T50 — Đo tải Device API của edge bằng k6

Issue #52 (TV6). Trạng thái: **thiết kế, chưa chạy**. Mục 9 (kết quả) điền sau khi chạy; TV1 lấy số liệu ở đó cho Mục 14 "Đo tải (T50)".

## 1. Mục tiêu và phạm vi

Kiểm chứng NFR-PER-01 / QA-01 (Mục 3) ở phần server mà kiosk gọi: mỗi nhà máy 800 lượt quét trong 30 phút, hai nhà máy chạy đồng thời 1.600 lượt, kiosk phản hồi ≤ 2 s. Thêm hai kịch bản (phương án B đã chọn): tải đỉnh lúc đổi ca và kiosk xả outbox sau khi có mạng lại.

Không làm trong T50:

- Không đo thời gian xác minh QR cục bộ và camera của kiosk PWA. k6 không chạy được trình duyệt; phần đó thuộc kiosk (T44).
- Không tăng tải tới khi hệ thống vỡ (phương án C). Chỉ làm nếu còn thời gian sau khi xong B.
- Không sửa backend. Nếu đo ra chậm thì ghi lại và mở issue riêng.
- Không sửa Mục 14 (TV1) và Mục 3 (TV3). Góp ý bằng comment.

## 2. Đo gì, ngưỡng nào

Mốc 2 s là cho **cả lượt quét ở kiosk**: xác minh cục bộ, `scan-claims`, mở cổng, hiển thị. Riêng `scan-claims`, hợp đồng (`docs/api/openapi.yaml`, quy tắc fail-open) cho kiosk chờ tối đa **800 ms**. Quá 800 ms thì kiosk coi là offline và mở cổng theo kết quả cục bộ, mất phần chống dùng lại mã giữa các kiosk. Vì vậy ngưỡng của server là 800 ms, không phải 2 s.

| Chỉ số | Ngưỡng đạt | Ghi chú |
|---|---|---|
| `scan-claims`: p95 thời gian phản hồi | < 800 ms | Báo thêm p50, p99, max và % lượt > 800 ms (số lượt kiosk sẽ chuyển offline) |
| Tỉ lệ lỗi: status khác 201/200 hoặc lỗi mạng | < 1 % | Kỳ vọng 0. Mọi mã đều mới và hợp lệ nên 400/409 cũng tính là lỗi |
| `events:batch`: p95, max | Chỉ báo, không có ngưỡng | Gửi nền, không nằm trên đường 2 s |
| Dữ liệu sau khi outbox edge về 0 | core = edge = số lượt GRANTED k6 gửi; `count(DISTINCT event_id)` = số dòng | 0 mất, 0 trùng |
| Độ trễ edge → core: `core.attendance_event.received_at − edge.outbox.created_at` | Chỉ báo p95, max | Đi qua outbox + RabbitMQ |
| S4: thời gian xả hết 800 sự kiện tồn; thời gian tới khi core đủ 800 | Chỉ báo | `scan-claims` trong lúc xả vẫn phải p95 < 800 ms |

## 3. Môi trường

- Stack của repo: `docker compose -p tmc-t50 --profile edge2 up -d --build`. BD là `backend` (core + edge, port 8080), LA là `backend-edge2` (edge, port 8090, DB riêng). Không cần cert mkcert: `proxy` dừng nhưng không ảnh hưởng.
- `code/infra/t50/seed-loadtest.sql` (**TEST ONLY**, chỉ chạy trên stack thử) thêm:
  - public key `keyVersion 1` của `docs/api/test-vectors/qr-v1.json` vào `core.signing_key`, như T48 đã làm;
  - kiosk giả `BD-K03`, `BD-K04`, `LA-K01`…`LA-K04` vào `core.kiosk`, key dạng `t50-kiosk-key-<id>` (hash SHA-256 giống seed dev).

  Ảnh chụp cấu hình mang chúng xuống hai edge trong ≤ 60 s.
- k6 chạy bằng image Docker `grafana/k6` khóa phiên bản (≥ 2.4, bản đầu tiên có Ed25519 trong WebCrypto), nối vào network `tmc-t50_default`, gọi `http://backend:8080` và `http://backend-edge2:8080`.
- Ghi cấu hình máy đo: CPU, số nhân, RAM, Windows, phiên bản Docker Desktop và tài nguyên cấp cho VM, phiên bản image, phiên bản k6, commit SHA. Mọi thứ (k6, backend, PostgreSQL, RabbitMQ) chạy trên **một laptop**, nên k6 tranh CPU với hệ thống được đo. Số đo vì vậy là giới hạn trên thận trọng, không phải số của server thật.

## 4. Kịch bản

Mỗi nhà máy giả định **4 kiosk** (4 cổng). Mục 3 chưa có số cổng nên đây là giả định của T50. Mỗi nhân viên quét một lần (IN). Mỗi kịch bản dùng dải `employeeId` riêng để đếm riêng trong DB.

| Mã | Tải | Nhà máy | Thời lượng | Dải employeeId | Kiểm chứng |
|---|---|---|---|---|---|
| S0 | Chạy khói: 30 lượt trong 1 phút | BD + LA | 1 phút | BD 500001–500030, LA 600001–600030 | Stack, khóa ký, kiosk giả đã xuống hai edge. Không đạt thì không chạy S1–S4 |
| S1 | 800 lượt đều trong 30 phút (0,44 lượt/s) | BD | 30 phút | 510001–510800 | Đúng đề, một nhà máy |
| S2 | Mỗi nhà máy 800 lượt đều trong 30 phút, tổng 1.600 | BD + LA đồng thời | 30 phút | BD 520001–520800, LA 620001–620800 | Đúng đề, hai nhà máy |
| S3 | Mỗi nhà máy 800 lượt dồn trong 5 phút (≈ 2,7 lượt/s, gấp 6 lần trung bình) | BD + LA đồng thời | 5 phút | BD 530001–530800, LA 630001–630800 | Tải đỉnh đổi ca. Mốc 5 phút là giả định |
| S4 | 4 kiosk BD, mỗi kiosk tồn 200 sự kiện ghi lúc offline (`recordedOffline: true`), xả bằng lô 100 tuần tự khi có mạng lại. Cùng lúc quét mới ở tốc độ S3 | BD | 5 phút | Tồn 540001–540800, quét mới 541001–541800 | Xả outbox không làm `scan-claims` chậm quá 800 ms; core nhận đủ |

Chạy theo thứ tự S0 → S4 trên cùng một stack: tải nhỏ trước, đạt rồi mới tăng. Tổng khoảng 75 phút chạy thật.

## 5. Một lượt quét trong k6

Làm giống kiosk thật (hợp đồng `scan-claims` và `events:batch`, cách làm của `code/infra/t48/kiosk-sim.mjs`):

1. Chọn kiosk theo vòng (`iterationInTest % 4`), dùng `X-Kiosk-Key` và `gateId` của kiosk đó.
2. Ký mã QR v1 mới bằng Ed25519 (WebCrypto của k6, khóa TEST ONLY) với `timeStep` hiện tại và nonce ngẫu nhiên 8 byte.
3. `POST /api/kiosk/scan-claims` với `eventId` mới. Timeout của k6 là 10 s, để đo được cả lượt quá 800 ms thay vì cắt ngang.
4. Nếu 201: `POST /api/kiosk/events:batch` với lô 1 sự kiện GRANTED. Kiosk gửi lô ngay sau mỗi lượt quét khi đang online.

Mọi sự kiện đều là GRANTED vì đây là trường hợp nặng nhất: edge xác minh lại chữ ký khi nhận lô. Tag k6 theo endpoint và nhà máy để tách số liệu.

**Chống số liệu "đẹp mà sai".** Nếu cấu hình sai, mọi request có thể bị từ chối rất nhanh (400, 401) và p95 trông rất đẹp. Để tránh việc đó:

- Trước khi tạo tải, `setup()` của k6 lấy trường `decoded` của các ca hợp lệ (`expected.valid = true`) trong `docs/api/test-vectors/qr-v1.json`, mã hóa và ký lại, rồi so từng ký tự với `code` của ca đó. Ed25519 là ký tất định nên phải khớp tuyệt đối. Lệch thì dừng ngay.
- Check của k6 kiểm kết quả cụ thể chứ không chỉ "status < 400":
  - `scan-claims` phải trả 201 và `kioskId` đúng kiosk đã gửi;
  - `events:batch` phải trả 200 và `eventId` vừa gửi phải nằm trong `accepted`.
- Ngưỡng k6 gồm cả tỉ lệ check đạt, không chỉ thời gian phản hồi.
- Sau mỗi kịch bản, `count.sql` đối chiếu số dòng ở edge và core với số lượt k6 báo. Đây là phép kiểm "tính năng có thật sự chạy" cuối cùng.

## 6. File sẽ thêm và cách tổ chức code

Script tách theo trách nhiệm. Mỗi file một việc, `load.js` chỉ ghép lại:

| File | Nội dung |
|---|---|
| `code/infra/t50/load.js` | Điểm vào k6: chọn kịch bản theo biến `SCENARIO=S0…S4`, ngưỡng, `setup()` tự kiểm |
| `code/infra/t50/lib/qr.js` | Mã hóa và ký QR v1 theo `docs/api/qr-format.md`. Không gọi mạng, kiểm được bằng test vector |
| `code/infra/t50/lib/kiosk-client.js` | Gọi `scan-claims` và `events:batch` như một kiosk: header, tag, check |
| `code/infra/t50/lib/sites.js` | Hai nhà máy: URL edge, 4 kiosk/cổng mỗi bên, dải `employeeId` theo kịch bản |
| `code/infra/t50/lib/scenarios.js` | Bảng S0–S4 dạng dữ liệu (tốc độ, thời lượng, nhà máy). Thêm kịch bản không phải sửa logic |
| `code/infra/t50/seed-loadtest.sql` | TEST ONLY: khóa ký test + 6 kiosk giả |
| `code/infra/t50/count.sql` | Đếm edge/core theo dải `employeeId`, độ trễ edge → core |
| `docs/testing/t50/S0…S4-summary.json` | Tóm tắt k6 (`--summary-export`) làm bằng chứng |
| `docs/testing/t50-do-tai.md` | File này: thiết kế, cách chạy lại, kết quả |

Comment trong code bằng tiếng Việt như `code/infra/t48/kiosk-sim.mjs`; tên biến, hàm bằng tiếng Anh. Không có số "ma thuật": 800 ms, 4 kiosk, mốc 5 phút đều là hằng số có tên và ghi nguồn (hợp đồng, giả định). Cập nhật thêm dòng `testing/` trong `docs/AGENTS.md`.

## 7. Các phương án đã cân nhắc

- **Phạm vi:** A (chỉ S1, S2), B (thêm S3, S4), C (B + tăng tải tới khi vỡ). TV6 chọn **B**. A cho số liệu dễ đạt, ít ý nghĩa. C phụ thuộc nhiều vào laptop.
- **Cách có mã QR hợp lệ:**
  - k6 tự ký Ed25519 mỗi lượt quét: **chọn**. Giống kiosk thật, mã luôn trong cửa sổ ±1 bước.
  - Node sinh trước file mã theo từng bước 30 s: chỉ dùng **dự phòng** nếu bản k6 khóa không ký được Ed25519.
  - Mở rộng `kiosk-sim.mjs` thay cho k6: **bỏ**. `docs/design/tech-stack.md` đã chọn k6, và tự tính p95 dễ sai.
- **Cách chạy k6:** image Docker khóa phiên bản (**chọn**: không cài gì lên máy, ai chạy lại cũng ra cùng bản) hoặc cài k6 bằng winget.

## 8. Các lựa chọn TV6 tự quyết (soát lại khi review)

- Ngưỡng `scan-claims` là 800 ms theo quy tắc fail-open của hợp đồng, không lấy 2 s.
- 4 kiosk mỗi nhà máy; đỉnh = 800 lượt trong 5 phút. Cả hai đều là giả định, báo cáo phải ghi rõ.
- Mọi lượt quét là GRANTED và gửi lô 1 sự kiện ngay sau claim.
- Tỉ lệ lỗi < 1 % là ngưỡng đạt, kỳ vọng thực tế là 0.

## 9. Kết quả

Chưa chạy.

## 10. Sau khi chạy

- Sửa issue #52 theo thiết kế này: thêm S2, tỉ lệ lỗi và số sự kiện ghi thành công vào "Xong khi"; ngưỡng 800 ms; phụ thuộc thật là khóa ký (T42), dùng tạm khóa TEST ONLY.
- Comment cho TV3 (Mục 3, dòng 146–148: "p95 chỉ thành tiêu chí khi nhóm thống nhất cách hiểu 2 s") và TV1 (Mục 14) kèm số liệu.
- PR `code/tv6-t50-k6`, ghi `Closes #52`.
