#!/usr/bin/env bash
# Đồng bộ trạng thái task (issue "Txx ...") sang tab "M2 Tasks" của Google Sheet.
# Gọi Apps Script web app trong tools/sheet-sync/Code.gs.
#
# Biến môi trường:
#   GITHUB_EVENT_NAME, GITHUB_EVENT_PATH, GITHUB_REPOSITORY  (Actions tự đặt)
#   GH_TOKEN            token đọc issue (Actions: github.token)
#   SHEET_SYNC_URL      URL web app Apps Script (secret)
#   SHEET_SYNC_TOKEN    token chia sẻ với Apps Script (secret)
#   DRY_RUN=1           chỉ in payload, không gửi
set -euo pipefail

event="$GITHUB_EVENT_NAME"
ev="$GITHUB_EVENT_PATH"
updates='[]'

add() { # add <taskId> <status|""> <owner|""> <note|""> [onlyIfStatus]
  updates=$(jq -c --arg id "$1" --arg st "$2" --arg ow "$3" --arg no "$4" --arg only "${5:-}" \
    '. + [{id:$id} + (if $st!="" then {status:$st} else {} end)
                   + (if $ow!="" then {owner:$ow} else {} end)
                   + (if $no!="" then {note:$no} else {} end)
                   + (if $only!="" then {onlyIfStatus:$only} else {} end)]' <<<"$updates")
}
task_id() { grep -oE '^T[0-9]{2,3}\b' <<<"$1" || true; }
# Chỉ tin issue task có label giai đoạn gd5–gd8 (chỉ người có quyền ghi repo gắn được label).
is_plan_issue() { jq -e '[.[].name] | map(test("^gd[5-8]-")) | any' <<<"$1" >/dev/null; }
owner_from_labels() { # in: JSON mảng label → TVx | Cả nhóm | Chờ chốt | ""
  jq -r '[.[].name] as $n
    | if   ($n|map(test("^tv[1-6]$"))|any) then ($n|map(select(test("^tv[1-6]$")))|sort|first|ascii_upcase)
      elif ($n|index("ca-nhom")) then "Cả nhóm"
      elif ($n|index("cho-chot")) then "Chờ chốt" else "" end' <<<"$1"
}
# Cột Người làm chỉ nhận 1 người (TVx nhỏ nhất); người làm cùng ghi vào Ghi chú: "Cùng TV6".
co_owner_note() { # in: JSON mảng label → "Cùng TVx, TVy" | ""
  jq -r '[.[].name | select(test("^tv[1-6]$")) | ascii_upcase] | sort | .[1:]
    | if length > 0 then "Cùng " + join(", ") else "" end' <<<"$1"
}

