# Cổng cánh kính CSS 3D (phương án B, đã chốt 09/11/2026)

`gate-b.html` là **đoạn HTML** (fragment) của cổng mô phỏng, giống hệt bản trong `../mockup-m2.html`. Không cần thư viện; khoảng 4 KB gzip.

Dùng cho trang mô phỏng cổng của `turnstile-mock` (T41), đặt trong `src/main/resources/static/`.

## Cách dùng

1. Chép nội dung `gate-b.html` vào trang tĩnh của turnstile-mock. Mỗi trang chỉ đặt **một** cổng; mọi CSS đều nằm dưới class `.gb`.
2. Gọi API JavaScript:

| Hàm | Khi nào |
|---|---|
| `GateDemoB.open()` | Nhận sự kiện `gate-opened` |
| `GateDemoB.offline()` | Nhận `gate-opened` trong lúc `kiosk-heartbeat` gần nhất báo `online: false` (cổng mở theo xác minh cục bộ) |
| `GateDemoB.reject(text)` | Nhận sự kiện `gate-rejected`; đổi `reason` (slug, ví dụ `qr-expired`) sang chữ tiếng Việt rồi truyền vào |
| `GateDemoB.reset()` | Đưa cổng về trạng thái chờ |

3. Nghe sự kiện từ `GET /gates/stream` (SSE, xem `docs/api/turnstile-mock.yaml`); nếu SSE lỗi thì polling `GET /gates/{gateId}/status`.

```js
const REASON = { 'qr-expired': 'mã hết hạn', 'signature-invalid': 'mã không hợp lệ',
  'code-already-used': 'mã đã dùng', 'employee-revoked': 'nhân viên bị khóa' };
let kioskOnline = true;
const es = new EventSource('/gates/stream');
es.addEventListener('kiosk-heartbeat', e => { kioskOnline = JSON.parse(e.data).online; });
es.addEventListener('gate-opened', () => kioskOnline ? GateDemoB.open() : GateDemoB.offline());
es.addEventListener('gate-rejected', e => {
  const r = JSON.parse(e.data).reason;
  GateDemoB.reject(REASON[r] || r);
});
```

Tên sự kiện và trường lấy theo `docs/api/turnstile-mock.yaml`. Demo có 2 kiosk thì lọc theo `gateId`.

## Màu theo theme

Đặt các biến sau trên phần tử cha (lấy từ `../tokens.css`): `--gate-bg`, `--gate-fg`, `--gate-steel`, `--gate-accent`, `--gate-ok`, `--gate-bad`, `--gate-warn`. Không đặt thì dùng màu mặc định của theme "Xưởng công nghiệp". Tôn trọng `prefers-reduced-motion`.
