# Định dạng mã QR v1

Mã QR động của nhân viên. Core ký bằng Ed25519, kiosk xác minh bằng public key, không cần gọi server. Mã đổi mỗi 30 giây, mỗi mã dùng một lần.

Vector kiểm thử: [`test-vectors/qr-v1.json`](test-vectors/qr-v1.json). JUnit (backend) và Vitest (kiosk) phải chạy qua toàn bộ vector này.

## 1. Chuỗi mã

```
v1.<base64url(payload)>.<base64url(signature)>
```

- `v1`: phiên bản định dạng. Đổi cấu trúc thì tăng lên `v2`, kiosk từ chối phiên bản lạ.
- base64url theo RFC 4648 §5 (`A–Z a–z 0–9 - _`), **không có** ký tự đệm `=`.
- base64url phải ở dạng chuẩn tắc (canonical). Chữ ký 64 byte mã thành 86 ký tự; ký tự cuối chỉ mang 2 bit dữ liệu, 4 bit còn lại là bit đệm và phải bằng 0. Decoder phải mã hóa lại phần vừa giải và so với chuỗi gốc; khác nhau thì trả `qr-malformed`. Nhiều decoder (JDK, Node `Buffer`) bỏ qua bit đệm, nên phải tự kiểm. Không kiểm thì một mã có nhiều cách viết, và cache nonce hay so sánh chuỗi có thể bị lách.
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
| 1 | Parse | Đúng 3 phần tách bằng `.`; phần đầu là `v1`; hai phần sau là base64url hợp lệ, không padding, chuẩn tắc (mã hóa lại phải ra đúng chuỗi cũ); payload đúng 18 byte; chữ ký đúng 64 byte | `qr-malformed` |
| 2 | Tra khóa | Keyset có `keyVersion`; status `ACTIVE` hoặc `RETIRED`; `notBefore ≤ t ≤ notAfter` với `t = timeStep × 30 s` (lúc ký, không phải lúc quét); không nằm trong `revokedKeyVersions` | `key-unknown` |
| 3 | Chữ ký | Ed25519 verify đúng với khóa ở bước 2 | `signature-invalid` |
| 4 | Thời gian | `abs(timeStep − nowStep) ≤ 1`, với `nowStep = floor(giờ kiosk / 30)` | `qr-expired` |
| 5 | Thu hồi | `employeeId` không nằm trong `revokedEmployeeIds` | `employee-revoked` |
| 6 | Claim nonce | `POST /api/kiosk/scan-claims` trả 201 | `code-already-used` (409) |

Quy tắc khóa (bước 2): khóa dùng được khi và chỉ khi status ∈ {`ACTIVE`, `RETIRED`} **và** `notBefore ≤ timeStep × 30 s ≤ notAfter`. `REVOKED` không bao giờ dùng được. Không có khóa, khóa `REVOKED` hay ngoài cửa sổ đều trả `key-unknown`. Lấy giờ ký `t` chứ không lấy giờ quét, để kiosk và edge (dùng đồng hồ khác nhau) ra cùng kết quả với cùng một mã.

Lý do của thứ tự:

- Bước rẻ trước, bước tốn trước khi tin dữ liệu. Chưa qua bước 3 thì `employeeId` trong payload **chưa được xác thực**, không được dùng để kết luận gì về nhân viên đó.
- Bước 4 sau bước 3: mã quá hạn nhưng ký đúng thì báo `qr-expired` (lý do thật), không báo `signature-invalid`.
- Bước 6 cần mạng. Kiosk sinh `eventId` rồi gửi `{eventId, code, gateId}`. Edge tự giải các trường từ `code`, xác minh lại khóa, chữ ký và cửa sổ ±1 bước theo đồng hồ edge, rồi mới claim. Cùng kiosk gửi lại cùng `eventId` (retry) nhận 201 với claim gốc. Khác kiosk hoặc khác `eventId` thì 409, kể cả từ cùng kiosk. Edge trả 409 cho mọi xung đột claim, kể cả unique violation khi hai request đồng thời; không bao giờ trả 5xx cho xung đột.
- Mã bị dùng hai lần khi offline được core phát hiện sau, theo `(employeeId, qrTimeStep, nonce)`.

### Quy tắc fail-open

Kiosk mở khi lỗi (fail-open) có giới hạn, vì Issue 1 yêu cầu cổng vẫn chạy khi mất mạng.

Kiosk **chỉ** coi là offline khi gọi `POST /api/kiosk/scan-claims`:

- hết 800 ms chưa có phản hồi, hoặc
- lỗi kết nối, không nhận được phản hồi nào, hoặc
- nhận HTTP 502, 503 hoặc 504.

