# Môi trường demo M2 (Docker Compose)

Một laptop chạy toàn bộ hệ thống, hai điện thoại cùng Wi-Fi:

- **Điện thoại A** mở web-portal, đăng nhập, hiện QR động.
- **Điện thoại B** mở kiosk PWA, quét QR bằng camera, mở cổng (turnstile-mock).
- **Laptop** chạy backend (core + edge), PostgreSQL, RabbitMQ, mock, proxy HTTPS và trang cổng 3D.

Trình duyệt chỉ cho dùng camera (`getUserMedia`) trên HTTPS, nên điện thoại đi qua một proxy nginx có cert mkcert. Proxy giữ mọi thứ cùng origin: trang, `/api` và `/gates` cùng một địa chỉ, không cần CORS, cookie phiên dùng được.

## Thành phần và cổng

| Service | Có sẵn khi `docker compose up` | Cổng trên laptop | Ghi chú |
|---|---|---|---|
| `proxy` (nginx) | Có | `80`, `443`, `8443` (đổi trong `.env`) | Điện thoại chỉ cần các cổng này |
| `backend` | Có | `127.0.0.1:8080` | Vai `core,edge`, nạp dữ liệu mẫu `db/dev`; cần provision khóa ký QR |
| `postgres` | Có | `5432` | Volume `pgdata` |
| `rabbitmq` | Có | `5672`, UI `15672` | |
| `kiosk` | Có | (qua proxy `:8443`) | Kiosk PWA, xem mục [Frontend](#frontend) |
| `web-portal` | Có | (qua proxy `:443`) | Web-portal hiện QR, route `/panel` |
| `turnstile-mock` | Luôn chạy | `127.0.0.1:8081` | Trang cổng 3D `http://localhost:8081/`, panel `?panel=1` (T41) |
| `hr-mock` | Profile `hr` | `127.0.0.1:8082` | Chỉ giữ chỗ, HR export chỉ mô tả trong báo cáo |
| `backend-edge2`, `postgres-edge2` | Profile `edge2` | `127.0.0.1:8090` | Edge thứ hai, nhà máy `LA` |

Đường đi qua proxy (`<IP>` là IP LAN của laptop):

| URL | Tới |
|---|---|
| `https://<IP>/` | web-portal (điện thoại A) |
| `https://<IP>:8443/` | kiosk PWA (điện thoại B) |
| `https://<IP>[:8443]/api/**` | backend |
| `https://<IP>[:8443]/actuator/health` | health của backend |
| `https://<IP>[:8443]/gates/**` | turnstile-mock (kể cả SSE `/gates/stream`) |
| `http://<IP>/rootCA.pem` | root CA của mkcert để điện thoại tải về cài (nếu đã chép vào `certs/`) |
| `http://<IP>/...` khác | chuyển sang `https://<IP>/...` |

Hai frontend dùng hai cổng (hai origin) vì cả hai là SPA/PWA có scope `/`.

## 1. Chuẩn bị (làm một lần)

1. Docker Desktop đang chạy.
2. Laptop và hai điện thoại cùng một mạng **chỉ có máy của nhóm**: hotspot của một điện thoại (khuyên dùng, cả hôm demo trên lớp) hoặc Wi-Fi nhà. **Không dùng Wi-Fi quán cà phê, trường**: phải mở cổng laptop cho cả mạng đó, và các mạng này thường bật "client isolation" nên điện thoại vẫn không vào được laptop. Không cần đổi mạng sang Private; rule firewall ở bước 4 chỉ mở 3 cổng cho máy cùng mạng con.
3. Lấy IP LAN của laptop: `ipconfig`, dòng `IPv4 Address` của card Wi-Fi (ví dụ `192.168.1.23`). Bên dưới gọi là `<IP>`.
4. Cho điện thoại vào được cổng của laptop. Windows thường hỏi khi Docker mở cổng lần đầu; nếu điện thoại không vào được, mở PowerShell **Run as administrator**:

   ```powershell
   New-NetFirewallRule -DisplayName "TMC demo proxy" -Direction Inbound -Protocol TCP -LocalPort 80,443,8443 -RemoteAddress LocalSubnet -Action Allow -Profile Public,Private
   ```

   Demo xong thì xóa: `Remove-NetFirewallRule -DisplayName "TMC demo proxy"`.

## 2. Cert HTTPS (mkcert)

Làm bằng tay trên laptop chạy demo. Cert và khóa nằm trong `code/infra/certs/`, thư mục này đã gitignore, **không commit**.

```powershell
# Cài mkcert (một lần)
winget install FiloSottile.mkcert
# Mở lại terminal để có lệnh mkcert, rồi tạo CA cục bộ và cài vào kho tin cậy của Windows (một lần)
mkcert -install

# Tạo cert cho IP LAN của laptop (đứng trong code/infra). Tên file phải đúng như dưới.
cd code/infra
mkdir certs
mkcert -cert-file certs/tmc.pem -key-file certs/tmc-key.pem <IP> localhost 127.0.0.1

# Chép root CA (public) để điện thoại tải qua http://<IP>/rootCA.pem
Copy-Item "$(mkcert -CAROOT)\rootCA.pem" certs\
```

Chỉ chép `rootCA.pem`. **Không chép `rootCA-key.pem`**: ai có file đó thì giả được mọi trang HTTPS với máy đã tin CA này. Proxy sẽ cảnh báo trong log nếu thấy file khóa trong `certs/`.

IP của laptop đổi (đổi Wi-Fi, DHCP cấp IP khác) thì chạy lại lệnh `mkcert -cert-file ...` với IP mới rồi `docker compose restart proxy`. Root CA không đổi nên không phải cài lại trên điện thoại.

### Cài root CA trên điện thoại

Phải làm trên **cả hai** điện thoại, nếu không trình duyệt báo "kết nối không riêng tư" và không cho dùng camera.

**Android (Chrome):**

1. Mở `http://<IP>/rootCA.pem` bằng Chrome, file tải về tên `tmc-mkcert-rootCA.crt`.
2. Settings → Security & privacy → More security settings → Encryption & credentials → Install a certificate → **CA certificate** → Install anyway → chọn file vừa tải. (Tên mục khác nhau theo hãng; tìm "Install a certificate" hoặc "Cài đặt chứng chỉ" trong Settings.)
3. Dùng Chrome để mở demo. Firefox Android mặc định không tin CA người dùng cài.

**iOS (Safari):**

1. Mở `http://<IP>/rootCA.pem` bằng **Safari** → Allow để tải configuration profile.
2. Settings → General → VPN & Device Management → chọn profile vừa tải → Install.
3. Settings → General → About → Certificate Trust Settings → bật **full trust** cho root CA của mkcert. Thiếu bước này iOS vẫn không tin cert.

Kiểm tra: mở `https://<IP>/actuator/health` trên điện thoại, không có cảnh báo và thấy `{"status":"UP"...}`.

## 3. Chạy

### Provision khóa ký QR (mỗi môi trường một lần)

Backend không chứa private key demo. Từ `code/backend`, tạo cặp Ed25519; script lưu private key vào thư mục đã gitignore và in câu lệnh SQL đăng ký public key:

```powershell
New-Item ..\infra\secrets -ItemType Directory -Force
java .\scripts\generate-qr-signing-key.java 1 ..\infra\secrets\tmc-qr-private-key.pk8
```

Script in ra vài dòng thông tin rồi tới câu `INSERT` (nhiều dòng). Chép riêng câu `INSERT` vào file `..\infra\secrets\register-key.sql` (thư mục đã gitignore) để chạy ở bước sau và dùng lại khi `docker compose down -v`. Dán câu nhiều dòng vào `psql -c "..."` trên PowerShell rất dễ lỗi. Sau khi Flyway tạo schema lần đầu, chạy file này trên PostgreSQL demo. Với `.env.example` mặc định, `key_version` là `1`; nếu đổi phiên bản, cập nhật `TMC_QR_KEY_VERSION` trong `.env` đồng thời dùng cùng phiên bản trong SQL. Không xóa/ghi đè key đã provision bằng cách chạy script lần nữa; đường dẫn output được tạo mới (`CREATE_NEW`) để tránh vô tình thay private key đang hoạt động.

### Khởi động stack

```bash
cd code/infra
cp .env.example .env            # chỉ lần đầu; mật khẩu trong đó là giá trị demo, đổi tùy ý
docker compose up -d --build postgres rabbitmq backend
# Lần đầu: đợi http://localhost:8080/actuator/health trả UP, chạy file SQL rồi restart backend.
docker compose exec -T postgres psql -U tmc -d tmc_attendance < secrets/register-key.sql
#   PowerShell: Get-Content secrets\register-key.sql | docker compose exec -T postgres psql -U tmc -d tmc_attendance
docker compose restart backend
docker compose up -d --build    # thêm proxy, kiosk, web-portal, turnstile-mock
docker compose ps               # backend hiện "running": backend không khai báo healthcheck
curl https://localhost/actuator/health        # {"status":"UP",...}
curl -H "X-Kiosk-Key: dev-kiosk-key-BD-K01" https://localhost/api/kiosk/revocations
```

Chỉ cần provision public key một lần cho mỗi database. Điều chỉnh user/database trong lệnh psql nếu đã đổi trong `.env`. Có khóa hợp lệ, đăng nhập demo bằng tài khoản `E001` với mật khẩu `dev-password`, rồi gọi `GET /api/qr/current` bằng session của người dùng.

Trên Windows, `curl.exe` tin cert mkcert sau `mkcert -install` nhưng báo `CRYPT_E_NO_REVOCATION_CHECK (0x80092012)` vì cert mkcert không có thông tin thu hồi; thêm `--ssl-no-revoke`: `curl.exe --ssl-no-revoke https://localhost/actuator/health`. `docker compose ps` không có cột healthy cho backend, nên kiểm bằng `/actuator/health`. Backend khởi động mất khoảng 20–40 giây; trước đó proxy trả 502/504.

Thiếu cert thì container `proxy` dừng ngay và log (`docker compose logs proxy`) ghi đúng lệnh mkcert cần chạy.

Máy đã dùng cổng 80/443/8443 (IIS, một stack khác...): đổi `PROXY_HTTP_PORT`, `PORTAL_HTTPS_PORT`, `KIOSK_HTTPS_PORT` trong `.env`, rồi dùng `https://<IP>:<cổng>`. Cổng 8080/5432/5672 của backend, PostgreSQL, RabbitMQ thì đổi bằng file `docker-compose.override.yml` (đã gitignore), ví dụ:

```yaml
services:
  backend:
    ports: !override
      - "127.0.0.1:18080:8080"
```

## Frontend

`kiosk` và `web-portal` được build bằng `frontend/Dockerfile` của infra (Node build → nginx phục vụ tĩnh), nên thư mục app không cần thêm Dockerfile. Điều kiện: app có `package-lock.json` và script `npm run build` ra `dist/`.

Hai service chạy cùng `docker compose up -d --build`, không cần `--profile`. Build lại riêng một app sau khi sửa mã: `docker compose up -d --build kiosk` (hoặc `web-portal`).

Kiosk nhúng cấu hình lúc build từ `.env`: `KIOSK_KEY`, `KIOSK_GATE_ID`, `KIOSK_DIRECTION` (mặc định kiosk `BD-K01`, cổng `BD-G01`, chiều `IN`, khớp dữ liệu mẫu). Đây là giá trị demo công khai, nằm trong file JS, không phải secret. Đổi thì build lại: `docker compose up -d --build kiosk`.

Chưa có container frontend, proxy trả 503 kèm dòng hướng dẫn thay vì lỗi khó hiểu.

**Chạy Vite dev trên laptop thay cho container** (sửa code xem ngay trên điện thoại): chạy `npm run dev` của app ở HTTP (không để cert trong `code/kiosk/certs/`), rồi trong `.env` đặt

```
KIOSK_UPSTREAM=host.docker.internal:5174
PORTAL_UPSTREAM=host.docker.internal:5173
```

và `docker compose up -d proxy`. Proxy vẫn lo HTTPS, `/api`, `/gates`. Cách này cần Docker Desktop (Windows/macOS); Linux thì `host.docker.internal` không phân giải qua DNS của Docker.

## Kịch bản demo

1. Laptop: `docker compose up -d --build`, mở trang cổng 3D của turnstile-mock ở `http://localhost:8081`.
2. Điện thoại B: Chrome/Safari mở `https://<IP>:8443`, cho phép camera, "Add to Home screen" để chạy như app.
3. Điện thoại A: mở `https://<IP>`, đăng nhập `E001` / `dev-password`, QR hiện và đổi mỗi 30 giây.
4. Đưa QR của A trước camera của B: kiosk kiểm chữ ký, ghi outbox, mở cổng; trang cổng 3D trên laptop mở cánh.
5. **Mất kết nối:** `docker compose stop backend`. Kiosk vẫn quét và mở cổng (fail-open khi `/api` lỗi 502/504 hoặc timeout 800 ms), sự kiện nằm trong outbox. `docker compose start backend`, kiosk tự đồng bộ, số sự kiện chờ về 0.
6. Edge thứ hai (tùy chọn): `docker compose --profile edge2 up -d`.

## Dữ liệu mẫu

Nạp tự động từ `code/backend/src/main/resources/db/dev/R__dev_seed.sql`. Là dữ liệu demo công khai, không phải secret.

| Loại | Giá trị |
|---|---|
| Nhân viên đăng nhập web-portal | `E001`, `E002`, `E003` (EMPLOYEE), `G001` (GUARD), `A001` (ADMIN) — mật khẩu `dev-password` |
| Nhân viên đã thu hồi | `E900` (id `100900`), xuất hiện trong `GET /api/kiosk/revocations` |
| Kiosk | `BD-K01` / cổng `BD-G01` / key `dev-kiosk-key-BD-K01`; `BD-K02` / `BD-G02` / `dev-kiosk-key-BD-K02` |
| Khóa ký QR | Không có trong seed; mỗi môi trường tự tạo theo mục "Provision khóa ký QR" |

## Dừng và dọn

```bash
docker compose stop                 # dừng, giữ dữ liệu
docker compose down                 # xóa container, giữ volume
docker compose down -v              # xóa cả dữ liệu (cần khi V1__baseline.sql đổi)
```

Không service nào có restart policy: container chỉ chạy khi tự `up`/`start`.

## Sự cố thường gặp

| Hiện tượng | Cách xử lý |
|---|---|
| `proxy` thoát ngay, log "Thiếu cert HTTPS" | Làm mục 2, tên file đúng `certs/tmc.pem`, `certs/tmc-key.pem` |
| Điện thoại báo kết nối không riêng tư | Chưa cài/tin root CA (iOS: bật full trust), hoặc cert tạo cho IP cũ |
| Điện thoại không mở được trang, laptop thì được | Chưa có rule firewall ở mục 1.4, hoặc Wi-Fi có "client isolation" (dùng hotspot điện thoại) |
| Camera không bật | Phải mở bằng `https://`, không dùng `http://` hay IP không có trong cert |
| `bind: address already in use` | Đổi cổng trong `.env` hoặc `docker-compose.override.yml` |
| Flyway báo checksum sai | `V1__baseline.sql` đã đổi: `docker compose down -v` rồi chạy lại |
| `GET /api/qr/current` trả 500, log backend có "Không có public key ACTIVE hợp lệ" | Chưa chạy `INSERT` khóa công khai; `key_version` trong SQL khác `TMC_QR_KEY_VERSION`; khóa đó không còn `ACTIVE` (ví dụ đã chuyển `RETIRED` khi xoay khóa mà chưa đổi `TMC_QR_KEY_VERSION`) hoặc ngoài `not_before`/`not_after`. Sau `down -v` phải chạy lại `INSERT` |
| `GET /api/qr/current` trả 500, log backend có `AccessDeniedException` (Linux) | Script đặt file khóa quyền `0600` cho user của máy, container chạy bằng user `tmc` (uid 999) nên không đọc được. Máy demo: `chmod 644 secrets/tmc-qr-private-key.pk8` (chỉ cho khóa demo). Windows không gặp; macOS chưa thử |
