# Kiosk — React

> Chưa khởi tạo. Tạo bằng: `npm create vite@latest . -- --template react-ts`

## Chức năng

- Quét QR qua webcam (đóng vai máy quét trong demo).
- Tự kiểm tra QR động bằng secret đã đồng bộ về kiosk → phản hồi ≤ 2 giây.
- Gọi Turnstile API (mock) để mở cổng.
- Ghi sự kiện vào **outbox** cục bộ (IndexedDB) với `eventId` duy nhất; gửi lên backend, mất mạng thì giữ lại và gửi khi có mạng.
