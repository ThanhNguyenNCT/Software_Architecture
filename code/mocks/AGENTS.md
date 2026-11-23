# code/mocks/ — Stand-ins for TMC's existing systems

Demo-only mocks of the two external systems. Planned as small Spring Boot apps (`docs/design/tech-stack.md` 2.10).

| Folder | Mocks | Port | State |
|---|---|---|---|
| `turnstile-api/` | Turnstile control: open/close gate, status, SSE stream, configurable latency and error rate, static 3D gate page | 8081 | Spring Boot 4.1 app (T41 turnstile part, TV6, issue #43). `./mvnw -B verify`; CI `turnstile-mock-ci.yml` |
| `hr-api/` | HR/Payroll receiving monthly attendance | 8082 | **Not scaffolded** (README only). HR export is described in the report only; no task implements it in M2 |

`turnstile-api`: build/run/test in its `README.md` (`./mvnw spring-boot:run`, `./mvnw -B verify`); compose service `turnstile-mock` starts with plain `docker compose up`. `hr-api` has no code; compose service `hr-mock` stays behind profile `hr`. The HTTPS proxy routes `/gates/**` to `turnstile-mock:8081`.

## Authoritative

- `turnstile-api` contract: `docs/api/turnstile-mock.yaml` (`/gates`, including `GET /gates/stream` SSE events `gate-opened`, `gate-rejected`, `gate-unavailable`, `kiosk-heartbeat`; `GET`/`PUT /gates/config`).
- Gate page: `turnstile-api/src/main/resources/static/index.html` embeds `docs/design/gates/gate-b.html` verbatim (`StaticPageTest` checks it; `tokens.css` is a copy of `docs/design/tokens.css`). Change the design file first, then re-copy; usage and JS API (`GateDemoB.open/offline/reject/reset`) in `docs/design/gates/README.md`.
- `hr-api`: only the "API dự kiến" table in `hr-api/README.md`; no contract file exists.

## Rules

- The backend talks to these only through interfaces (`TurnstileGateway` exists in `gate`; `HrPayrollClient` is report-only).
- Contract-first: change `docs/api/turnstile-mock.yaml` in a PR before changing mock behaviour.
- Docker: no restart policies when adding the compose services.
