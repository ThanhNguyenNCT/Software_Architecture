# Định dạng mã QR v1

Mã QR động của nhân viên. Core ký bằng Ed25519, kiosk xác minh bằng public key, không cần gọi server. Mã đổi mỗi 30 giây, mỗi mã dùng một lần.

Vector kiểm thử: [`test-vectors/qr-v1.json`](test-vectors/qr-v1.json). JUnit (backend) và Vitest (kiosk) phải chạy qua toàn bộ vector này.

## 1. Chuỗi mã

```
v1.<base64url(payload)>.<base64url(signature)>
```

- `v1`: phiên bản định dạng. Đổi cấu trúc thì tăng lên `v2`, kiosk từ chối phiên bản lạ.
- base64url theo RFC 4648 §5 (`A–Z a–z 0–9 - _`), **không có** ký tự đệm `=`.
- Ví dụ thật (lấy từ vector `valid-current-step`):

```
v1.AAGGygOQqHgAAbZW-2NKRf3T.jJsFG-qjfT1ONbZkr_CUFUNaNkjkpuCtUF6K6FOwUu1BZxeBFjWkxZf4WGb6ujG_g7Q9cFhpeJhrAmvbacMcDA
```

## 2. Payload: 18 byte, big-endian

| Offset | Độ dài | Trường | Kiểu | Ý nghĩa |
|---|---|---|---|---|
| 0 | 4 | `employeeId` | u32 | Mã số nội bộ của nhân viên |
| 4 | 4 | `timeStep` | u32 | `floor(unixSeconds / 30)` lúc ký |
| 8 | 2 | `keyVersion` | u16 | Phiên bản khóa đã ký |
| 10 | 8 | `nonce` | 8 byte | Ngẫu nhiên (CSPRNG), để mỗi mã là duy nhất |

Payload ví dụ trên giải ra: `employeeId = 100042`, `timeStep = 59811960` (01:00:00Z ngày 11/11/2026), `keyVersion = 1`, `nonce = tlb7Y0pF_dM`.

## 3. Ký

