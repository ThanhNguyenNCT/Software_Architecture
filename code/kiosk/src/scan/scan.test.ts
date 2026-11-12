import { IDBFactory } from 'fake-indexeddb';
import 'fake-indexeddb/auto';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { afterEach, beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { openKioskDb, Outbox, PROBLEM_BASE, type KioskDb } from '../outbox';
import type { KeySet, Revocations } from '../qr';
import { createHttpScanClaimer, type ClaimOutcome, type ScanClaimer } from './claim';
import { ConfigStore, type UsableConfig } from './config';
import { createScanner, type ScannerDeps } from './scanner';
import { createHttpTurnstile, type TurnstileGateway } from './turnstile';

// ---- dữ liệu từ bộ vector dùng chung ----
interface Vectors {
  now: { instant: string };
  keys: KeySet['keys'];
  revocations: Revocations;
  cases: { id: string; code: string }[];
}
const vectors: Vectors = JSON.parse(
  readFileSync(fileURLToPath(new URL('../../../../docs/api/test-vectors/qr-v1.json', import.meta.url)), 'utf8'),
);
const keySet: KeySet = { keys: vectors.keys.map(({ keyVersion, alg, publicKey, notBefore, notAfter, status }) => ({ keyVersion, alg, publicKey, notBefore, notAfter, status })) };
const revocations: Revocations = { revokedEmployeeIds: vectors.revocations.revokedEmployeeIds, revokedKeyVersions: vectors.revocations.revokedKeyVersions };
const codeOf = (id: string) => vectors.cases.find((c) => c.id === id)!.code;
const NOW = Date.parse(vectors.now.instant) + 7_000;
const VALID = codeOf('valid-current-step');

const json = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...headers } });
const problem = (status: number, slug: string) => json(status, { type: `${PROBLEM_BASE}${slug}`, title: slug, status });

let db: KioskDb;
let outbox: Outbox;
beforeEach(async () => {
  globalThis.indexedDB = new IDBFactory();
  db = await openKioskDb();
  outbox = new Outbox(db, () => NOW);
});
afterEach(() => db.close());

