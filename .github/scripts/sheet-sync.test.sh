#!/usr/bin/env bash
# Kiểm thử sheet-sync.sh với sự kiện mẫu (DRY_RUN, không gửi sang sheet).
# Chạy trong CI; cần jq, gh (GH_TOKEN đọc issue) và issue #39 = "T37 ...".
set -uo pipefail
cd "$(dirname "$0")"
export DRY_RUN=1 SHEET_SYNC_URL="" GITHUB_REPOSITORY="${GITHUB_REPOSITORY:-ThanhNguyenNCT/Software_Architecture}"
tmp=$(mktemp -d); fail=0

check() { # check <tên> <event_name> <json sự kiện> <updates mong đợi (JSON)>
  printf '%s' "$3" > "$tmp/ev.json"
  got=$(GITHUB_EVENT_NAME="$2" GITHUB_EVENT_PATH="$tmp/ev.json" bash ./sheet-sync.sh | sed -n 's/^UPDATES_JSON=//p')
  if [ "$(jq -cS . <<<"$got")" = "$(jq -cS . <<<"$4")" ]; then echo "PASS $1"
  else echo "FAIL $1"; echo "  mong đợi: $4"; echo "  thực tế:  $got"; fail=1; fi
}

check "đóng issue → Xong" issues \
  '{"action":"closed","issue":{"number":44,"title":"T42 Backend qr","state_reason":"completed","labels":[{"name":"gd6-code"}]}}' \
  '[{"id":"T42","status":"Xong","note":"#44 đã đóng"}]'
check "đóng issue not planned → bỏ qua" issues \
  '{"action":"closed","issue":{"number":44,"title":"T42 Backend qr","state_reason":"not_planned","labels":[{"name":"gd6-code"}]}}' '[]'
check "gắn label tv3 → người làm" issues \
  '{"action":"labeled","issue":{"number":44,"title":"T42 Backend qr","labels":[{"name":"gd6-code"},{"name":"tv3"}]}}' \
  '[{"id":"T42","owner":"TV3"}]'
check "2 label tv → người đầu ở Người làm, người còn lại ở Ghi chú" issues \
  '{"action":"labeled","issue":{"number":43,"title":"T41 Khởi tạo kiosk","labels":[{"name":"gd6-code"},{"name":"tv6"},{"name":"tv4"}]}}' \
  '[{"id":"T41","owner":"TV4","note":"Cùng TV6"}]'
check "assign → Đang làm nếu chưa bắt đầu" issues \
  '{"action":"assigned","issue":{"number":44,"title":"T42 Backend qr","labels":[{"name":"gd6-code"}]}}' \
  '[{"id":"T42","status":"Đang làm","onlyIfStatus":"Chưa bắt đầu"}]'
check "issue Txx thiếu label gd → bỏ qua" issues \
  '{"action":"closed","issue":{"number":99,"title":"T42 giả mạo","state_reason":"completed","labels":[]}}' '[]'
check "PR ghi T99 không có issue → bỏ qua" pull_request \
  '{"action":"opened","pull_request":{"number":92,"draft":false,"merged":false,"title":"feat: T99 lạ","body":""}}' '[]'
check "issue không phải task → bỏ qua" issues \
  '{"action":"closed","issue":{"number":5,"title":"Lỗi build","state_reason":"completed","labels":[{"name":"gd6-code"}]}}' '[]'
check "mở PR có Closes #39 → Chờ review" pull_request \
  '{"action":"opened","pull_request":{"number":37,"draft":false,"merged":false,"title":"docs: đưa đề M2","body":"Closes #39"}}' \
  '[{"id":"T37","status":"Chờ review","note":"PR #37"}]'
check "PR draft, mã task trong tiêu đề → Đang làm" pull_request \
  '{"action":"opened","pull_request":{"number":90,"draft":true,"merged":false,"title":"feat(backend): T42 ký QR","body":""}}' \
  '[{"id":"T42","status":"Đang làm","note":"PR #90"}]'
check "merge PR → Xong" pull_request \
  '{"action":"closed","pull_request":{"number":90,"draft":false,"merged":true,"title":"feat(backend): T42 ký QR","body":"fixes #39"}}' \
  '[{"id":"T37","status":"Xong","note":"PR #90 đã merge"},{"id":"T42","status":"Đang làm","note":"PR #90 đã merge, task còn mở","onlyIfStatus":"Chờ review"}]'
check "merge PR làm một phần (Refs, Txx trong câu) → không Xong" pull_request \
  '{"action":"closed","pull_request":{"number":98,"draft":false,"merged":true,"title":"test: T37 bảo mật (phần không phụ thuộc T42)","body":"Refs #39"}}' \
  '[{"id":"T37","status":"Đang làm","note":"PR #98 đã merge, task còn mở","onlyIfStatus":"Chờ review"},{"id":"T42","status":"Đang làm","note":"PR #98 đã merge, task còn mở","onlyIfStatus":"Chờ review"}]'
check "PR không gắn task → bỏ qua" pull_request \
  '{"action":"closed","pull_request":{"number":91,"draft":false,"merged":true,"title":"chore: dọn","body":"không có"}}' '[]'

printf '{}' > "$tmp/ev.json"
all=$(GITHUB_EVENT_NAME=workflow_dispatch GITHUB_EVENT_PATH="$tmp/ev.json" bash ./sheet-sync.sh | sed -n 's/^UPDATES_JSON=//p')
cnt=$(jq '[.[] | select(.id|test("^T(3[6-9]|[4-6][0-9])$"))] | length' <<<"$all")
if [ "$cnt" -ge 34 ]; then echo "PASS đồng bộ toàn bộ ($cnt task)"; else echo "FAIL đồng bộ toàn bộ: $cnt task"; fail=1; fi
# Issue còn mở thì chỉ hạ Xong → Đang làm, không đụng trạng thái khác
bad=$(jq '[.[] | select(.status == "Đang làm" and .onlyIfStatus != "Xong")] | length' <<<"$all")
if [ "$bad" -eq 0 ]; then echo "PASS issue mở chỉ hạ Xong → Đang làm"; else echo "FAIL $bad task mở bị đặt Đang làm vô điều kiện"; fail=1; fi

exit $fail
