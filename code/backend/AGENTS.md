# code/backend/ — Spring Boot backend (core + edge)

Java 21, Spring Boot 4.1.2, Spring Modulith, Maven Wrapper. One codebase, roles chosen by Spring profile: `core` (central), `edge` (per factory), `dev` (local seed + local infra). Demo runs `core,edge` in one container. Full guide in Vietnamese: `README.md` here.

## Status

T40 skeleton merged (PR #74): packages, Flyway V1, security, profiles, Dockerfile, architecture tests, CI, core → edge config sync. Use-case logic is pending; most `/api/**` endpoints return **501** until T42 (`qr`, TV5, #44) and T43 (`attendance`, TV6, #45). Working now: `/actuator/health`, auth, `POST /api/admin/kiosks/{id}/revoke`. Tests: T47 (TV1, #49).

## Authoritative

- HTTP contract: `docs/api/openapi.yaml`. Problem slugs: `shared/problem/ProblemTypes.java`, must match `x-tmc-problems` in the contract.
- QR format and verification order: `docs/api/qr-format.md`; vectors `docs/api/test-vectors/qr-v1.json`.
- Schema: `src/main/resources/db/migration/V1__baseline.sql` (schemas `core` and `edge`). Hibernate is `ddl-auto: validate`.

## Layout (`src/main/java/vn/edu/hcmut/tmc/`)

Each direct subpackage is a Spring Modulith module: `shared` (open module: profiles, roles, security config, problem details), `identity`, `qr`, `attendance`, `gate`, `edgesync`, `audit`. Only `qr` and `attendance` use `api/ application/ domain/ infrastructure/`. `reporting` and `integration.hr` do not exist in code.

## Build / test / run

Needs JDK 21 (`JAVA_HOME`) and a running Docker (Testcontainers PostgreSQL 16 + RabbitMQ 3.13).

```bash
./mvnw -B verify                                    # what CI runs (.github/workflows/backend-ci.yml)
./mvnw spring-boot:run -Dspring-boot.run.profiles=core,edge,dev   # needs: cd ../infra && docker compose up -d postgres rabbitmq
curl localhost:8080/actuator/health
```

Swagger UI: http://localhost:8080/swagger-ui.html. Dev seed (public, not secret): users `E001`/`E002`/`E003`/`G001`/`A001`, password `dev-password`; revoked employee `E900`; kiosk `BD-K01`, key `dev-kiosk-key-BD-K01` (`db/dev/R__dev_seed.sql`).

## Rules

- `ArchitectureTest` fails the build if: a module uses another module's subpackages or creates a cycle (`ApplicationModules.verify()`); `qr.domain` / `attendance.domain` import Spring, JPA or Hibernate; `attendance` depends on anything inside `qr`. Keep domain packages plain Java.
- Edge code must not read/write `core.*` tables and vice versa; talk only via RabbitMQ (`tmc.attendance`, `tmc.edge-config`). This is a stated rule, not covered by `ArchitectureTest`, so check it in review.
- Data owned by a module reaches edge by implementing `EdgeConfigContributor` (core) and `EdgeConfigApplier` (edge); `edgesync` only transports.
- Event writes use `JdbcClient` with `ON CONFLICT (event_id) DO NOTHING`; dedupe lives in DB constraints.
- Migrations (team rule, 11/11/2026): `V1__baseline.sql` may be edited in place until milestone G7 (19/11/2026). After G7, every schema change is a new `V2__...` (`V3__...`) file; never edit an applied migration. Editing V1 changes its Flyway checksum, so local databases (compose volume `pgdata`) must be recreated.
- `TmcApplicationTests` has one intentional `@Disabled` test (`wrongJsonTypeInOneEventIsRejectedNotWholeBatch`): T43 acceptance, enable it there.
- Change `docs/api/openapi.yaml` first when an endpoint changes.
