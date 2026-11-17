# code/mocks/ — Stand-ins for TMC's existing systems

Demo-only mocks of the two external systems. Planned as small Spring Boot apps (`docs/design/tech-stack.md` 2.10).

| Folder | Mocks | Port | State |
|---|---|---|---|
| `turnstile-api/` | Turnstile control: open/close gate, status, SSE stream, configurable latency and error rate, static 3D gate page | 8081 | **Not scaffolded** (README only). T41 turnstile part, TV6, issue #43 |
| `hr-api/` | HR/Payroll receiving monthly attendance | 8082 | **Not scaffolded** (README only). HR export is described in the report only; no task implements it in M2 |

There is no build or run command yet. The compose services `turnstile-mock` / `hr-mock` in `code/infra/docker-compose.yml` sit behind profiles `turnstile` / `hr` and build from a `Dockerfile` in the mock folder (to be added with the code; the service listens on 8081 / 8082). When it exists, remove the `profiles:` line. The HTTPS proxy already routes `/gates/**` to `turnstile-mock:8081`.

## Authoritative

- `turnstile-api` contract: `docs/api/turnstile-mock.yaml` (`/gates`, including `GET /gates/stream` SSE events `gate-opened`, `gate-rejected`, `kiosk-heartbeat`). It supersedes the "API dự kiến" table in `turnstile-api/README.md` where they differ.
- Gate page: copy `docs/design/gates/gate-b.html` into `turnstile-api/src/main/resources/static/`; usage and JS API (`GateDemoB.open/offline/reject/reset`) in `docs/design/gates/README.md`.
- `hr-api`: only the "API dự kiến" table in `hr-api/README.md`; no contract file exists.

## Rules

- The backend talks to these only through interfaces (`TurnstileGateway` exists in `gate`; `HrPayrollClient` is report-only).
- Contract-first: change `docs/api/turnstile-mock.yaml` in a PR before changing mock behaviour.
- Docker: no restart policies when adding the compose services.
