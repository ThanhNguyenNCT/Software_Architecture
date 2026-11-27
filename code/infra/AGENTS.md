# code/infra/ — Docker Compose demo environment

`docker-compose.yml` (project name `tmc-attendance`), `.env.example`, nginx proxy config, a shared frontend Dockerfile. Owner of the demo compose, proxy, certs, seed and run guide: **T46, TV1, issue #48** (moved from TV6 on 12/11). Run guide for people (Vietnamese, including the mkcert steps): `README.md` here.

## Services

| Service | Image | Port | Notes |
|---|---|---|---|
| `postgres` | `postgres:16-alpine` | 5432 | Volume `pgdata`; one DB, schemas `core` and `edge` |
| `rabbitmq` | `rabbitmq:3.13-management-alpine` | 5672, UI 15672 | |
| `backend` | built from `../backend` → `tmc-backend:local` | `127.0.0.1:8080` | `SPRING_PROFILES_ACTIVE=core,edge`; loads public dev seed (`db/dev`); `SERVER_FORWARD_HEADERS_STRATEGY=native` (behind the proxy) |
| `proxy` | `nginx:1.27-alpine` | `80`, `443`, `8443` (`.env`: `PROXY_HTTP_PORT`, `PORTAL_HTTPS_PORT`, `KIOSK_HTTPS_PORT`) | Same-origin HTTPS for the phones. Needs `certs/tmc.pem` + `certs/tmc-key.pem`, else exits with the mkcert command in the log |
| `kiosk` | `frontend/Dockerfile`, context `../kiosk` → `tmc-kiosk:local` | via proxy `:8443` | Profile `kiosk` until T41 (PR #97) merges; build args from `.env` `KIOSK_KEY`, `KIOSK_GATE_ID`, `KIOSK_DIRECTION` → `VITE_*` |
| `web-portal` | `frontend/Dockerfile`, context `../web-portal` | via proxy `:443` | Profile `portal` until T41 + T45 |
| `turnstile-mock` | `../mocks/turnstile-api` | `127.0.0.1:8081` | Always on (T41 turnstile part, TV6, #43). Env `TURNSTILE_DEFAULT_LATENCY_MS`, `TURNSTILE_DEFAULT_FAILURE_RATE` |
| `hr-mock` | `../mocks/hr-api` (Dockerfile not there yet) | `127.0.0.1:8082` | Profile `hr`; HR export is report-only |
| `backend-edge2` | `tmc-backend:local` | `127.0.0.1:8090` | Profile `edge2` only; role `edge`, site `LA`, own DB |
| `postgres-edge2` | `postgres:16-alpine` | none | Profile `edge2` only; volume `pgdata-edge2` |

## Proxy (`nginx/`)

- `templates/default.conf.template` (envsubst by the nginx image: `PORTAL_UPSTREAM`, `KIOSK_UPSTREAM`, `PORTAL_HTTPS_PORT`). `:443` → web-portal, `:8443` → kiosk, `:80` → redirect to https plus `GET /rootCA.pem` (serves `certs/rootCA.pem` if present). Two origins because both apps are SPA/PWA with scope `/`.
- `snippets/tmc-shared.conf`: on both https origins `/api/` and `/actuator/health` → `backend:8080`, `/gates/` → `turnstile-mock:8081` (buffering off for SSE `/gates/stream`).
- Upstreams use `server <name> resolve` (nginx ≥ 1.27.3, keep the image at 1.27+) with Docker DNS, so the proxy starts even if frontend/mock containers do not exist (frontend → 503 with a hint, `/gates` → 502). `docker compose stop backend` gives 502/504 within ~1 s (`proxy_connect_timeout 1s`), which the kiosk treats as fail-open.
- `proxy_hide_header Strict-Transport-Security`: Spring Security sends HSTS on https; dropped so `localhost` is not pinned to https.
- `check-certs.sh` runs as entrypoint via `sh` (no exec bit needed), then execs the stock `/docker-entrypoint.sh`.
- `KIOSK_UPSTREAM=host.docker.internal:5174` / `PORTAL_UPSTREAM=host.docker.internal:5173` proxy to a Vite dev server on the host (HTTP) instead of the containers.

## Certs

- `certs/` is gitignored (also `*.pem`, `*.key`, `*.crt` in this folder, see `.gitignore`). The user creates them with mkcert by hand (`README.md` section 2); agents must not install mkcert or touch the trust store. For local tests, a throwaway `openssl req -x509 ... -keyout certs/tmc-key.pem -out certs/tmc.pem` is fine; never commit it.
- Only `rootCA.pem` may be copied into `certs/`, never `rootCA-key.pem` (the proxy warns if it sees it).

## Frontend image (`frontend/`)

`Dockerfile` (node:22-alpine `npm ci && npm run build` → nginx:1.27-alpine serving `dist/` with SPA fallback, no-cache for `index.html` and the service worker) + `Dockerfile.dockerignore` (BuildKit per-Dockerfile ignore: `node_modules`, `dist`, `certs`, `.env*`). Requirement on an app: `package-lock.json` and a `build` script producing `dist/`. Verified 17/11 against PR #97's kiosk.

## Run

```bash
cp .env.example .env            # values are demo placeholders; .env is gitignored
docker compose up -d --build    # postgres + rabbitmq + backend + proxy
docker compose up -d postgres rabbitmq   # infra only, for ./mvnw spring-boot:run on the host
docker compose --profile kiosk up -d --build   # kiosk (once PR #97 is merged)
docker compose --profile edge2 up -d     # add the second edge
docker compose stop backend     # the planned way to demo connection loss
```

Agents testing this stack: use `-p tmc-t46` (or another own project name) and, if host ports are taken, an uncommitted override file with `ports: !override`; `down -v` only your own project.

## Rules

- **No restart policies** (`always`, `unless-stopped`, `on-failure`). Containers run only when started by hand; leave the default or `restart: "no"`.
- Never commit `.env`, certs or real credentials. Add new variables to `.env.example`. `KIOSK_KEY` is baked into the kiosk JS bundle, so only public demo keys belong there.
- Keep backend/mocks ports bound to `127.0.0.1`; phones reach the stack through the proxy, not directly.
- When an app lands (kiosk, web-portal, turnstile-mock), remove that service's `profiles:` line so plain `docker compose up` starts it, and update `README.md` + this table.
- If `V1__baseline.sql` changes, recreate the volume (`docker compose down -v`) or Flyway validation fails.
- `SPRING_FLYWAY_LOCATIONS` with `db/dev` is demo-only; drop it for any real deployment.
- `.gitattributes` forces LF for `*.sh`, `*.conf`, `*.template`, `Dockerfile` so Windows clones still run in Linux containers.