Khi offline, kiosk quyết định theo bước 1–5 và ghi `recordedOffline: true`. Mọi phản hồi khác 201 là từ chối, không phải offline:

| Phản hồi | Kiosk làm gì |
|---|---|
| 400 (`validation-failed`, `qr-malformed`, `key-unknown`, `signature-invalid`, `qr-expired`) | Từ chối lượt quét |
| 401 `kiosk-unauthenticated` | Từ chối lượt quét |
| 403 `employee-revoked` | Từ chối lượt quét, **vẫn tiếp tục quét** |
| 403 `kiosk-revoked` | Từ chối, ngừng quét, hiện "kiosk đã bị thu hồi" |
| 409 `code-already-used` | Từ chối lượt quét |
| 500 và mọi status khác | Từ chối lượt quét |

Chỉ `kiosk-revoked` làm kiosk ngừng quét. Hai loại 403 phân biệt theo `type`, không theo status.

Ở `POST /api/kiosk/scan-claims`, lỗi của `code` chia hai loại. `code` không khớp regex của schema (`^v1\.[A-Za-z0-9_-]{24}\.[A-Za-z0-9_-]{86}$`) là lỗi body → `validation-failed`. `code` khớp regex nhưng base64url không chuẩn tắc hoặc giải ra sai độ dài → `qr-malformed`, giống bước 1 ở kiosk.

Rủi ro của fail-open bị chặn bởi:

- **Cache nonce cục bộ.** Khóa cache là `(employeeId, timeStep, nonce)`. Kiosk xóa mục có `timeStep < nowStep − 1`, vì mã đó đã hết hạn ở bước 4. Cache lưu trong IndexedDB nên còn sau khi tải lại trang. Cùng một kiosk không bao giờ chấp nhận một mã hai lần, kể cả khi offline.
- **Cửa sổ thời gian.** Dùng lại ở kiosk **khác** chỉ làm được trong cửa sổ ±1 bước (tối đa khoảng 90 s, với mã chụp lén từ điện thoại người khác).
- **Phát hiện khi đồng bộ.** Edge/core phát hiện trùng và tạo cảnh báo (UC-21) để bảo vệ xử lý.
- **Tuổi cấu hình.** Khi online, kiosk làm mới keyset (`GET /api/kiosk/keys`) và danh sách thu hồi (`GET /api/kiosk/revocations`) ít nhất 5 phút một lần. Nếu lần làm mới thành công gần nhất cũ hơn `maxConfigAge` (mặc định 24 giờ, cấu hình được), kiosk từ chối mọi lượt quét và hiện "cần kết nối để cập nhật". Đây là giới hạn có chủ ý: kiosk mất mạng lâu không được tiếp tục mở cổng bằng danh sách thu hồi cũ.
- Muốn chặt hơn ở cổng nhạy cảm thì cấu hình kiosk từ chối khi offline. Đây là tùy chọn triển khai, không phải mặc định.

### Ghi sự kiện

- Lỗi ở bước 1: không có payload, kiosk chỉ gọi `POST /gates/{gateId}/reject` (không có `eventId`), không tạo `AttendanceEvent`.
- Lỗi từ bước 2 trở đi: tạo `AttendanceEvent` với `result = DENIED`, `denyReason = <slug>`. `employeeId` trong sự kiện `DENIED` coi là chưa xác thực; core lưu sự kiện làm bản ghi kiểm toán và không bao giờ tính vào chấm công.
- Đạt cả 6 bước (hoặc 1–5 khi offline): `result = GRANTED`, ghi outbox **trước** khi gọi `POST /gates/{gateId}/open`.
- Mọi `AttendanceEvent` mang `code` nguyên văn. Khi nhận sự kiện `GRANTED` qua `POST /api/kiosk/events:batch`, edge xác minh lại chữ ký bằng public key đã đồng bộ (`edge.public_key`) và so `employeeId`, `qrTimeStep`, `keyVersion`, `nonce` với giá trị giải từ `code`. Chữ ký sai → `rejected[]` với `signature-invalid`; trường lệch → `rejected[]` với `validation-failed`. Như vậy lộ `X-Kiosk-Key` thôi thì không giả được sự kiện `GRANTED`.
- Bước xác minh lại ở edge **chỉ áp dụng cho sự kiện `GRANTED`**. Sự kiện `DENIED` vào `accepted` kể cả khi `code` không qua xác minh (ví dụ `denyReason` là `key-unknown` hay `signature-invalid`). Sự kiện `DENIED` không mở được cổng, còn giữ lại thì có bằng chứng về các lần thử tấn công (Issue 2).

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
- Kiosk mất kết nối quá `maxConfigAge` (mặc định 24 giờ) thì ngừng cho qua, cho tới khi làm mới được keyset và danh sách thu hồi.
