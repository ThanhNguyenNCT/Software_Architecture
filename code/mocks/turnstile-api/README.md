# turnstile-mock

Giả lập hệ thống điều khiển cổng xoay có sẵn của TMC (T41, phần TV6, issue #43). Chỉ dùng cho demo. Kiosk gọi `open` / `reject` sau khi đã ghi sự kiện vào outbox; laptop mở trang cổng 3D nghe sự kiện qua SSE. Cổng thật thay mock mà không phải sửa kiosk, vì kiosk chỉ biết interface `TurnstileGateway` (báo cáo Mục 9).

**Hợp đồng:** [`docs/api/turnstile-mock.yaml`](../../../docs/api/turnstile-mock.yaml) (v1.1.0). Muốn đổi hành vi thì sửa hợp đồng trước, trong PR riêng.

## Chạy

```bash
# Cách 1: cùng cả stack (code/infra)
docker compose up -d --build turnstile-mock

# Cách 2: trực tiếp (JDK 21+)
./mvnw spring-boot:run

# Test (unit + MockMvc + SSE trên server thật)
./mvnw -B verify
```

Trang cổng: <http://localhost:8081/>. Thêm `?panel=1` để có thanh điều khiển.

| Tham số URL | Mặc định | Ý nghĩa |
|---|---|---|
| `gate` | `BD-G01` | Cổng mà trang phản ứng theo |
| `kiosk` | `BD-K01` | Kiosk đứng ở cổng đó (heartbeat của nó quyết định cổng mở màu xanh hay cam "offline") |
| `panel` | tắt | `1`: hiện thanh chỉnh độ trễ, tỉ lệ lỗi, bảng kiosk, nhật ký 20 sự kiện |

Mở cổng lên máy chiếu bằng `http://localhost:8081/`, còn panel thì mở ở cửa sổ khác bằng `?panel=1`.

## Cấu hình

| Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---|
| `TURNSTILE_DEFAULT_LATENCY_MS` | `120` | Độ trễ lúc khởi động, 0–10000 ms |
| `TURNSTILE_DEFAULT_FAILURE_RATE` | `0` | Tỉ lệ trả 503 lúc khởi động, 0–1 |

Giá trị sai thì app không khởi động. Lúc đang chạy, chỉnh bằng panel hoặc `PUT /gates/config`.

## Kịch bản demo

| Muốn thấy | Làm | Kết quả |
|---|---|---|
| Quét hợp lệ | Quét QR ở kiosk | Cổng mở xanh |
| Kiosk offline | `docker compose stop backend`, quét | Cổng mở màu cam "Offline: đã ghi outbox" |
| Cổng chậm | Panel: độ trễ **≥ 2500 ms** | Kiosk hết thời gian chờ ở cả lần gọi đầu lẫn lần gọi lại (mỗi lần 1 s) nên báo cổng chưa mở, còn cổng trên laptop **vẫn mở, chỉ trễ**. Sự kiện đã nằm trong outbox nên không mất chấm công |
| Cổng hơi chậm | Panel: độ trễ 1000–2000 ms | Lần gọi đầu hết thời gian chờ ở 1 s; kiosk gọi lại ngay với cùng `eventId`, lần gọi lại nhập vào lần mở đang chạy và nhận 200 khi cổng mở. Kiosk báo **đã mở** (trễ), cổng chỉ mở một lần |
| Cổng hỏng | Panel: "Cổng hỏng hẳn" (100 %) | Kiosk nhận 503, cổng báo "cổng không phản hồi", `status` = `OFFLINE` |

Kiosk gọi lại `open` cùng `eventId` khi lỗi. Mock chỉ mở cổng một lần cho mỗi `eventId`, kể cả khi lần gọi lại đến lúc lần đầu chưa xong. Kết quả 503 không được nhớ, nên lần gọi lại có thể mở được.

## Giới hạn (đã chấp nhận)

- Không xác thực, theo hợp đồng: ai cùng Wi-Fi cũng gọi được `/gates/**` qua proxy, kể cả `PUT /gates/config`. Nên demo bằng hotspot riêng của nhóm. Mỗi lần đổi cấu hình đều có log INFO kèm địa chỉ người gọi.
- Trạng thái nằm trong bộ nhớ, mất khi khởi động lại; chỉ chạy một instance.
- Phát SSE đồng bộ: một client SSE nghẽn mạng có thể làm `open` chậm theo (tối đa khoảng 3 client trong demo).

## Cấu trúc

| Gói | Nội dung |
|---|---|
| `gate` | Mở/từ chối/trạng thái cổng, idempotency theo `eventId` (`OpenRegistry`) |
| `kiosk` | Heartbeat |
| `stream` | Luồng SSE `/gates/stream`, ping 15 s |
| `config` | `GET/PUT /gates/config`, cấu hình khởi động |
| `shared` | Đọc body JSON chặt (`StrictJson`), problem+json |
| `static/` | Trang cổng (fragment `docs/design/gates/gate-b.html` chép nguyên văn), panel |
