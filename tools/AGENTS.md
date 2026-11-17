# tools/ — Team tooling

## `sheet-sync/` — GitHub issues → Google Sheet

Keeps the sheet tab `M2 Tasks` in sync with issues T36–T69 (#38–#71). Daily work happens on GitHub; the sheet is the overview and is not edited by hand for these fields.

| Piece | Where |
|---|---|
| Apps Script web app (receives updates, writes columns E Người làm, K Trạng thái, M Ghi chú) | `tools/sheet-sync/Code.gs` |
| Workflow (issue/PR events, nightly 00:00 VN, manual dispatch) | `.github/workflows/sync-sheet.yml` |
| Sync script and its tests | `.github/scripts/sheet-sync.sh`, `.github/scripts/sheet-sync.test.sh` |
| Setup and mapping (Vietnamese) | `tools/sheet-sync/README.md` |

What drives the sheet: `tv1`…`tv6` labels set the owner; assigning moves to "Đang làm"; a PR with `Closes #<issue>` (or task id in the title) moves to "Đang làm"/"Chờ review"; merging a PR that has `Closes #<issue>`, or closing the issue as completed, sets "Xong". A merged PR that only names the task in its title moves "Chờ review" back to "Đang làm"; the full sync (manual or nightly) moves rows of still-open issues from "Xong" to "Đang làm". Only issues with a `gd5-`…`gd8-` phase label count.

### Run / test

```bash
# dry run: prints the updates, sends nothing (needs gh + jq, GH_TOKEN)
GITHUB_EVENT_NAME=workflow_dispatch GITHUB_EVENT_PATH=/dev/null \
GITHUB_REPOSITORY=ThanhNguyenNCT/Software_Architecture DRY_RUN=1 \
bash .github/scripts/sheet-sync.sh

bash .github/scripts/sheet-sync.test.sh   # CI runs it when a PR touches the sync files
```

### Rules

- Never print, commit or paste `SHEET_SYNC_URL` / `SHEET_SYNC_TOKEN` (GitHub secrets) or the Apps Script `SYNC_TOKEN`.
- The script only writes columns E, K, M and only appends to M; M1 tabs are never touched. Keep it that way.
- After editing `Code.gs`, it must be redeployed by hand (Deploy → Manage deployments → New version); a merge alone changes nothing.
- The workflow deliberately has no `concurrency` block (it would cancel queued runs and drop events).

## Other CI (`.github/workflows/`)

`backend-ci.yml`: `./mvnw -B verify` on JDK 21 (Temurin) for changes under `code/backend/**`. No CI for frontend, API lint or the report yet.