// ---------------------------------------------------------------------------
describe('createScanner', () => {
  let ids = 0;
  let calls: string[];
  let turnstile: { open: Mock<TurnstileGateway['open']>; reject: Mock<TurnstileGateway['reject']> };
  let usable: UsableConfig;
  let markKioskRevoked: Mock<() => Promise<void>>;

  beforeEach(() => {
    calls = [];
    usable = { usable: true, keySet, revocations };
    markKioskRevoked = vi.fn(async (): Promise<void> => undefined);
    turnstile = {
      open: vi.fn<TurnstileGateway['open']>(async () => {
        calls.push(`open (outbox=${await outbox.count()})`);
        return true;
      }),
      reject: vi.fn<TurnstileGateway['reject']>(async () => {
        calls.push('reject');
      }),
    };
  });

  function scanner(claim: ScanClaimer | ClaimOutcome, extra: Partial<ScannerDeps> = {}) {
    const claimFn = vi.fn(typeof claim === 'function' ? claim : async () => claim);
    const scan = createScanner({
      gateId: 'BD-G01',
      direction: 'IN',
      config: { usable: () => usable, markKioskRevoked },
      outbox,
      claim: claimFn,
      turnstile,
      now: () => NOW,
      newEventId: () => `evt-${++ids}`,
      ...extra,
    });
    return { scan, claimFn };
  }

  it('online: claim 201 → ghi outbox rồi mới mở cổng', async () => {
    const { scan, claimFn } = scanner({ kind: 'claimed' });
    const r = await scan(VALID);

    expect(r).toMatchObject({ outcome: 'granted', gateOpened: true, event: { result: 'GRANTED', recordedOffline: false, employeeId: 100042 } });
    expect(claimFn).toHaveBeenCalledWith({ eventId: expect.any(String), code: VALID, gateId: 'BD-G01' });
    expect(calls).toEqual(['open (outbox=1)']);
    const [rec] = await outbox.peekBatch();
    expect(rec.event.eventId).toBe(claimFn.mock.calls[0][0].eventId); // cùng eventId cho claim và sự kiện
  });

  it('offline: vẫn mở cổng, recordedOffline = true', async () => {
    const { scan } = scanner({ kind: 'offline', reason: 'timeout' });
    expect(await scan(VALID)).toMatchObject({ outcome: 'granted', event: { recordedOffline: true } });
    expect(calls).toEqual(['open (outbox=1)']);
  });

  it('offline: cùng mã quét lần hai ở kiosk này bị từ chối, không claim lại', async () => {
    const { scan, claimFn } = scanner({ kind: 'offline', reason: 'timeout' });
    await scan(VALID);
    const r = await scan(VALID);
    expect(r).toMatchObject({ outcome: 'denied', reason: 'code-already-used', event: { result: 'DENIED', denyReason: 'code-already-used' } });
    expect(claimFn).toHaveBeenCalledTimes(1);
    expect(turnstile.open).toHaveBeenCalledTimes(1);
  });

  it.each([
    ['409 code-already-used', 409, 'code-already-used'],
    ['403 employee-revoked', 403, 'employee-revoked'],
    ['400 qr-expired (đồng hồ edge)', 400, 'qr-expired'],
    ['401 kiosk-unauthenticated', 401, 'kiosk-unauthenticated'],
  ] as const)('claim %s → từ chối, ghi DENIED, không mở cổng', async (_n, status, slug) => {
    const { scan, claimFn } = scanner({ kind: 'denied', status, problem: slug });
    const r = await scan(VALID);
    expect(r).toMatchObject({ outcome: 'denied', reason: slug, event: { result: 'DENIED', denyReason: slug } });
    expect((r as { event: { eventId: string } }).event.eventId).toBe(claimFn.mock.calls[0][0].eventId);
    expect(turnstile.open).not.toHaveBeenCalled();
    expect(turnstile.reject).toHaveBeenCalledWith({ gateId: 'BD-G01', eventId: (r as { event: { eventId: string } }).event.eventId, reason: slug });
    expect(await outbox.count()).toBe(1);
  });

  it('employee-revoked không làm kiosk ngừng quét', async () => {
    let first = true;
    const { scan } = scanner(async () => {
      const r: ClaimOutcome = first ? { kind: 'denied', status: 403, problem: 'employee-revoked' } : { kind: 'claimed' };
      first = false;
      return r;
    });
    await scan(VALID);
    expect(markKioskRevoked).not.toHaveBeenCalled();
    expect(await scan(codeOf('valid-previous-step'))).toMatchObject({ outcome: 'granted' });
  });

  it('claim 500 → từ chối, không có slug nên không ghi sự kiện', async () => {
    const { scan } = scanner({ kind: 'denied', status: 500, problem: null });
    expect(await scan(VALID)).toMatchObject({ outcome: 'denied', reason: 'http-500', event: null });
    expect(await outbox.count()).toBe(0);
    expect(turnstile.open).not.toHaveBeenCalled();
  });

  it('kiosk-revoked → ngừng quét, đánh dấu cấu hình', async () => {
    const { scan } = scanner({ kind: 'kiosk-revoked' });
    expect(await scan(VALID)).toEqual({ outcome: 'unavailable', reason: 'kiosk-revoked' });
    expect(markKioskRevoked).toHaveBeenCalledOnce();
    expect(turnstile.open).not.toHaveBeenCalled();
  });

  it('mã sai định dạng → chỉ gọi reject (không eventId), không tạo sự kiện, không claim', async () => {
    const { scan, claimFn } = scanner({ kind: 'claimed' });
    expect(await scan('https://example.com/not-a-tmc-code')).toMatchObject({ outcome: 'denied', reason: 'qr-malformed', event: null });
    expect(turnstile.reject).toHaveBeenCalledWith({ gateId: 'BD-G01', reason: 'qr-malformed' });
    expect(claimFn).not.toHaveBeenCalled();
    expect(await outbox.count()).toBe(0);
  });

  it.each([
    ['expired-past', 'qr-expired'],
    ['tampered-payload', 'signature-invalid'],
    ['unknown-key-version', 'key-unknown'],
    ['employee-revoked', 'employee-revoked'],
  ])('lỗi bước 2–5 (%s) → DENIED %s, không claim', async (id, slug) => {
    const { scan, claimFn } = scanner({ kind: 'claimed' });
    expect(await scan(codeOf(id))).toMatchObject({ outcome: 'denied', reason: slug, event: { result: 'DENIED', denyReason: slug } });
    expect(claimFn).not.toHaveBeenCalled();
    expect(turnstile.open).not.toHaveBeenCalled();
  });

  it('ghi outbox hỏng → KHÔNG mở cổng', async () => {
    vi.spyOn(outbox, 'enqueue').mockRejectedValue(new DOMException('quota', 'QuotaExceededError'));
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const { scan } = scanner({ kind: 'claimed' });
    expect(await scan(VALID)).toEqual({ outcome: 'unavailable', reason: 'outbox-unavailable' });
    expect(turnstile.open).not.toHaveBeenCalled();
    expect(turnstile.reject).toHaveBeenCalledWith(expect.objectContaining({ reason: 'outbox-unavailable' }));
  });

  it('cấu hình quá cũ → từ chối mọi lượt quét, không xác minh', async () => {
    usable = { usable: false, reason: 'config-stale' };
    const { scan, claimFn } = scanner({ kind: 'claimed' });
    expect(await scan(VALID)).toEqual({ outcome: 'unavailable', reason: 'config-stale' });
    expect(claimFn).not.toHaveBeenCalled();
    expect(await outbox.count()).toBe(0);
  });

  it('cổng không phản hồi → sự kiện GRANTED vẫn trong outbox, báo gateOpened = false', async () => {
    turnstile.open.mockResolvedValue(false);
    const { scan } = scanner({ kind: 'claimed' });
    expect(await scan(VALID)).toMatchObject({ outcome: 'granted', gateOpened: false });
    expect(await outbox.count()).toBe(1);
  });

  it('claim được nhưng outbox báo nonce đã dùng → DENIED cùng eventId với claim', async () => {
    const { NonceAlreadyUsedError } = await import('../outbox');
    const real = outbox.enqueue.bind(outbox);
    vi.spyOn(outbox, 'enqueue')
      .mockRejectedValueOnce(new NonceAlreadyUsedError('k'))
      .mockImplementation(real);
    const { scan, claimFn } = scanner({ kind: 'claimed' });
    const r = await scan(VALID);
    expect(r).toMatchObject({ outcome: 'denied', reason: 'code-already-used', event: { result: 'DENIED' } });
    expect((r as { event: { eventId: string } }).event.eventId).toBe(claimFn.mock.calls[0][0].eventId);
    expect(turnstile.open).not.toHaveBeenCalled();
  });

  it('gọi onEnqueued sau khi ghi outbox', async () => {
    const onEnqueued = vi.fn();
    const { scan } = scanner({ kind: 'claimed' }, { onEnqueued });
    await scan(VALID);
    expect(onEnqueued).toHaveBeenCalledOnce();
  });
});

