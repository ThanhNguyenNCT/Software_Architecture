# Hợp đồng API (T39)

Hợp đồng viết tay, contract-first. Backend, kiosk, web portal và turnstile-mock làm theo các file ở đây. Đổi hợp đồng thì sửa file ở đây trước, qua PR, rồi mới sửa code.

## Các file

| File | Nội dung | Ai dùng |
|---|---|---|
| [`openapi.yaml`](openapi.yaml) | OpenAPI 3.1 của backend. Tag `auth`, `qr`, `admin` (vai core) và `kiosk` (vai edge). Mỗi operation có `x-tmc-role` (core/edge) và `x-tmc-problems` (slug lỗi có thể trả) | Backend, kiosk, web portal |
| [`turnstile-mock.yaml`](turnstile-mock.yaml) | OpenAPI 3.1 của `/gates` (turnstile-mock, port 8081), gồm luồng SSE `GET /gates/stream` | Kiosk, turnstile-mock, trang mô phỏng cổng |
| [`qr-format.md`](qr-format.md) | Cấu trúc byte của mã QR v1, cách ký Ed25519, thứ tự xác minh, slug lỗi tương ứng | Backend (`qr`), kiosk |
| [`test-vectors/qr-v1.json`](test-vectors/qr-v1.json) | Ba khóa Ed25519 **chỉ để test** (ACTIVE, REVOKED, RETIRED) và 22 mã mẫu (5 hợp lệ, 17 lỗi) kèm `nowTimeStep` và kết quả mong đợi | JUnit (backend), Vitest (kiosk) |

Khóa trong `qr-v1.json` là công khai. Không dùng cho demo hay triển khai. Khóa demo sinh riêng, không commit.

## Quy ước chung

- Lỗi: `application/problem+json` theo RFC 9457, `type` = `https://tmc.example/problems/<slug>`. Client phân nhánh theo `type`.
- Web portal: session cookie. Backend dùng Spring Security `csrf.spa()`. Request đổi trạng thái gửi header `X-XSRF-TOKEN` = nguyên giá trị cookie `XSRF-TOKEN` (token thô). Token đổi sau khi đăng nhập, nên đọc lại cookie sau `POST /api/auth/login`.
- Kiosk: header `X-Kiosk-Key`. Server suy ra `kioskId` từ key. `/api/kiosk/**` chỉ xác thực bằng header này; session cookie ở đó bị bỏ qua.

## Lint

```bash
npx --yes @redocly/cli@latest lint docs/api/openapi.yaml docs/api/turnstile-mock.yaml
```

Phải không có lỗi. Các cảnh báo hiện còn và lý do giữ:

- `info-license`: repo môn học, chưa chọn license.
- `no-server-example.com`: `http://localhost:8080` / `8081` là địa chỉ demo thật.
- `no-unused-components` (turnstile-mock): `GateOpenedEvent`, `GateRejectedEvent`, `KioskHeartbeatEvent` là `data` của SSE. OpenAPI 3.1 chưa gắn schema cho từng message SSE được, nhưng giữ trong `components` để openapi-typescript sinh type.

## Xem tài liệu

```bash
npx --yes @redocly/cli@latest build-docs docs/api/openapi.yaml -o build/api.html
npx --yes @redocly/cli@latest build-docs docs/api/turnstile-mock.yaml -o build/gates.html
```

Mở file HTML bằng trình duyệt. `build/` không commit. Cách khác: kéo file yaml vào https://editor.swagger.io.

Khi backend chạy, springdoc hiện Swagger UI ở `http://localhost:8080/swagger-ui.html`. Trang đó sinh từ code, dùng để thử API; nguồn sự thật vẫn là `openapi.yaml`.

## Sinh type TypeScript (kiosk, web portal)

```bash
# trong code/kiosk hoặc code/web-portal
npx openapi-typescript ../../docs/api/openapi.yaml -o src/api/schema.d.ts
npx openapi-typescript ../../docs/api/turnstile-mock.yaml -o src/api/gates.d.ts   # chỉ kiosk
```

Dùng type với `fetch`:

```ts
import type { components } from "./api/schema";
type AttendanceEvent = components["schemas"]["AttendanceEvent"];
type BatchResult = components["schemas"]["BatchResult"];
```

Nên thêm script `"gen:api"` vào `package.json` và chạy lại mỗi khi `openapi.yaml` đổi. File sinh ra được commit để CI không phụ thuộc mạng.

## Dùng vector kiểm thử

Mỗi phần tử trong `cases` có `code`, `nowTimeStep`, `expected.valid`, `expected.problem`. Test nạp `keys` và `revocations` trong file làm keyset và danh sách thu hồi, cố định đồng hồ ở `nowTimeStep * 30` giây, rồi so kết quả xác minh với `expected`. Case hợp lệ có thêm `decoded` để so từng trường.

Lưu ý khi viết bộ xác minh:

- Cửa sổ khóa (`notBefore`, `notAfter`) so với `timeStep × 30 s` của mã, không so với `nowTimeStep`, và tính cả hai biên. Case `retired-key-issued-at-not-after` ký đúng lúc `notAfter` và quét sau 1 bước: phải hợp lệ. Bộ xác minh so với giờ quét sẽ báo nhầm `key-unknown`.
- Case `malformed-noncanonical-base64` giải bằng decoder dễ dãi ra đúng 64 byte của chữ ký thật. Decoder phải mã hóa lại và so chuỗi, nếu không case này sẽ báo hợp lệ.
