# Mock Turnstile API

Giả lập hệ thống điều khiển cổng xoay có sẵn của TMC. Chỉ dùng cho demo.

## API dự kiến

| Method | Path | Mô tả |
|---|---|---|
| `POST` | `/gates/{gateId}/open` | Mở cổng cho 1 lượt (body: `direction` = `IN` / `OUT`) |
| `POST` | `/gates/{gateId}/close` | Đóng cổng |
| `GET` | `/gates/{gateId}/status` | Trạng thái cổng |

Có thể cấu hình độ trễ và tỉ lệ lỗi giả lập để kiểm thử NFR.