// ---------------------------------------------------------------------------
describe('createHttpScanClaimer', () => {
  const req = { eventId: 'e1', code: VALID, gateId: 'BD-G01' };
  const claimer = (impl: (url: string, init: RequestInit) => Promise<Response>, timeoutMs?: number) =>
    createHttpScanClaimer({ baseUrl: 'https://edge', kioskKey: 'k', timeoutMs, fetch: impl as unknown as typeof fetch });

  it('201 → claimed; gửi đúng endpoint, header, body', async () => {
    const f = vi.fn(async () => json(201, { kioskId: 'BD-K01', gateId: 'BD-G01', claimedAt: 'x' }));
    expect(await claimer(f)(req)).toEqual({ kind: 'claimed' });
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe('https://edge/api/kiosk/scan-claims');
    expect(init.headers).toMatchObject({ 'X-Kiosk-Key': 'k' });
    expect(JSON.parse(init.body as string)).toEqual(req);
  });

  it('hết thời gian → offline (timeout)', async () => {
    const hang = (_u: string, init: RequestInit) =>
      new Promise<Response>((_, reject) => init.signal!.addEventListener('abort', () => reject(init.signal!.reason)));
    expect(await claimer(hang, 20)(req)).toEqual({ kind: 'offline', reason: 'timeout' });
  });

  it('mặc định timeout 800 ms', async () => {
    let signal: AbortSignal | undefined;
    await claimer(async (_u, init) => {
      signal = init.signal!;
      return json(201, {});
    })(req);
    expect(signal).toBeDefined();
    // AbortSignal.timeout không lộ thời lượng; kiểm hằng số thay vào đó.
    const { CLAIM_TIMEOUT_MS } = await import('./claim');
    expect(CLAIM_TIMEOUT_MS).toBe(800);
  });

  it('lỗi kết nối → offline', async () => {
    expect(await claimer(async () => { throw new TypeError('Failed to fetch'); })(req)).toEqual({ kind: 'offline', reason: 'network: TypeError' });
  });

  it.each([502, 503, 504])('%i → offline', async (status) => {
    expect(await claimer(async () => new Response('', { status }))(req)).toEqual({ kind: 'offline', reason: `http ${status}` });
  });

  it.each([
    [400, 'validation-failed'],
    [400, 'signature-invalid'],
    [401, 'kiosk-unauthenticated'],
    [403, 'employee-revoked'],
    [409, 'code-already-used'],
  ])('%i %s → denied', async (status, slug) => {
    expect(await claimer(async () => problem(status, slug))(req)).toEqual({ kind: 'denied', status, problem: slug });
  });

  it('403 kiosk-revoked → kiosk-revoked (phân biệt theo type)', async () => {
    expect(await claimer(async () => problem(403, 'kiosk-revoked'))(req)).toEqual({ kind: 'kiosk-revoked' });
  });

  it('500 hoặc body hỏng → denied không slug, không phải offline', async () => {
    expect(await claimer(async () => new Response('oops', { status: 500 }))(req)).toEqual({ kind: 'denied', status: 500, problem: null });
  });
});

