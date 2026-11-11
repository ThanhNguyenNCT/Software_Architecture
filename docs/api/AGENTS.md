# docs/api/ — API contract (contract-first, T39)

Hand-written contracts that backend, kiosk, web-portal and turnstile-mock implement. T39 (TV1, issue #41), merged in PR #73. This folder is the source of truth; the Swagger UI at `/swagger-ui.html` is generated from code and only for trying the API.

## Files

| File | Content |
|---|---|
| `openapi.yaml` | OpenAPI 3.1 of the backend. Tags `auth`, `qr`, `admin` (core role), `kiosk` (edge role). Each operation has `x-tmc-role` and `x-tmc-problems` |
| `turnstile-mock.yaml` | OpenAPI 3.1 of `/gates` (port 8081), including SSE `GET /gates/stream` |
| `qr-format.md` | QR v1 bytes (18-byte payload), Ed25519 signing input, verification order → problem slug |
| `test-vectors/qr-v1.json` | 3 **test-only** Ed25519 keys (ACTIVE, REVOKED, RETIRED) and 22 cases (5 valid, 17 invalid) |

## Lint and preview

```bash
npx --yes @redocly/cli@latest lint docs/api/openapi.yaml docs/api/turnstile-mock.yaml
npx --yes @redocly/cli@latest build-docs docs/api/openapi.yaml -o build/api.html
```

Lint must report no errors. Accepted warnings: `info-license`, `no-server-example.com`, `no-unused-components` (SSE payload schemas in turnstile-mock). `build/` is not committed. There is no CI job for lint; run it before opening a PR.

## Rules

- Change the contract here first, in its own PR, then the code. Keep `x-tmc-problems` in sync with `code/backend/.../shared/problem/ProblemTypes.java`.
- Errors are RFC 9457 `application/problem+json` with `type = https://tmc.example/problems/<slug>`.
- Auth: web uses session cookie + `X-XSRF-TOKEN` (raw `XSRF-TOKEN` cookie value); kiosk uses `X-Kiosk-Key` only, cookies ignored on `/api/kiosk/**`.
- Keep `qr-v1.json` byte-stable: do not reformat, re-sign or regenerate it. The codes are signed over exact ASCII bytes, and `TmcApplicationTests` copies the `valid-current-step` code verbatim. Add cases rather than editing existing ones, and update the counts above and in `README.md` when you do.
- The keys in `qr-v1.json` are public. Never use them for demo or deployment; demo keys are generated separately and never committed.
- Changing `qr-format.md` structure means a new version prefix (`v2`); kiosks reject unknown versions.
- After `openapi.yaml` changes, kiosk and web-portal regenerate types (`npx openapi-typescript ...`, see `README.md`).

Related: T42 (#44), T43 (#45), T44 (#46), T47 (#49), T49 (#51).
