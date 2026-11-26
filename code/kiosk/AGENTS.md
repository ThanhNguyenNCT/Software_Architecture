# code/kiosk/ — Kiosk PWA (phone B)

Gate app that runs on a phone: scan the QR with the phone camera, verify the Ed25519 signature locally with cached public keys (no server call, ≤ 2 s), write the event to an IndexedDB outbox **before** opening the gate, call `turnstile-mock`, sync events to the edge when online.

## Status

**Not scaffolded as an app yet** (no Vite/React/PWA; phone-camera PWA decided 09/11). A minimal `package.json` exists only for Vitest + `tsc`: `npm ci && npm test && npm run typecheck`. T41 replaces it with the Vite scaffold and must keep these scripts.

- `src/qr/`: QR v1 parse + verification steps 1–5 (`verifyQr`), plain TypeScript, no React. Ed25519 via WebCrypto, fallback `@noble/ed25519` (`zip215: false`). `verifyQr.test.ts` runs every case of `docs/api/test-vectors/qr-v1.json` with both verifiers. Step 6 (scan-claim) and fail-open belong to the caller.
- `src/outbox/`: IndexedDB (`idb`) DB `tmc-kiosk` with stores `outbox` (ordered by `seq`, unique `eventId`), `nonces` (local nonce cache, key `employeeId:timeStep:nonce`) and `rejectedLog`, plus `config` (cached keyset/ETag, revocations, `refreshedAt`, `kioskRevoked`; DB still v1 because unreleased, bump the version for any later schema change). `Outbox.enqueue` writes the event and, for GRANTED, the nonce in one transaction; if it throws, do not open the gate. `acknowledge(BatchResult)` deletes only `accepted ∪ duplicates ∪ rejected`. `syncOutbox` + `createHttpBatchSender` post batches of ≤ 100 to `/api/kiosk/events:batch`; whole-batch errors keep the batch, 403 `kiosk-revoked` stops. `buildEvent` maps a `QrVerification` to an `AttendanceEvent` (`null` for `qr-malformed`). Tests: `outbox.test.ts` with fake-indexeddb.
- `src/scan/`: one scan end to end, no UI. `createScanner(deps)(code)` → `granted` / `denied` / `unavailable`: config usable → `verifyQr` → local nonce cache → `scan-claims` (`createHttpScanClaimer`, 800 ms, fail-open only on timeout/network/502–504, `recordedOffline = true`) → `outbox.enqueue` → `turnstile.open`. `ConfigStore` refreshes `/api/kiosk/keys` (ETag/304) and `/api/kiosk/revocations` and refuses scans when older than 24 h or kiosk-revoked. `TurnstileGateway` interface + `createHttpTurnstile` (retry `open` once). `createKioskRuntime` runs the background work: refresh every 5 min (+ purge expired nonces; one refresh at a time), sync every 30 s and after each enqueue (`requestSync`, one run at a time), heartbeat every 5 s (`createHttpHeartbeat`). After a `fatal` sync result, sync stops until `retrySync()` (admin "retry" button) or `nudge()`; while kiosk-revoked, sync is skipped but refresh keeps running. `nudge()` on the browser `online` event; UI reads `status()` / `subscribe()` (online, outboxSize, lastSyncAt, config, syncError). Not wired yet: camera, UI, `main.tsx` composition — after T41. Tests: `scan.test.ts`, `runtime.test.ts`.
- `src/device/`: browser glue, no React. `parseKioskParams(location.search, VITE_KIOSK_ID)` → `kioskId` (`?kioskId=` does **not** switch stations: the server derives the kiosk from `X-Kiosk-Key`, and key/gate are build-time `VITE_KIOSK_KEY`/`VITE_GATE_ID`, so `?kioskId=` must equal `VITE_KIOSK_ID` or the result is `kiosk-id-mismatch`; empty or not matching schema `KioskId` → `kiosk-id-invalid`, never a silent fallback; show the error and do not start scanning) and `facing` (`?cam=front` → `user`, default `environment`, pass to `getUserMedia({ video: { facingMode } })`). `createScreenWakeLock()` keeps the screen on: `start()` after the camera starts, re-acquires when the tab becomes visible again, never throws (`unsupported` / `denied` are states for the UI), `stop()` when the camera stops. Tests: `kioskParams.test.ts`, `wakeLock.test.ts`.

- Scaffold (Vite React TS, PWA, HTTPS via mkcert): T41, TV4, issue #43.
- Features: T44, TV2 + TV3, issue #46. Kiosk-side tests: T47, issue #49.

## Authoritative

- Device API: `docs/api/openapi.yaml`, tag `kiosk` (header `X-Kiosk-Key`). Gate API + SSE: `docs/api/turnstile-mock.yaml`.
- QR parsing and verification order: `docs/api/qr-format.md`. Vitest must pass every case in `docs/api/test-vectors/qr-v1.json`.
- Stack (`docs/design/tech-stack.md` 2.9): React 19 + TypeScript + Vite, Tailwind v4 + shadcn/ui, `jsQR` for kiosk camera-frame QR decoding (canvas-based; no `BarcodeDetector` / `@zxing/browser` fallback), WebCrypto Ed25519 (`@noble/ed25519` fallback), `idb`, `vite-plugin-pwa`, Vitest + fake-indexeddb.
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

Commit the generated files; add a `gen:api` script when scaffolding. CI: `.github/workflows/kiosk-ci.yml` runs `npm ci && npm test && npm run typecheck`; add `npm run build` after scaffolding. Port 5174.
