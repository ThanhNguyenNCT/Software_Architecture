#!/usr/bin/env bash
# T50 (issue #52): chạy k6 trong Docker, không cần cài k6 lên máy.
#   ./run.sh selftest        kiểm bộ mã hóa QR bằng test vector (không cần stack)
#   ./run.sh S0 … S4         chạy một kịch bản trên stack đo tải (docker compose -p tmc-t50 --profile edge2)
#                            tóm tắt k6 ghi ra docs/testing/t50/<S>-summary.json
# Biến môi trường: K6_IMAGE (mặc định grafana/k6:2.4.0, bản đầu tiên ký được Ed25519),
#                  K6_NETWORK (mặc định tmc-t50_default, network của project compose tmc-t50).
# Hướng dẫn đầy đủ: docs/testing/t50-do-tai.md.
set -euo pipefail

K6_IMAGE="${K6_IMAGE:-grafana/k6:2.4.0}"
K6_NETWORK="${K6_NETWORK:-tmc-t50_default}"
here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/../../.." && (pwd -W 2>/dev/null || pwd))" # pwd -W: đường dẫn Windows khi chạy trong Git Bash
export MSYS_NO_PATHCONV=1                                     # Git Bash: giữ nguyên /repo, không đổi thành C:/...

case "${1:-}" in
  selftest)
    exec docker run --rm -v "$repo:/repo" -w /repo/code/infra/t50 "$K6_IMAGE" run --quiet qr-selftest.js
    ;;
  S0 | S1 | S2 | S3 | S4)
    mkdir -p "$here/../../../docs/testing/t50"
    exec docker run --rm --network "$K6_NETWORK" -v "$repo:/repo" -w /repo/code/infra/t50 \
      -e SCENARIO="$1" "$K6_IMAGE" run --summary-export "/repo/docs/testing/t50/$1-summary.json" load.js
    ;;
  *)
    echo "Cách dùng: $0 selftest | S0 | S1 | S2 | S3 | S4" >&2
    exit 2
    ;;
esac