// ---------------------------------------------------------------------------
describe('ConfigStore', () => {
  const revBody = { version: 1, generatedAt: vectors.now.instant, ...revocations };
  let now: number;
  let keyCalls: RequestInit[];

  function fetchWith(handlers: { keys: () => Response; revocations: () => Response }) {
    keyCalls = [];
    return (async (url: string, init: RequestInit) => {
      if (url.endsWith('/api/kiosk/keys')) {
        keyCalls.push(init);
        return handlers.keys();
      }
      return handlers.revocations();
    }) as unknown as typeof fetch;
  }

  const load = (f: typeof fetch) => ConfigStore.load(db, { baseUrl: '', kioskKey: 'k', fetch: f, now: () => now });

  beforeEach(() => {
    now = NOW;
  });

  it('chưa từng làm mới → config-stale', async () => {
    const store = await load(fetchWith({ keys: () => json(200, keySet), revocations: () => json(200, revBody) }));
    expect(store.usable()).toEqual({ usable: false, reason: 'config-stale' });
  });

  it('làm mới thành công → dùng được, còn sau khi tải lại', async () => {
    const f = fetchWith({ keys: () => json(200, keySet, { ETag: '"ks-1"' }), revocations: () => json(200, revBody) });
    const store = await load(f);
    expect(await store.refresh()).toBe('refreshed');
    expect(store.usable()).toMatchObject({ usable: true, keySet, revocations: { revokedEmployeeIds: [100099] } });

    const reloaded = await load(f);
    expect(reloaded.usable().usable).toBe(true);
    expect(reloaded.snapshot.keysEtag).toBe('"ks-1"');
  });

  it('gửi If-None-Match; 304 giữ keyset cũ và vẫn tính là làm mới', async () => {
    let first = true;
    const f = fetchWith({
      keys: () => {
        const r = first ? json(200, keySet, { ETag: '"ks-1"' }) : new Response(null, { status: 304, headers: { ETag: '"ks-1"' } });
        first = false;
        return r;
      },
      revocations: () => json(200, revBody),
    });
    const store = await load(f);
    await store.refresh();
    now += 60_000;
    expect(await store.refresh()).toBe('refreshed');
    expect((keyCalls[1].headers as Record<string, string>)['If-None-Match']).toBe('"ks-1"');
    expect(store.snapshot.keySet).toEqual(keySet);
    expect(store.snapshot.refreshedAt).toBe(now);
  });

  it('một trong hai lỗi → failed, giữ refreshedAt cũ', async () => {
    let revOk = true;
    const store = await load(fetchWith({ keys: () => json(200, keySet), revocations: () => (revOk ? json(200, revBody) : new Response('', { status: 503 })) }));
    await store.refresh();
    const at = store.snapshot.refreshedAt;
    revOk = false;
    now += 60_000;
    expect(await store.refresh()).toBe('failed');
    expect(store.snapshot.refreshedAt).toBe(at);
  });

  it('keyset mới + revocations lỗi → lưu keyset và ETag mới, giữ refreshedAt', async () => {
    const rotated: KeySet = { keys: [...keySet.keys].reverse() };
    let round = 0;
    const store = await load(fetchWith({
      keys: () => (round === 0 ? json(200, keySet, { ETag: '"ks-1"' }) : json(200, rotated, { ETag: '"ks-2"' })),
      revocations: () => (round === 0 ? json(200, revBody) : new Response('', { status: 503 })),
    }));
    await store.refresh();
    const at = store.snapshot.refreshedAt;
    round = 1;
    now += 60_000;
    expect(await store.refresh()).toBe('failed');
    expect(store.snapshot).toMatchObject({ keySet: rotated, keysEtag: '"ks-2"', refreshedAt: at });
  });

  it('cũ hơn 24 giờ → config-stale; đúng 24 giờ vẫn dùng được', async () => {
    const store = await load(fetchWith({ keys: () => json(200, keySet), revocations: () => json(200, revBody) }));
    await store.refresh();
    now += 24 * 3600_000;
    expect(store.usable().usable).toBe(true);
    now += 1;
    expect(store.usable()).toEqual({ usable: false, reason: 'config-stale' });
  });

  it('403 kiosk-revoked → ngừng quét, còn sau khi tải lại', async () => {
    const f = fetchWith({ keys: () => problem(403, 'kiosk-revoked'), revocations: () => problem(403, 'kiosk-revoked') });
    const store = await load(f);
    expect(await store.refresh()).toBe('kiosk-revoked');
    expect(store.usable()).toEqual({ usable: false, reason: 'kiosk-revoked' });
    expect((await load(f)).usable()).toEqual({ usable: false, reason: 'kiosk-revoked' });
  });

  it('mất mạng → failed', async () => {
    const store = await load((async () => { throw new TypeError('Failed to fetch'); }) as unknown as typeof fetch);
    expect(await store.refresh()).toBe('failed');
  });
});

