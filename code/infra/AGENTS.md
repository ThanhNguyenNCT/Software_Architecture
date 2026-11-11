# code/infra/ — Docker Compose demo environment

`docker-compose.yml` (project name `tmc-attendance`) and `.env.example`. Owner of the full demo compose, seed and run guide: T46, TV6, issue #48.

## Services

| Service | Image | Port | Notes |
|---|---|---|---|
| `postgres` | `postgres:16-alpine` | 5432 | Volume `pgdata`; one DB, schemas `core` and `edge` |
| `rabbitmq` | `rabbitmq:3.13-management-alpine` | 5672, UI 15672 | |
| `backend` | built from `../backend` → `tmc-backend:local` | `127.0.0.1:8080` | `SPRING_PROFILES_ACTIVE=core,edge`; loads public dev seed (`db/dev`) |
| `backend-edge2` | `tmc-backend:local` | `127.0.0.1:8090` | Profile `edge2` only; role `edge`, site `LA`, own DB |
| `postgres-edge2` | `postgres:16-alpine` | none | Profile `edge2` only; volume `pgdata-edge2` |
| `turnstile-mock`, `hr-mock` | — | 8081, 8082 | Commented out until T41 adds Dockerfiles |

Not there yet: the same-origin HTTPS proxy (`/api`, `/gates`) with mkcert for the phones (T46).

## Run

```bash
cp .env.example .env            # values are placeholders; .env is gitignored
docker compose up -d --build    # postgres + rabbitmq + backend
docker compose up -d postgres rabbitmq   # infra only, for ./mvnw spring-boot:run on the host
docker compose --profile edge2 up -d     # add the second edge
docker compose stop backend     # the planned way to demo connection loss
```

## Rules

- **No restart policies** (`always`, `unless-stopped`, `on-failure`). Containers run only when started by hand; leave the default or `restart: "no"`.
- Never commit `.env` or real credentials. Add new variables to `.env.example`.
- Keep backend ports bound to `127.0.0.1`; phones reach the stack through the proxy, not directly.
- If `V1__baseline.sql` changes, recreate the volume (`docker compose down -v`) or Flyway validation fails.
- `SPRING_FLYWAY_LOCATIONS` with `db/dev` is demo-only; drop it for any real deployment.
