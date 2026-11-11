# code/web-portal/ — Employee web portal (phone A)

M2 scope is minimal: an employee logs in and sees their dynamic QR, refreshed every 30 s, on a phone. The actor/screen table in `README.md` (HR, supervisor, admin, executive) is the full design from M1 and is not implemented in M2.

## Status

**Not scaffolded.** Only `README.md` exists; no `package.json`, so no build or test commands yet. Do not invent them.

- Scaffold (Vite React TS, Tailwind v4 + shadcn): T41, TV4, issue #43.
- Feature (login + QR): T45, TV4, issue #47.

## Authoritative

- API: `docs/api/openapi.yaml`, tags `auth` and `qr` (core role).
- Auth: session cookie. Backend uses Spring Security `csrf.spa()`: send header `X-XSRF-TOKEN` with the raw value of cookie `XSRF-TOKEN` on state-changing requests, and re-read the cookie after `POST /api/auth/login` (token rotates). See `docs/api/README.md`.
- Errors: RFC 9457 problem+json; branch on `type`.
- Stack: `docs/design/tech-stack.md` 2.9 (React 19, TypeScript, Vite, Tailwind v4, shadcn/ui, `qrcode.react`, openapi-typescript).
- UI: `docs/design/DESIGN-SYSTEM.md`, `docs/design/tokens.css` (dark "Xưởng công nghiệp" theme; QR always black on white). Visual reference: `docs/design/mockup-m2.html`.

## Planned commands (from docs, not yet wired)

```bash
npx openapi-typescript ../../docs/api/openapi.yaml -o src/api/schema.d.ts
```

Commit the generated file; add a `gen:api` script when scaffolding. CI plan: `npm ci && npm test && npm run build` (not yet in `.github/workflows/`). Port 5173. The phone reaches it via the laptop's LAN IP through the same-origin proxy (T46), not `localhost`.
