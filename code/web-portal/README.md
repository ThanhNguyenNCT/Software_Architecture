
# Web Portal — TMC Chấm công

Employee-facing web portal for phone A. The current M2 scope is employee login and a dynamic attendance QR code refreshed every 30 seconds. The presenter dashboard is the `/panel` route. History and account management are not implemented.

## Requirements

- Node.js 22 or newer
- npm
- Backend available at `http://localhost:8080` for real API use, or Vite's configured `/api` proxy.

## Setup

```bash
npm ci
cp .env.example .env.local
```

On PowerShell:

```powershell
Copy-Item .env.example .env.local
```

`VITE_USE_MOCK_API=false` is the default and uses the real backend. Set it to `true` only to preview the UI without the backend.

### Mock account

When `VITE_USE_MOCK_API=true`:

- Employee code: `NV100042`
- Password: `TMC123456`

The mock QR is for UI demonstration only. It is not cryptographically signed and will not be accepted by the kiosk.

## Commands

```bash
npm run dev       # Vite development server (0.0.0.0:5173)
npm run lint      # Oxlint
npm test          # Node.js built-in tests for QR timing/retry utilities
npm run typecheck # TypeScript project build without emitting app files
npm run build     # Typecheck and production Vite build
npm run preview   # Preview the production build
npm run gen:api   # Regenerate src/api/schema.d.ts from docs/api/openapi.yaml
```

For phone testing, open the laptop's LAN address through the T46 HTTPS proxy. Do not use `localhost` on the phone. The portal calls `/api` with a same-origin relative URL so the proxy can forward requests to the backend.

## Authentication and QR behaviour

- Session authentication uses the HttpOnly session cookie.
- State-changing auth requests send the `X-XSRF-TOKEN` header from the `XSRF-TOKEN` cookie.
- Login/logout retry once after refreshing the CSRF cookie when the server returns the `forbidden` problem.
- QR countdown uses the server time midpoint offset; a failed refresh retries with 2s, 4s, 8s, then 10s maximum backoff. Browser `online` and tab visibility recovery trigger an immediate retry.
- While a replacement QR is being fetched, the previous QR remains visible and unobscured. An expired overlay appears only after a refresh attempt has failed.

The presenter dashboard is `http://localhost:5173/panel` (DESIGN-SYSTEM.md §6.3). It reads backend health from `/actuator/health` and turnstile-mock data from `/gates/config` and the SSE stream `/gates/stream`; the Vite dev server proxies both to `localhost:8080` and `localhost:8081`. The older control strip at `http://localhost:8081/?panel=1` still works.
