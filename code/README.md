# Mã nguồn — Milestone 2

Khung thư mục cho phần hiện thực. Đề M2 chưa công bố; cách chia service trong backend sẽ chốt theo ADR về architecture style (mốc G2, 17/10/2026).

## Thành phần

| Thư mục | Vai trò | Công nghệ | Port (demo) |
|---|---|---|---|
| [`backend/`](backend/) | API nghiệp vụ: người dùng & RBAC, QR, trạm cổng, chấm công, báo cáo, audit, tích hợp HR | Java 21, Spring Boot 3 | 8080 |
| [`web-portal/`](web-portal/) | Portal cho Employee (hiện QR động), HR, Supervisor, Admin, Executive | React + TypeScript (Vite) | 5173 |
| [`kiosk/`](kiosk/) | Ứng dụng tại cổng: quét QR bằng webcam, tự kiểm tra QR, outbox khi mất mạng | React + TypeScript (Vite) | 5174 |
| [`mocks/turnstile-api/`](mocks/turnstile-api/) | Giả lập API mở/đóng cổng xoay | Spring Boot (nhỏ) | 8081 |
| [`mocks/hr-api/`](mocks/hr-api/) | Giả lập HR/Payroll nhận dữ liệu chấm công | Spring Boot (nhỏ) | 8082 |
| [`infra/`](infra/) | `docker-compose.yml`, biến môi trường | Docker Compose | — |

Hạ tầng dùng chung: PostgreSQL (5432), RabbitMQ (5672, UI 15672).

## Chạy môi trường demo

```bash
cd code/infra
cp .env.example .env
docker compose up -d          # hiện chỉ có PostgreSQL + RabbitMQ
```

Khi từng service có Dockerfile, bỏ comment service tương ứng trong `infra/docker-compose.yml`.

Điện thoại cần cùng mạng wifi với laptop để mở web portal hiển thị QR (dùng IP LAN của laptop, không dùng `localhost`).

## Quy ước

- Mỗi thư mục có README riêng: cách chạy, biến môi trường, API chính.
- Giao tiếp với hệ thống ngoài (Turnstile, HR) đi qua interface (ví dụ `TurnstileGateway`, `HrPayrollClient`) để thay qua lại giữa mock và hệ thống thật — đúng nguyên tắc Dependency Inversion trong báo cáo.
- Không commit secret; dùng `.env` (đã ignore) và cập nhật `.env.example`.
- Nhánh: `code/<mã-tv>-<nội-dung>`, mở PR như phần báo cáo.
