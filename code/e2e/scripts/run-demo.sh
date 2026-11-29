#!/usr/bin/env bash
# Chạy toàn bộ kịch bản demo M2 bằng Playwright trên stack docker compose dựng mới.
#
#   cd code/e2e && npm ci && npx playwright install chromium   # lần đầu
#   bash scripts/run-demo.sh                                   # hoặc: npm run demo
#   bash scripts/run-demo.sh tests/03-scan.spec.ts             # chỉ chạy một file (tham số chuyển cho playwright)
#
# Cần sẵn (không commit): code/infra/.env, code/infra/certs/{tmc.pem,tmc-key.pem,rootCA.pem},
# code/infra/secrets/tmc-qr-private-key.pk8 và secrets/register-key.sql (code/infra/README.md mục 3).
#
# Mỗi lần chạy XÓA dữ liệu demo (docker compose down -v) rồi dựng lại, vì ca cuối thu hồi kiosk BD-K01.
# Kết quả: artifacts/<thời điểm>/ gồm screenshots/, videos/, report/ (HTML), results.json, qa01-latency.{json,md}.
# Stack để chạy sau khi xong; tắt bằng: docker compose -f ../infra/docker-compose.yml -f compose.e2e.yml down
set -euo pipefail

E2E_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
INFRA_DIR="$(cd "$E2E_DIR/../infra" && pwd)"
COMPOSE=(docker compose -f "$INFRA_DIR/docker-compose.yml" -f "$E2E_DIR/compose.e2e.yml")

for f in "$INFRA_DIR/.env" "$INFRA_DIR/certs/tmc.pem" "$INFRA_DIR/certs/tmc-key.pem" "$INFRA_DIR/certs/rootCA.pem" \
         "$INFRA_DIR/secrets/tmc-qr-private-key.pk8" "$INFRA_DIR/secrets/register-key.sql"; do
  [[ -f "$f" ]] || { echo "Thiếu $f (xem code/infra/README.md)" >&2; exit 1; }
done

set -a; source "$INFRA_DIR/.env"; set +a
PSQL=("${COMPOSE[@]}" exec -T postgres psql -U "${POSTGRES_USER:-tmc}" -d "${POSTGRES_DB:-tmc_attendance}" -v ON_ERROR_STOP=1 -At)

STAMP="$(date +%Y%m%d-%H%M%S)"
export E2E_ARTIFACTS="$E2E_DIR/artifacts/$STAMP"
mkdir -p "$E2E_ARTIFACTS"
LOG="$E2E_ARTIFACTS/run-demo.log"
exec > >(tee -a "$LOG") 2>&1

log() { printf '\n[%s] %s\n' "$(date +%H:%M:%S)" "$*"; }

health_up() { curl -fsS --cacert "$INFRA_DIR/certs/rootCA.pem" "https://localhost:${PORTAL_HTTPS_PORT:-443}/actuator/health" 2>/dev/null | grep -q '"UP"'; }

wait_backend() {
  local i
  for i in $(seq 1 90); do
    health_up && return 0
    sleep 2
  done
  echo "backend không lên sau 180 s" >&2
  "${COMPOSE[@]}" logs --tail 80 backend >&2 || true
  return 1
}

log "Xóa stack cũ và dữ liệu demo (down -v)"
"${COMPOSE[@]}" down -v --remove-orphans

log "Dựng stack (build nếu image cũ)"
"${COMPOSE[@]}" up -d --build

log "Đợi backend UP qua proxy"
wait_backend

log "Đăng ký public key ký QR (idempotent: ON CONFLICT DO NOTHING)"
"${PSQL[@]}" < "$INFRA_DIR/secrets/register-key.sql"
"${PSQL[@]}" -c "SELECT key_version, status FROM core.signing_key ORDER BY key_version"

# Core đọc khóa và gửi ảnh chụp cấu hình lúc khởi động: restart để edge và kiosk nhận public key ngay.
log "Khởi động lại backend để nạp khóa"
"${COMPOSE[@]}" restart backend
wait_backend

log "Kiểm tra nhanh: kiosk đọc được cấu hình, cổng mô phỏng chạy"
curl -fsS --cacert "$INFRA_DIR/certs/rootCA.pem" -H "X-Kiosk-Key: ${KIOSK_KEY:-dev-kiosk-key-BD-K01}" \
  "https://localhost:${PORTAL_HTTPS_PORT:-443}/api/kiosk/keys" > /dev/null
curl -fsS "http://localhost:8081/gates/${KIOSK_GATE_ID:-BD-G01}/status" > /dev/null
"${COMPOSE[@]}" ps

log "Chạy Playwright"
cd "$E2E_DIR"
set +e
npx playwright test "$@"
RC=$?
set -e

log "Lưu log container"
"${COMPOSE[@]}" logs --no-color > "$E2E_ARTIFACTS/compose.log" 2>&1 || true

log "Xong (mã thoát Playwright: $RC). Kết quả: $E2E_ARTIFACTS"
echo "  Báo cáo HTML: npx playwright show-report $E2E_ARTIFACTS/report"
echo "  Ảnh chụp:     $E2E_ARTIFACTS/screenshots/"
echo "  QA-01:        $E2E_ARTIFACTS/qa01-latency.md"
exit $RC
