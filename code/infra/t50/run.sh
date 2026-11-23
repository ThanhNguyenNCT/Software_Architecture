#!/usr/bin/env bash
# T50 (issue #52): chạy đo tải. Mọi lệnh docker compose ở đây luôn nhắm project riêng tmc-t50, không bao giờ đụng
# stack demo (tmc-attendance): seed-loadtest.sql nạp khóa ký TEST ONLY, nạp nhầm vào demo là ai cũng giả được mã QR.
#
#   ./run.sh up                  dựng stack đo tải: postgres, rabbitmq, backend (core + edge BD), edge LA + DB riêng
#   ./run.sh seed                nạp seed-loadtest.sql (khóa test + kiosk giả), chờ ≤ 60 s để xuống hai edge
#   ./run.sh selftest            kiểm bộ mã hóa QR của k6 bằng test vector (không cần stack)
#   ./run.sh S0 … S4             chạy một kịch bản; tóm tắt k6 ghi ra docs/testing/t50/<S>-summary.json
#   ./run.sh count bd|la LO HI   đối chiếu DB theo dải employeeId (count.sql)
#   ./run.sh down                xóa stack đo tải cùng volume của nó
#
# Biến môi trường: K6_IMAGE (mặc định grafana/k6:2.4.0, bản đầu tiên ký được Ed25519).
# Hướng dẫn đầy đủ: docs/testing/t50-do-tai.md.
set -euo pipefail

readonly PROJECT=tmc-t50
readonly K6_IMAGE="${K6_IMAGE:-grafana/k6:2.4.0}"
here="$(cd "$(dirname "$0")" && pwd)"
infra="$(cd "$here/.." && pwd)"
repo="$(cd "$here/../../.." && (pwd -W 2>/dev/null || pwd))" # pwd -W: đường dẫn Windows khi chạy trong Git Bash
export MSYS_NO_PATHCONV=1                                     # Git Bash: giữ nguyên /repo, không đổi thành C:/...

compose() {
  (cd "$infra" && docker compose -p "$PROJECT" --profile edge2 "$@")
}

psql_in() { # psql_in <service>: psql trong container, user/db lấy từ biến môi trường của image postgres
  compose exec -T "$1" sh -c 'psql -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"' psql "${@:2}"
}

k6() {
  docker run --rm --network "${PROJECT}_default" -v "$repo:/repo" -w /repo/code/infra/t50 "$K6_IMAGE" "$@"
}

case "${1:-}" in
  up)
    [ -f "$infra/.env" ] || cp "$infra/.env.example" "$infra/.env"
    compose up -d --build postgres rabbitmq backend postgres-edge2 backend-edge2
    ;;
  seed)
    psql_in postgres < "$here/seed-loadtest.sql"
    echo "Đã nạp seed. Ảnh chụp cấu hình xuống hai edge trong ≤ 60 s; chạy S0 sau đó."
    ;;
  selftest)
    k6 run --quiet qr-selftest.js
    ;;
  S0 | S1 | S2 | S3 | S4)
    mkdir -p "$here/../../../docs/testing/t50"
    k6 run -e SCENARIO="$1" --summary-export "/repo/docs/testing/t50/$1-summary.json" load.js
    ;;
  count)
    case "${2:-}" in bd) db=postgres ;; la) db=postgres-edge2 ;; *) echo "count cần bd hoặc la" >&2; exit 2 ;; esac
    psql_in "$db" -v lo="${3:?thiếu LO}" -v hi="${4:?thiếu HI}" < "$here/count.sql"
    ;;
  down)
    compose down -v
    ;;
  *)
    echo "Cách dùng: $0 up | seed | selftest | S0 … S4 | count bd|la LO HI | down" >&2
    exit 2
    ;;
esac