- Thuật toán: Ed25519 (RFC 8032), không pre-hash, không context.
- Dữ liệu được ký: **các byte ASCII của chuỗi `"v1." + base64url(payload)`**, tức đúng phần đứng trước dấu chấm thứ hai. Giống cách JWS ký, nên kiosk xác minh trên chính chuỗi đã quét, không phải mã hóa lại.
- Chữ ký: 64 byte.
- Khóa riêng chỉ nằm ở core (file PKCS#8 mount qua volume). Kiosk nhận public key thô 32 byte qua `GET /api/kiosk/keys`.

Java: `Signature.getInstance("Ed25519")`. Trình duyệt: `crypto.subtle.verify("Ed25519", key, sig, data)`, dự phòng `@noble/ed25519`.

## 4. Thứ tự xác minh ở kiosk

Dừng ở bước đầu tiên lỗi. Slug là phần cuối của `https://tmc.example/problems/<slug>`.

| # | Bước | Điều kiện đạt | Lỗi → slug |
|---|---|---|---|
| 1 | Parse | Đúng 3 phần tách bằng `.`; phần đầu là `v1`; hai phần sau là base64url hợp lệ, không padding; payload đúng 18 byte; chữ ký đúng 64 byte | `qr-malformed` |
| 2 | Tra khóa | Keyset có `keyVersion`; status `ACTIVE`, hoặc `RETIRED` và giờ quét ≤ `notAfter`; giờ quét ≥ `notBefore`; không nằm trong `revokedKeyVersions` | `key-unknown` |
| 3 | Chữ ký | Ed25519 verify đúng với khóa ở bước 2 | `signature-invalid` |
| 4 | Thời gian | `abs(timeStep − nowStep) ≤ 1`, với `nowStep = floor(giờ kiosk / 30)` | `qr-expired` |
| 5 | Thu hồi | `employeeId` không nằm trong `revokedEmployeeIds` | `employee-revoked` |
| 6 | Claim nonce | `POST /api/kiosk/scan-claims` trả 201 | `code-already-used` (409) |

Lý do của thứ tự:

- Bước rẻ trước, bước tốn trước khi tin dữ liệu. Chưa qua bước 3 thì `employeeId` trong payload **chưa được xác thực**, không được dùng để kết luận gì về nhân viên đó.
- Bước 4 sau bước 3: mã quá hạn nhưng ký đúng thì báo `qr-expired` (lý do thật), không báo `signature-invalid`.
- Bước 6 cần mạng. Kiosk chờ tối đa 800 ms; hết giờ thì coi như offline, quyết định theo bước 1–5 và ghi `recordedOffline: true`. Mã bị dùng hai lần khi offline được core phát hiện sau, theo `(employeeId, qrTimeStep, nonce)`.
- Đây là chủ ý mở khi lỗi (fail-open) có giới hạn, vì Issue 1 yêu cầu cổng vẫn chạy khi mất mạng. Rủi ro bị chặn bởi:
  - Kiosk giữ cache cục bộ các nonce đã dùng trong 3 bước thời gian (90 s). Cùng một kiosk không bao giờ chấp nhận một mã hai lần, kể cả khi offline.
  - Dùng lại ở kiosk **khác** chỉ làm được trong cửa sổ ±1 bước (tối đa khoảng 90 s, với mã chụp lén từ điện thoại người khác).
  - Lúc đồng bộ, edge/core phát hiện trùng và tạo cảnh báo (UC-21) để bảo vệ xử lý.
  - Muốn chặt hơn ở cổng nhạy cảm thì cấu hình kiosk từ chối khi offline. Đây là tùy chọn triển khai, không phải mặc định.

Ghi sự kiện:

- Lỗi ở bước 1: không có payload, kiosk chỉ gọi `POST /gates/{gateId}/reject` (không có `eventId`), không tạo `AttendanceEvent`.
- Lỗi từ bước 2 trở đi: tạo `AttendanceEvent` với `result = DENIED`, `denyReason = <slug>`. Với `key-unknown` và `signature-invalid`, `employeeId` trong sự kiện là giá trị chưa xác thực; core không tính nó vào chấm công.
- Đạt cả 6 bước (hoặc 1–5 khi offline): `result = GRANTED`, ghi outbox **trước** khi gọi `POST /gates/{gateId}/open`.

## 5. Vì sao không dùng JWT

JWT/JWS có header JSON (`{"alg":"EdDSA","typ":"JWT"}`) và tên trường trong payload. Cùng bốn trường, chuỗi JWS dài khoảng 195 ký tự so với 114 ký tự của v1, tức QR dày hơn khoảng 1,7 lần và camera điện thoại đọc chậm hơn. JWT còn có lớp lỗi quen thuộc là tin trường `alg` do client gửi (`alg: none`, nhầm thuật toán). v1 cố định thuật toán theo phiên bản nên không có trường `alg` để tấn công. Chi phí là phải tự viết parser 18 byte, việc này nhỏ và có vector kiểm thử đi kèm.

## 6. Kích thước

| Phần | Byte | Ký tự |
|---|---|---|
| `v1.` | | 3 |
| payload | 18 | 24 |
| `.` | | 1 |
| chữ ký | 64 | 86 |
| **Tổng** | | **114** |

Base64url có chữ thường nên QR phải dùng chế độ byte. 114 byte vừa QR version 7 (45×45 module) ở mức sửa lỗi M (tối đa 122 byte), hoặc version 6 (41×41) ở mức L. Điện thoại hiển thị ở mức M.

## 7. Giới hạn đã biết

- `employeeId` u32: tối đa 4.294.967.295, đủ cho TMC. API dùng int64 nhưng giá trị phải nằm trong u32.
- `timeStep` u32 đủ tới năm 6053.
- Đồng hồ kiosk lệch quá 30 giây thì mã hợp lệ bị báo `qr-expired`. Kiosk đồng bộ giờ với edge (NTP trong LAN).
- Ai chụp được màn hình QR thì dùng được trong cửa sổ ±1 chu kỳ, trừ khi bước 6 chặn (LAN còn). Đây là rủi ro đã ghi trong báo cáo.
