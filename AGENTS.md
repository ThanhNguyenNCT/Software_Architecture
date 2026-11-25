# AGENTS.md

Orientation for coding agents. Read this, then [`CONTEXT.md`](CONTEXT.md) (Vietnamese, the team's working state), then the `AGENTS.md` of the folder you are working in.

## Project in 5 lines

- University group project (6 members, TV1–TV6): Software Architecture course HK261, HCMUT.
- Subject: QR-based attendance and access control for TMC (two factories, ~800 and ~600 employees).
- M1 (report only: requirements and architecture) was submitted 24/10/2026. M2 (refined design, at least one implemented module, tests) is due 01/12/2026; the team submits before 22:00 on 30/11.
- The implemented module is attendance event recording: phone shows a signed dynamic QR, kiosk verifies it offline, opens the turnstile (mock), and syncs events to the backend.
- Deliverable = PDF built from `report/` (LaTeX) plus the link to this GitHub repo.

## Repo map

| Path | Purpose | Guide |
|---|---|---|
| `CONTEXT.md` | Current status, owners, milestones, settled assumptions (Vietnamese) | — |
| `README.md` | Intro, Git and report-writing conventions (Vietnamese; some stack lines predate M2, CONTEXT.md wins) | — |
| `code/` | M2 source code | [`code/AGENTS.md`](code/AGENTS.md) |
| `code/backend/` | Spring Boot backend, profiles `core` and `edge` | [`code/backend/AGENTS.md`](code/backend/AGENTS.md) |
| `code/kiosk/` | Kiosk PWA (not scaffolded yet) | [`code/kiosk/AGENTS.md`](code/kiosk/AGENTS.md) |
| `code/web-portal/` | Employee web portal (not scaffolded yet) | [`code/web-portal/AGENTS.md`](code/web-portal/AGENTS.md) |
| `code/mocks/` | Turnstile and HR mocks (README only) | [`code/mocks/AGENTS.md`](code/mocks/AGENTS.md) |
| `code/infra/` | Docker Compose demo environment | [`code/infra/AGENTS.md`](code/infra/AGENTS.md) |
| `docs/` | Requirements, API contract, design docs | [`docs/AGENTS.md`](docs/AGENTS.md) |
| `docs/api/` | OpenAPI contract, QR v1 format, test vectors | [`docs/api/AGENTS.md`](docs/api/AGENTS.md) |
| `docs/design/` | Tech-stack decisions, UI tokens, mockups | [`docs/design/AGENTS.md`](docs/design/AGENTS.md) |
| `report/` | LaTeX report (the graded deliverable) | [`report/AGENTS.md`](report/AGENTS.md) |
| `tools/` | Apps Script for GitHub → Google Sheet sync | [`tools/AGENTS.md`](tools/AGENTS.md) |
| `.github/` | `backend-ci.yml` (`./mvnw -B verify`), `kiosk-ci.yml` (`npm ci && npm test && npm run typecheck`), `sync-sheet.yml` + `scripts/sheet-sync*.sh` | [`tools/AGENTS.md`](tools/AGENTS.md) |

## Sources of truth

- **Tasks:** GitHub issues #38–#71 = tasks T36–T69 (issue number = task number + 2). Labels: role `BE`, `FE`, `DEVOPS`, `QA`; feature `AUTH`, `QR`, `SCAN`, `GATE`, `ATTENDANCE`, `OFFLINE`, `EDGE-SYNC`; owner `tv1`…`tv6` (or `ca-nhom` = whole team); phase `gd5-…`–`gd8-…`. Project board: https://github.com/users/ThanhNguyenNCT/projects/1. The Google Sheet tab `M2 Tasks` mirrors issues automatically.
- **Status and decisions:** `CONTEXT.md`. Where `README.md` or older docs disagree, CONTEXT.md is newer.
- **API:** `docs/api/` is contract-first and authoritative. Swagger UI at runtime is generated from code and is not the contract.
- **Design:** `docs/design/tech-stack.md` (stack and code architecture with rejected options); `docs/design/DESIGN-SYSTEM.md` for UI.
- **Assignment text:** `docs/requirements/SA_CC_hk261_Assignment_M1.pdf`, `..._M2.pdf`.

## Team rules agents must follow

- Never push to `main`. Branch `<type>/<tvX>-<topic>` (e.g. `code/tv1-t40-khung-backend`, `report/tv2-use-cases`, `docs/tv1-...`), open a PR, a cross-reviewer approves, then merge. Cross-review pairs (M2): see the "Review cho" column in CONTEXT.md.
- Put `Closes #<issue>` in the PR body when the PR finishes the task; only that (or closing the issue) moves the sheet row to "Xong". A task id in the title (e.g. `feat(backend): T42 ...`) only links the PR. For partial work use `Refs #<issue>`, and keep other tasks' ids out of the title (the sync matches any `Txx` there).
- Commit messages follow Conventional Commits (`docs(report): ...`, `feat(backend): ...`, `fix(kiosk): ...`).
- Each member edits only their own report section; comment on the PR for other people's parts. Do not edit someone else's section on their behalf.
- No secrets in Git: use `.env` (ignored) and update `.env.example`. Do not commit `report/build/`, built PDFs, `node_modules/`, `target/`, `.env`. Demo/dev seed credentials in `db/dev` are public by design.
- Docker Compose / `docker run`: no restart policies (`always`, `unless-stopped`, `on-failure`). Leave the default or `restart: "no"`.
- Language: report and docs written for the team are Vietnamese (keep English technical terms). Code, identifiers and code comments may be English; existing Javadoc/comments are Vietnamese, follow the surrounding file.
- Changing a settled assumption (CONTEXT.md "Giả định thiết kế đã chốt") needs the whole team first.

## Key architecture decisions

- Style: Service-based Architecture (ADR-01). Containers: Web Portal, Kiosk, Core Service (central), Edge Service (per factory), PostgreSQL, RabbitMQ.
- One Spring Boot codebase with two profiles: `core` (login, QR signing, admin, attendance consumer) and `edge` (kiosk device API, edge event store + outbox). Demo runs `core,edge` in one container; a second edge runs with `--profile edge2`.
- Edge code never reads `core.*` tables and vice versa. Edge → core: attendance events via transactional outbox + exchange `tmc.attendance` (ADR-07). Core → edge: config snapshots (public keys, kiosks, revoked employees) via module `edgesync` (fanout exchange `tmc.edge-config`).
- QR v1: `v1.<base64url(payload)>.<base64url(sig)>`, Ed25519 signed by core; kiosk holds only public keys and verifies locally (≤ 2 s). 30 s steps, ±1 step skew, single use (edge claim when LAN is up).
- Kiosk offline: write the event to an IndexedDB outbox before opening the gate; sync when online; server deduplicates by `eventId`.
- Contract in `docs/api/` is authoritative: change it first in a PR, then the code.
- HR export, reporting and admin beyond kiosk revoke are described in the report only, not implemented.

## How to run things

- Backend + infra: [`code/backend/README.md`](code/backend/README.md) (JDK 21 + Docker; `./mvnw -B verify`).
- Demo stack: [`code/infra/docker-compose.yml`](code/infra/docker-compose.yml).
- API lint/docs: [`docs/api/README.md`](docs/api/README.md).
- Report: `cd report && latexmk` → `report/build/main.pdf` ([`README.md`](README.md) "Build báo cáo").
