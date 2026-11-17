#!/bin/sh
# Chạy trước nginx: thiếu cert thì dừng với hướng dẫn rõ ràng thay vì lỗi "cannot load certificate".
# Compose gọi bằng "sh /tmc/check-certs.sh ..." nên file không cần quyền thực thi (clone trên Windows).
set -e
CERT_DIR=/etc/nginx/certs
if [ ! -s "$CERT_DIR/tmc.pem" ] || [ ! -s "$CERT_DIR/tmc-key.pem" ]; then
  echo "[tmc-proxy] Thiếu cert HTTPS: cần code/infra/certs/tmc.pem và code/infra/certs/tmc-key.pem." >&2
  echo "[tmc-proxy] Tạo bằng mkcert (đứng trong code/infra):" >&2
  echo "[tmc-proxy]   mkcert -cert-file certs/tmc.pem -key-file certs/tmc-key.pem <IP-LAN> localhost 127.0.0.1" >&2
  echo "[tmc-proxy] Chi tiết: code/infra/README.md, mục \"Cert HTTPS (mkcert)\"." >&2
  exit 1
fi
if [ -e "$CERT_DIR/rootCA-key.pem" ]; then
  echo "[tmc-proxy] CẢNH BÁO: certs/rootCA-key.pem là khóa riêng của CA mkcert. Xóa nó khỏi code/infra/certs/," >&2
  echo "[tmc-proxy] chỉ để rootCA.pem (public). Proxy không phục vụ file khóa này." >&2
fi
exec /docker-entrypoint.sh "$@"
