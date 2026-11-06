# Backend — Spring Boot

> Chưa khởi tạo project. Tạo bằng [Spring Initializr](https://start.spring.io) (task T40). Module ưu tiên ở M2: `qr` và `attendance`.

**Gợi ý khởi tạo:** Maven, Java 21, Spring Boot 3.x, group `vn.edu.hcmut.tmc`.
Dependencies: Spring Web, Spring Security, Spring Data JPA, PostgreSQL Driver, Spring for RabbitMQ, Validation, Actuator, Flyway.

## Module dự kiến (theo nhóm chức năng)

| Package | Chức năng |
|---|---|
| `identity` | Người dùng, vai trò, RBAC, đăng nhập |
| `qr` | Quản lý khóa ký Ed25519 (`keyVersion`), ký QR động, phát public key và danh sách thu hồi cho kiosk, cấp QR tạm |
| `gate` | Trạm cổng, kiosk, mở cổng thủ công, `TurnstileGateway` |
| `attendance` | Ghi nhận sự kiện vào/ra, anti-passback, nhận outbox từ kiosk (idempotent theo `eventId`) |
| `reporting` | Báo cáo chấm công tháng, đối soát (không có điều chỉnh chấm công thủ công) |
| `integration.hr` | Gửi dữ liệu cho HR lúc 00:30 ngày 1, API cho HR pull lại, `HrPayrollClient` |
| `audit` | Audit log mọi thao tác |

Nếu ADR chọn tách service (service-based / microservices), mỗi package trên có thể thành một service riêng trong thư mục này.