// ---------------------------------------------------------------------------
describe('createHttpTurnstile', () => {
  const open = { gateId: 'BD-G01', eventId: 'e1', employeeId: 100042, direction: 'IN' as const };

  it('mở cổng: gọi đúng endpoint và body (không lặp gateId)', async () => {
    const f = vi.fn(async () => json(200, { opened: true, latencyMs: 5 }));
    expect(await createHttpTurnstile({ baseUrl: '', fetch: f as unknown as typeof fetch }).open(open)).toBe(true);
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe('/gates/BD-G01/open');
    expect(JSON.parse(init.body as string)).toEqual({ eventId: 'e1', employeeId: 100042, direction: 'IN' });
  });

  it('503 thì gọi lại một lần với cùng eventId', async () => {
    const f = vi.fn().mockResolvedValueOnce(problem(503, 'gate-unavailable')).mockResolvedValueOnce(json(200, { opened: true, latencyMs: 5 }));
    expect(await createHttpTurnstile({ baseUrl: '', fetch: f }).open(open)).toBe(true);
    expect(f).toHaveBeenCalledTimes(2);
  });

  it('400 thì không gọi lại', async () => {
    const f = vi.fn(async () => problem(400, 'validation-failed'));
    expect(await createHttpTurnstile({ baseUrl: '', fetch: f as unknown as typeof fetch }).open(open)).toBe(false);
    expect(f).toHaveBeenCalledTimes(1);
  });

  it('mất kết nối → false, không ném', async () => {
    const f = async () => { throw new TypeError('Failed to fetch'); };
    expect(await createHttpTurnstile({ baseUrl: '', fetch: f as unknown as typeof fetch }).open(open)).toBe(false);
  });

  it('reject gửi reason và eventId (nếu có)', async () => {
    const f = vi.fn(async () => new Response(null, { status: 204 }));
    await createHttpTurnstile({ baseUrl: 'http://localhost:8081', fetch: f as unknown as typeof fetch }).reject({ gateId: 'BD-G01', reason: 'qr-malformed' });
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe('http://localhost:8081/gates/BD-G01/reject');
    expect(JSON.parse(init.body as string)).toEqual({ reason: 'qr-malformed' });
  });
});
