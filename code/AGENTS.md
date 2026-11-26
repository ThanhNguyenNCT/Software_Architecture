# code/ — M2 implementation

Source for the one module M2 implements end to end: **attendance event recording**. Phone A (web-portal) shows a signed QR; phone B (kiosk PWA) scans and verifies it with Ed25519 public keys, writes an outbox entry, asks `turnstile-mock` to open the gate, and syncs events to the backend. HR export, reporting and admin are described in the report only.

## Status (11/11/2026)

| Folder | State | Task / owner |
|---|---|---|
| `backend/` | Skeleton merged (T40, PR #74). Most `/api/**` use cases return 501 until T42–T43 | T42 TV5, T43 TV6 |
| `kiosk/` | **Not scaffolded** (README only) | T41 TV4 scaffold, T44 TV2+TV3 |
| `web-portal/` | **Not scaffolded** (README only) | T41 TV4 scaffold, T45 TV4 |
| `mocks/turnstile-api/` | Spring Boot app + gate page; `./mvnw -B verify` | T41 TV6 (turnstile part) |
| `mocks/hr-api/` | **Not scaffolded** (README only, report-only) | — |
| `infra/` | Compose with postgres, rabbitmq, backend, nginx HTTPS proxy (mkcert certs by hand); kiosk, web-portal, mocks, edge2 behind profiles | T46 TV1 (#48) |

## Authoritative here vs elsewhere

- API shapes come from `docs/api/openapi.yaml` and `docs/api/turnstile-mock.yaml`, not from code. Change the contract first.
- Stack and code-architecture choices: `docs/design/tech-stack.md`. UI: `docs/design/DESIGN-SYSTEM.md` and `docs/design/tokens.css`.
- `code/README.md` (Vietnamese) lists ports: backend 8080, web-portal 5173, kiosk 5174 (Vite dev), turnstile-mock 8081, hr-mock 8082, PostgreSQL 5432, RabbitMQ 5672/15672, proxy 80/443 (web-portal)/8443 (kiosk).

## Rules

- External systems (Turnstile, HR) sit behind interfaces (`TurnstileGateway`, `HrPayrollClient`) so mock and real implementations swap (DIP, report Mục 9).
- No secrets in Git; `.env` is ignored, keep `infra/.env.example` current.
- Branch `code/<tvX>-<topic>`, PR with `Closes #<issue>`, cross review.
- Each subfolder keeps its own README (how to run, env vars, main API).
- Docker: no restart policies in compose files or `docker run`.

## Run

```bash
cd code/infra && cp .env.example .env && docker compose up -d --build   # needs certs/tmc.pem + tmc-key.pem (mkcert)
```

Details: `backend/AGENTS.md`, `infra/AGENTS.md`, `infra/README.md`.