case "$event" in
  issues)
    action=$(jq -r .action "$ev")
    tid=$(task_id "$(jq -r .issue.title "$ev")")
    [ -z "$tid" ] && { echo "Issue không bắt đầu bằng Txx, bỏ qua"; echo "UPDATES_JSON=[]"; exit 0; }
    is_plan_issue "$(jq -c .issue.labels "$ev")" || { echo "Issue thiếu label gd5–gd8, bỏ qua"; echo "UPDATES_JSON=[]"; exit 0; }
    num=$(jq -r .issue.number "$ev")
    case "$action" in
      closed)
        reason=$(jq -r '.issue.state_reason // "completed"' "$ev")
        [ "$reason" = "completed" ] && add "$tid" "Xong" "" "#$num đã đóng" ;;
      reopened)  add "$tid" "Đang làm" "" "" ;;
      assigned)  add "$tid" "Đang làm" "" "" "Chưa bắt đầu" ;;
      labeled|unlabeled|opened|edited)
        labels=$(jq -c .issue.labels "$ev")
        ow=$(owner_from_labels "$labels")
        [ -n "$ow" ] && add "$tid" "" "$ow" "$(co_owner_note "$labels")" ;;
    esac ;;

  pull_request)
    action=$(jq -r .action "$ev")
    pr=$(jq -r .pull_request.number "$ev")
    draft=$(jq -r .pull_request.draft "$ev")
    merged=$(jq -r .pull_request.merged "$ev")
    text="$(jq -r '.pull_request.title + "\n" + (.pull_request.body // "")' "$ev")"
    # Issue được PR đóng: Closes/Fixes/Resolves #n
    nums=$(grep -oiE '\b(close[sd]?|fix(e[sd])?|resolve[sd]?)[[:space:]]+#[0-9]+' <<<"$text" | grep -oE '[0-9]+' | sort -u || true)
    # Chỉ lấy issue task hợp lệ (có label gd5–gd8); mã Txx trong tiêu đề PR phải khớp một issue như vậy.
    plan=$(gh issue list -R "$GITHUB_REPOSITORY" --state all --limit 500 --json number,title,labels \
             | jq -c '[.[] | select([.labels[].name] | map(test("^gd[5-8]-")) | any)]')
    tids=$(for n in $nums; do jq -r --argjson n "$n" '.[] | select(.number==$n) | .title' <<<"$plan"; done | grep -oE '^T[0-9]{2,3}' || true)
    # Task mà PR đóng bằng Closes/Fixes/Resolves; mã chỉ có trong tiêu đề thì PR chỉ liên quan, không làm task Xong
    closing=$(grep -E '^T' <<<"$tids" | sort -u || true)
    known=$(jq -r '.[].title' <<<"$plan" | grep -oE '^T[0-9]{2,3}' || true)
    for t in $(grep -oE '\bT[0-9]{2,3}\b' <<<"$(jq -r .pull_request.title "$ev")" || true); do
      grep -qx "$t" <<<"$known" && tids=$(printf '%s\n%s' "$tids" "$t")
    done
    tids=$(grep -E '^T' <<<"$tids" | sort -u || true)
    [ -z "$tids" ] && { echo "PR không gắn task nào, bỏ qua"; echo "UPDATES_JSON=[]"; exit 0; }
    for tid in $tids; do
      case "$action" in
        opened|reopened|ready_for_review)
          if [ "$draft" = "true" ]; then add "$tid" "Đang làm" "" "PR #$pr"; else add "$tid" "Chờ review" "" "PR #$pr"; fi ;;
        converted_to_draft) add "$tid" "Đang làm" "" "PR #$pr" ;;
        closed)
          if [ "$merged" != "true" ]; then add "$tid" "Đang làm" "" ""
          elif grep -qx "$tid" <<<"$closing"; then add "$tid" "Xong" "" "PR #$pr đã merge"
          # PR làm một phần (Refs, hoặc mã Txx nằm trong câu như "phần không phụ thuộc T42"): task còn mở.
          # Chỉ hạ "Chờ review" do chính PR này đặt; task đã Xong (issue đã đóng) thì giữ.
          else add "$tid" "Đang làm" "" "PR #$pr đã merge, task còn mở" "Chờ review"; fi ;;
      esac
    done ;;

  workflow_dispatch|schedule)
    # Đồng bộ lại toàn bộ: issue đã đóng → Xong; issue còn mở mà sheet ghi Xong → Đang làm; label → người làm.
    while IFS= read -r row; do
      tid=$(task_id "$(jq -r .title <<<"$row")"); [ -z "$tid" ] && continue
      is_plan_issue "$(jq -c .labels <<<"$row")" || continue
      labels=$(jq -c .labels <<<"$row")
      ow=$(owner_from_labels "$labels")
      co=$(co_owner_note "$labels")
      if [ "$(jq -r .state <<<"$row")" = "CLOSED" ] && [ "$(jq -r .stateReason <<<"$row")" = "COMPLETED" ]; then
        add "$tid" "Xong" "$ow" "$co"
      elif [ "$(jq -r .state <<<"$row")" = "OPEN" ]; then
        # Issue là nguồn: còn mở thì không thể Xong (sửa các dòng bị PR làm một phần đánh Xong nhầm)
        add "$tid" "Đang làm" "$ow" "$co" "Xong"
      else
        add "$tid" "" "$ow" "$co"
      fi
    done < <(gh issue list -R "$GITHUB_REPOSITORY" --state all --limit 500 \
               --json number,title,state,stateReason,labels | jq -c '.[]')
    ;;
  *) echo "Sự kiện $event không xử lý"; exit 0 ;;
esac

n=$(jq length <<<"$updates")
echo "UPDATES_JSON=$(jq -c . <<<"$updates")"
[ "$n" -eq 0 ] && { echo "Không có gì cần cập nhật"; exit 0; }
echo "Cập nhật $n task:"; jq . <<<"$updates"

if [ "${DRY_RUN:-}" = "1" ] || [ -z "${SHEET_SYNC_URL:-}" ]; then
  echo "DRY_RUN hoặc chưa có secret SHEET_SYNC_URL — không gửi."; exit 0
fi

payload=$(jq -cn --arg t "$SHEET_SYNC_TOKEN" --argjson u "$updates" '{token:$t, updates:$u}')
# Apps Script xử lý xong rồi trả 302 tới trang kết quả; -L để đọc kết quả.
resp=$(curl -sS -L --max-time 60 -H 'Content-Type: application/json' -d "$payload" "$SHEET_SYNC_URL")
echo "Kết quả: $resp"
jq -e '.ok == true' <<<"$resp" >/dev/null || { echo "::error::Cập nhật sheet thất bại"; exit 1; }
