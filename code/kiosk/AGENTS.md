# code/kiosk/ — Kiosk PWA (phone B)

Gate app that runs on a phone: scan the QR with the phone camera, verify the Ed25519 signature locally with cached public keys (no server call, ≤ 2 s), write the event to an IndexedDB outbox **before** opening the gate, call `turnstile-mock`, sync events to the edge when online.

## Status

**Not scaffolded.** Only `README.md` exists (it still says "webcam"; the 09/11 decision is phone camera, see CONTEXT.md). There is no `package.json`, so there are no build or test commands yet. Do not invent them.

- Scaffold (Vite React TS, PWA, HTTPS via mkcert): T41, TV4, issue #43.
- Features: T44, TV2 + TV3, issue #46. Kiosk-side tests: T47, issue #49.

## Authoritative

- Device API: `docs/api/openapi.yaml`, tag `kiosk` (header `X-Kiosk-Key`). Gate API + SSE: `docs/api/turnstile-mock.yaml`.
- QR parsing and verification order: `docs/api/qr-format.md`. Vitest must pass every case in `docs/api/test-vectors/qr-v1.json`.
- Stack (`docs/design/tech-stack.md` 2.9): React 19 + TypeScript + Vite, Tailwind v4 + shadcn/ui, BarcodeDetector with `@zxing/browser` fallback, WebCrypto Ed25519 (`@noble/ed25519` fallback), `idb`, `vite-plugin-pwa`, Vitest + fake-indexeddb.
- UI: `docs/design/DESIGN-SYSTEM.md`, `docs/design/tokens.css`. QR area is always black on white.

## Behaviour that must hold (from backend README / qr-format.md)

- Outbox write fails → do not open the gate. Delete from outbox only `accepted ∪ duplicates ∪ rejected` from the batch response.
- Fail open only on timeout (800 ms), connection error, or 502/503/504.
- Refresh keys and revocations at least every 5 min; if the last refresh is older than `maxConfigAge` (24 h), refuse all scans.

## Planned commands (from docs, not yet wired)

```bash
npx openapi-typescript ../../docs/api/openapi.yaml -o src/api/schema.d.ts
npx openapi-typescript ../../docs/api/turnstile-mock.yaml -o src/api/gates.d.ts
```

Commit the generated files; add a `gen:api` script when scaffolding. CI plan: `npm ci && npm test && npm run build` (not yet in `.github/workflows/`). Port 5174.
