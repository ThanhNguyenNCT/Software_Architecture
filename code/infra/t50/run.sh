#!/usr/bin/env bash
# T50 (issue #52): chạy đo tải. Mọi lệnh docker compose ở đây luôn nhắm project riêng tmc-t50, không bao giờ đụng
# stack demo (tmc-attendance): seed-loadtest.sql nạp khóa ký TEST ONLY, nạp nhầm vào demo là ai cũng giả được mã QR.
# compose.t50.yml bỏ mọi port ra host và đặt tag image riêng, nên hai stack chạy cùng lúc được.
#
#   ./run.sh up                  dựng stack đo tải: postgres, rabbitmq, backend (core + edge BD), edge LA + DB riêng
#   ./run.sh seed                chờ backend tạo xong bảng, nạp seed-loadtest.sql (khóa test + kiosk giả);
#                                sau đó chờ ≤ 60 s để ảnh chụp cấu hình xuống hai edge
#   ./run.sh selftest            kiểm bộ mã hóa QR của k6 bằng test vector (không cần stack)
#   ./run.sh S0 … S4             chạy một kịch bản; tóm tắt k6 ghi ra results/<S>-summary.json (gitignored)
#   ./run.sh count bd|la LO HI   đối chiếu DB theo dải employeeId (count.sql)
#   ./run.sh down                xóa stack đo tải cùng volume của nó
#
# Bằng chứng đã commit nằm ở docs/testing/t50/. Chạy lại không ghi đè chúng; muốn cập nhật thì chép tay từ results/.
# Biến môi trường: K6_IMAGE (mặc định grafana/k6:2.4.0, bản đầu tiên ký được Ed25519).
# Hướng dẫn đầy đủ: docs/testing/t50-do-tai.md.
set -euo pipefail

readonly PROJECT=tmc-t50
readonly K6_IMAGE="${K6_IMAGE:-grafana/k6:2.4.0}"
here="$(cd "$(dirname "$0")" && pwd)"
infra="$(cd "$here/.." && pwd)"
repo="$(cd "$here/../../.." && (pwd -W 2>/dev/null || pwd))" # pwd -W: đường dẫn Windows khi chạy trong Git Bash
export MSYS_NO_PATHCONV=1                                     # Git Bash: giữ nguyên /repo, không đổi thành C:/...

# Image k6 chạy bằng uid 12345. Trên Linux thư mục repo mount vào giữ quyền của chủ máy, nên k6 không ghi được tóm tắt.
# Chạy k6 bằng uid của người gọi. Docker Desktop (Windows, macOS) không áp quyền kiểu này, không cần.
k6_user=()
if [ "$(uname -s)" = Linux ]; then
  k6_user=(--user "$(id -u):$(id -g)")
fi

compose() {
  (cd "$infra" && docker compose -p "$PROJECT" -f docker-compose.yml -f t50/compose.t50.yml --profile edge2 "$@")
}

psql_in() { # psql_in <service>: psql trong container, user/db lấy từ biến môi trường của image postgres
  compose exec -T "$1" sh -c 'psql -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"' psql "${@:2}"
}

k6() { # k6 <network> <đối số của k6…>; network "none" khi không cần stack
  docker run --rm --network "$1" ${k6_user[@]+"${k6_user[@]}"} -v "$repo:/repo" -w /repo/code/infra/t50 \
    "$K6_IMAGE" "${@:2}"
}

case "${1:-}" in
  up)
    [ -f "$infra/.env" ] || cp "$infra/.env.example" "$infra/.env"
    compose up -d --build postgres rabbitmq backend postgres-edge2 backend-edge2
    ;;
  seed)
    # Bảng core.* do Flyway tạo lúc backend khởi động, xong sau khi `up -d` đã trả về. Chờ tối đa 3 phút;
    # quá hạn thì vẫn chạy seed để psql báo lỗi rõ ràng.
    for _ in $(seq 1 90); do
      ready="$(psql_in postgres -tAc "select to_regclass('core.signing_key') is not null" 2>/dev/null || true)"
      [ "$ready" = t ] && break
      sleep 2
    done
    psql_in postgres < "$here/seed-loadtest.sql"
    echo "Đã nạp seed. Ảnh chụp cấu hình xuống hai edge trong ≤ 60 s; chạy S0 sau đó."
    ;;
  selftest)
    k6 none run --quiet qr-selftest.js
    ;;
  S0 | S1 | S2 | S3 | S4)
    # k6 vẫn thoát 0 khi không ghi được tóm tắt, nên xóa bản cũ trước và kiểm file sau khi chạy.
    summary="results/$1-summary.json"
    mkdir -p "$here/results"
    rm -f "$here/$summary"
    k6 "${PROJECT}_default" run -e SCENARIO="$1" --summary-export "$summary" load.js
    [ -s "$here/$summary" ] || { echo "k6 không ghi được $summary" >&2; exit 1; }
    echo "Tóm tắt: code/infra/t50/$summary"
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
