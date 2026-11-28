
# code/web-portal/ — Employee web portal (phone A)

## Current scope

M2 employee portal: authenticate an employee with the backend session cookie and show a signed dynamic attendance QR refreshed every 30 seconds. Route `/panel` (`src/panel/`, DESIGN-SYSTEM.md §6.3) is the presenter dashboard on the laptop: backend health, turnstile-mock latency/failure sliders (`PUT /gates/config`), per-kiosk outbox from SSE heartbeats, and the latest gate events from `GET /gates/stream`. It needs `/gates/**` and `/actuator/health` on the same origin (Vite dev proxy; nginx in `code/infra`). There is no admin API to revoke signing keys, so that card is informational. History and account management are not implemented.

## Commands

Run from `code/web-portal`:

```bash
npm ci
npm run dev
npm run lint
npm test
npm run typecheck
npm run build
npm run gen:api
```

CI runs install, API type generation verification, lint, tests, and production build on changes to this app or its shared frontend build configuration.

## Authoritative contracts

- API: `docs/api/openapi.yaml`, auth and QR endpoints.
- Auth: session cookie. Backend uses Spring Security `csrf.spa()`: send header `X-XSRF-TOKEN` with the raw value of cookie `XSRF-TOKEN` on state-changing requests, and re-read the cookie after `POST /api/auth/login` because the token rotates. See `docs/api/README.md`.
- Errors: RFC 9457 problem+json; branch on `type`.
- Stack: `docs/design/tech-stack.md` and `docs/design/DESIGN-SYSTEM.md`; React 19, TypeScript, Vite, Tailwind v4, `qrcode.react`, and openapi-typescript. The current M2 portal uses scoped CSS for its implemented screens; do not introduce unrelated component-system migration in this review fix.
- UI: `docs/design/DESIGN-SYSTEM.md`, `docs/design/tokens.css`, and `docs/design/mockup-m2.html`. QR must remain black on white.
- The phone reaches the portal via the laptop LAN IP through the T46 same-origin HTTPS proxy, not `localhost`.
- `VITE_USE_MOCK_API=true` is for UI preview only; mock QR payloads are not signed and are not accepted by the kiosk.
