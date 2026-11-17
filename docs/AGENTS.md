# docs/ — Requirements, contract, design

Documentation that code and report both depend on. Written in Vietnamese for the team.

## Layout

| Path | What | Authority |
|---|---|---|
| `requirements/SA_CC_hk261_Assignment_M1.pdf`, `..._M2.pdf` | Original assignment text | The grading baseline. Read-only |
| `api/` | OpenAPI contracts, QR v1 format, test vectors (T39) | Authoritative for every API and the QR byte format. See [`api/AGENTS.md`](api/AGENTS.md) |
| `design/` | Tech-stack decisions, UI tokens, mockups, gate page | Authoritative for stack and UI. See [`design/AGENTS.md`](design/AGENTS.md) |
| `testing/` | Test-case tables and results used as report evidence (e.g. `t49-bao-mat-qr.md`, QR security, T49) | Records what tests ran and their outcome; the tests themselves live in `code/` |
| `tv1-final-review.md` | TV1's review record for the M1 submission | Historical; do not update |

## Rules

- Do not edit `requirements/`. If a requirement seems to conflict with a decision, flag it; CONTEXT.md and the sheet tab "M2 Đối chiếu đề" map M2 requirements to report sections and tasks.
- Changes here go through a PR like code (branch `docs/<tvX>-<topic>`). A contract change in `api/` must land before the code that uses it.
- Settled assumptions live in `CONTEXT.md`, not here; `design/tech-stack.md` records why options were rejected.
- No build step for this folder except API lint (see `api/AGENTS.md`).
