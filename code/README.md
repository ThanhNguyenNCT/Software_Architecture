# Mã nguồn — Milestone 2

Khung thư mục cho phần hiện thực. Đề M2 yêu cầu hiện thực ít nhất một module chính; nhóm chọn **ghi nhận sự kiện chấm công**, chạy từ đầu đến cuối:

- `web-portal` hiển thị QR động cho nhân viên (lấy mã đã ký từ backend).
- `kiosk` quét QR, xác minh chữ ký Ed25519 bằng public key, ghi outbox trước khi gọi `turnstile-mock` mở cổng, đồng bộ sự kiện khi có mạng.
- `backend` (package `qr`, `attendance`) ký mã, phát public key và danh sách thu hồi, nhận lô sự kiện idempotent theo `eventId`.

Gửi dữ liệu HR, báo cáo và quản trị chỉ mô tả trong báo cáo, chưa hiện thực.

## Thành phần

| Thư mục | Vai trò | Công nghệ | Port (demo) |
|---|---|---|---|
| [`backend/`](backend/) | API nghiệp vụ: người dùng & RBAC, QR, trạm cổng, chấm công, báo cáo, audit, tích hợp HR | Java 21, Spring Boot 4.1 | 8080 |
| [`web-portal/`](web-portal/) | Portal cho Employee (hiện QR động), HR, Supervisor, Admin, Executive | React + TypeScript (Vite) | 5173 |
| [`kiosk/`](kiosk/) | Ứng dụng tại cổng: quét QR bằng camera điện thoại (PWA), tự kiểm tra chữ ký Ed25519, outbox khi mất mạng | React + TypeScript (Vite) | 5174 |
| [`mocks/turnstile-api/`](mocks/turnstile-api/) | Giả lập API mở/đóng cổng xoay | Spring Boot (nhỏ) | 8081 |
| [`mocks/hr-api/`](mocks/hr-api/) | Giả lập HR/Payroll nhận dữ liệu chấm công | Spring Boot (nhỏ) | 8082 |
| [`infra/`](infra/) | `docker-compose.yml`, biến môi trường | Docker Compose | — |

Hạ tầng dùng chung: PostgreSQL (5432), RabbitMQ (5672, UI 15672).

## Chạy môi trường demo

```bash
cd code/infra
cp .env.example .env
docker compose up -d          # PostgreSQL + RabbitMQ + backend (core,edge, có dữ liệu mẫu)
```

Thêm edge thứ hai (database riêng): `docker compose --profile edge2 up -d`. `turnstile-mock` và `hr-mock` còn comment trong `infra/docker-compose.yml`, bỏ comment khi có Dockerfile (T41).

Điện thoại cần cùng mạng wifi với laptop để mở web portal hiển thị QR (dùng IP LAN của laptop, không dùng `localhost`).

## Quy ước

- Mỗi thư mục có README riêng: cách chạy, biến môi trường, API chính.
- Giao tiếp với hệ thống ngoài (Turnstile, HR) đi qua interface (ví dụ `TurnstileGateway`, `HrPayrollClient`) để thay qua lại giữa mock và hệ thống thật — đúng nguyên tắc Dependency Inversion trong báo cáo.
- Không commit secret; dùng `.env` (đã ignore) và cập nhật `.env.example`.
- Nhánh: `code/<mã-tv>-<nội-dung>`, mở PR như phần báo cáo.
