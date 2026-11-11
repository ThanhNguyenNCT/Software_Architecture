# Kiosk — React

> Chưa khởi tạo. Tạo bằng: `npm create vite@latest . -- --template react-ts`

## Chức năng

- Chạy dạng PWA trên điện thoại, quét QR bằng camera điện thoại (BarcodeDetector, dự phòng `@zxing/browser`). HTTPS trong LAN bằng mkcert. Xem `docs/design/DESIGN-SYSTEM.md` và T44.
- Tự kiểm tra QR động bằng public key Ed25519 đã đồng bộ về kiosk (không giữ khóa ký) → phản hồi ≤ 2 giây.
- Gọi Turnstile API (mock) để mở cổng.
- Ghi sự kiện vào **outbox** cục bộ (IndexedDB) với `eventId` duy nhất **trước khi** mở cổng; không ghi được thì không mở. Gửi lên backend, mất mạng thì giữ lại và gửi khi có mạng; chỉ xóa khỏi outbox khi backend xác nhận.
