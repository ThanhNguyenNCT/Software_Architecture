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
| [`infra/`](infra/) | `docker-compose.yml`, biến môi trường, proxy HTTPS nginx (mkcert) | Docker Compose | 80, 443, 8443 |

Hạ tầng dùng chung: PostgreSQL (5432), RabbitMQ (5672, UI 15672). Port 5173/5174 là Vite dev; khi chạy bằng compose, điện thoại vào qua proxy: web-portal `https://<IP-LAN>`, kiosk `https://<IP-LAN>:8443`.

## Chạy môi trường demo

Hướng dẫn đầy đủ, gồm các bước mkcert phải làm bằng tay và cài root CA trên điện thoại: [`infra/README.md`](infra/README.md).

```bash
cd code/infra
cp .env.example .env
# tạo cert: mkcert -cert-file certs/tmc.pem -key-file certs/tmc-key.pem <IP-LAN> localhost 127.0.0.1
docker compose up -d --build  # PostgreSQL + RabbitMQ + backend (core,edge, có dữ liệu mẫu) + proxy HTTPS
```

Thêm edge thứ hai (database riêng): `docker compose --profile edge2 up -d`. `kiosk`, `web-portal`, `turnstile-mock`, `hr-mock` đang sau profile cho tới khi app có mã nguồn build được (T41, T44, T45); xem `infra/README.md`.

Điện thoại cần cùng mạng wifi với laptop (dùng IP LAN của laptop, không dùng `localhost`).

## Quy ước

- Mỗi thư mục có README riêng: cách chạy, biến môi trường, API chính.
- Giao tiếp với hệ thống ngoài (Turnstile, HR) đi qua interface (ví dụ `TurnstileGateway`, `HrPayrollClient`) để thay qua lại giữa mock và hệ thống thật — đúng nguyên tắc Dependency Inversion trong báo cáo.
- Không commit secret; dùng `.env` (đã ignore) và cập nhật `.env.example`.
- Nhánh: `code/<mã-tv>-<nội-dung>`, mở PR như phần báo cáo.
