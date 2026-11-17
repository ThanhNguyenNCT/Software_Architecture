// T48 (issue #50): kiểm thử mất kết nối tại từng điểm đứt phía kiosk. Kịch bản, kết quả và bằng chứng ghi
// ở docs/testing/t48-mat-ket-noi.md. Khác scan.test.ts / outbox.test.ts / runtime.test.ts (thử từng khối với
// sender/claimer giả): ở đây Outbox, syncOutbox, createHttpBatchSender, createHttpScanClaimer, createScanner
// và createKioskRuntime chạy thật, chỉ edge là giả (FakeEdge) để bật/tắt hoặc làm mất response đúng lúc cần.
// Bất biến kiểm ở mọi kịch bản: mỗi lượt quét được mở cổng có đúng một dòng ở edge (0 mất, 0 trùng) và
// outbox về 0 sau khi có mạng lại.

import { IDBFactory } from 'fake-indexeddb';
import 'fake-indexeddb/auto';
import { createPrivateKey, sign } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  createHttpBatchSender,
  openKioskDb,
  Outbox,
  syncOutbox,
  type AttendanceEvent,
  type BatchResult,
  type KioskDb,
} from '../outbox';
import { encodeBase64Url, timeStepOf, type KeySet, type Revocations } from '../qr';
import { createHttpScanClaimer } from './claim';
import type { RefreshResult, UsableConfig } from './config';
import { createKioskRuntime } from './runtime';
import { createScanner } from './scanner';
import type { OpenGateRequest, TurnstileGateway } from './turnstile';

// ---- khóa test và mã QR ký cho bước hiện tại (TEST ONLY, docs/api/test-vectors/qr-v1.json) ----
interface VectorKey {
  keyVersion: number;
  alg: 'Ed25519';
  status: 'ACTIVE' | 'RETIRED' | 'REVOKED';
  notBefore: string;
  notAfter: string;
  publicKey: string;
  privateKeyPkcs8Pem: string;
}
const vectors: { now: { instant: string }; keys: VectorKey[]; revocations: Revocations } = JSON.parse(
  readFileSync(fileURLToPath(new URL('../../../../docs/api/test-vectors/qr-v1.json', import.meta.url)), 'utf8'),
);
const keySet: KeySet = {
  keys: vectors.keys.map(({ keyVersion, alg, publicKey, notBefore, notAfter, status }) => ({ keyVersion, alg, publicKey, notBefore, notAfter, status })),
};
const revocations: Revocations = { revokedEmployeeIds: vectors.revocations.revokedEmployeeIds, revokedKeyVersions: vectors.revocations.revokedKeyVersions };
const activeKey = vectors.keys.find((k) => k.status === 'ACTIVE')!;
const privateKey = createPrivateKey(activeKey.privateKeyPkcs8Pem);
const NOW = Date.parse(vectors.now.instant) + 7_000;
// Hai test 250 và 320 lượt quét chạy 1–2 s, có thể vượt timeout mặc định 5 s khi máy đang bận (review PR #99).
const LONG_TEST_TIMEOUT_MS = 30_000;

let nonceSeq = 0;
/** Mã QR v1 hợp lệ ở bước thời gian của NOW, mỗi lần gọi một nonce mới (như điện thoại A đổi mã). */
function freshCode(employeeId = 100042): string {
  const payload = new Uint8Array(18);
  const view = new DataView(payload.buffer);
  view.setUint32(0, employeeId);
  view.setUint32(4, timeStepOf(NOW));
  view.setUint16(8, activeKey.keyVersion);
  view.setBigUint64(10, BigInt(++nonceSeq));
  const head = `v1.${encodeBase64Url(payload)}`;
  return `${head}.${encodeBase64Url(new Uint8Array(sign(null, Buffer.from(head, 'ascii'), privateKey)))}`;
}

// ---- edge giả: lưu theo eventId như edge.edge_event (ON CONFLICT DO NOTHING) ----
type EdgeMode =
  /** Bình thường. */
  | 'up'
  /** `docker compose stop backend` hoặc tắt Wi-Fi: mọi request lỗi kết nối. */
  | 'down'
  /** Edge đã commit lô rồi đứt kết nối trước khi kiosk đọc được response. */
  | 'lose-response'
  /** Edge đã commit lô nhưng trả lời chậm hơn timeout của kiosk. */
  | 'timeout';

class FakeEdge {
  mode: EdgeMode = 'up';
  /** Chế độ cho từng lô sắp tới (lấy ra theo thứ tự), hết thì dùng `mode`. */
  readonly nextBatches: EdgeMode[] = [];
  /** eventId → sự kiện, mỗi eventId một dòng. */
  readonly stored = new Map<string, AttendanceEvent>();
  /** Tổng số sự kiện edge nhận được, kể cả bản gửi lại. */
  received = 0;
  readonly results: BatchResult[] = [];

  readonly fetch = (async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
    const url = String(input);
    if (url.endsWith('/api/kiosk/scan-claims')) {
      if (this.mode === 'down') throw new TypeError('Failed to fetch');
      return new Response(JSON.stringify({ kioskId: 'BD-K01', gateId: 'BD-G01', claimedAt: new Date(NOW).toISOString() }), { status: 201 });
    }
    if (!url.endsWith('/api/kiosk/events:batch')) throw new Error(`FakeEdge không có ${url}`);

    const mode = this.nextBatches.shift() ?? this.mode;
    if (mode === 'down') throw new TypeError('Failed to fetch');
    const result = this.ingest((JSON.parse(String(init!.body)) as { events: AttendanceEvent[] }).events);
    if (mode === 'lose-response') throw new TypeError('Failed to fetch');
    if (mode === 'timeout') {
      return new Promise<Response>((_resolve, reject) => {
        const signal = init!.signal!;
        if (signal.aborted) reject(signal.reason);
        else signal.addEventListener('abort', () => reject(signal.reason), { once: true });
      });
    }
    return new Response(JSON.stringify(result), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as typeof fetch;

  private ingest(events: AttendanceEvent[]): BatchResult {
    const result: BatchResult = { accepted: [], duplicates: [], rejected: [] };
    for (const e of events) {
      this.received++;
      if (this.stored.has(e.eventId)) result.duplicates.push(e.eventId);
      else {
        this.stored.set(e.eventId, e);
        result.accepted.push(e.eventId);
      }
    }
    this.results.push(result);
    return result;
  }
}

// ---- dựng kiosk như main.tsx sẽ ghép sau T41 ----
let db: KioskDb;
let outbox: Outbox;
let edge: FakeEdge;
let opened: OpenGateRequest[];

beforeEach(async () => {
  globalThis.indexedDB = new IDBFactory();
  db = await openKioskDb();
  outbox = new Outbox(db, () => NOW);
  edge = new FakeEdge();
  opened = [];
});
afterEach(() => {
  db.close();
  vi.restoreAllMocks();
});

/** Tải lại trang: đóng kết nối IndexedDB, mở lại cùng DB, tạo Outbox mới. Dữ liệu chỉ còn những gì đã commit. */
async function reloadPage() {
  db.close();
  db = await openKioskDb();
  outbox = new Outbox(db, () => NOW);
}

const turnstile = (): TurnstileGateway => ({
  open: async (req) => {
    opened.push(req);
    return true;
  },
  reject: async () => undefined,
});

const sender = () => createHttpBatchSender({ baseUrl: '', kioskKey: 'dev-kiosk-key-BD-K01', fetch: edge.fetch, timeoutMs: 50 });

function kiosk(onEnqueued?: () => void) {
  const usable: UsableConfig = { usable: true, keySet, revocations };
  let ids = 0;
  return createScanner({
    gateId: 'BD-G01',
    direction: 'IN',
    config: { usable: () => usable, markKioskRevoked: async () => undefined },
    outbox,
    claim: createHttpScanClaimer({ baseUrl: '', kioskKey: 'dev-kiosk-key-BD-K01', fetch: edge.fetch }),
    turnstile: turnstile(),
    onEnqueued,
    now: () => NOW,
    newEventId: () => `00000000-0000-4000-8000-${String(++ids).padStart(12, '0')}`,
  });
}

/** Mọi lượt quét đã mở cổng nằm ở edge đúng một lần, edge không có gì khác. */
function expectEveryOpenedGateAtEdgeOnce() {
  const openedIds = opened.map((o) => o.eventId);
  expect(new Set(openedIds).size).toBe(openedIds.length);
  expect([...edge.stored.keys()].sort()).toEqual([...openedIds].sort());
}

// ---------------------------------------------------------------------------
describe('T48 điểm đứt (a): quanh lúc ghi outbox IndexedDB', () => {
  it('đứt giữa giao dịch ghi outbox (đã ghi nonce, chưa ghi sự kiện) → rollback cả hai, không mở cổng, quét lại được', async () => {
    const code = freshCode();
    // Trang chết giữa giao dịch: lệnh add vào store outbox hỏng sau khi nonce đã được add trong cùng giao dịch.
    const realAdd = IDBObjectStore.prototype.add;
    const crash = vi.spyOn(IDBObjectStore.prototype, 'add').mockImplementation(function (this: IDBObjectStore, ...args) {
      if (this.name === 'outbox') throw new DOMException('trang bị đóng giữa giao dịch', 'AbortError');
      return realAdd.apply(this, args);
    });
    vi.spyOn(console, 'error').mockImplementation(() => undefined);

    expect(await kiosk()(code)).toEqual({ outcome: 'unavailable', reason: 'outbox-unavailable' });
    expect(opened).toHaveLength(0);

    crash.mockRestore();
    await reloadPage();
    expect(await outbox.count()).toBe(0);
    const [, payloadB64] = code.split('.');
    const payload = Buffer.from(payloadB64, 'base64url');
    // Nonce không bị "ghi dở": nếu còn, nhân viên sẽ bị từ chối code-already-used ở lần quét lại.
    expect(await outbox.isNonceUsed({ employeeId: payload.readUInt32BE(0), qrTimeStep: payload.readUInt32BE(4), nonce: payload.subarray(10).toString('base64url') })).toBe(false);

    expect(await kiosk()(code)).toMatchObject({ outcome: 'granted', gateOpened: true });
    expect(await syncOutbox(outbox, sender())).toEqual({ status: 'drained', sent: 1 });
    expectEveryOpenedGateAtEdgeOnce();
  });

  it('đứt sau khi ghi outbox, trước khi đồng bộ (edge tắt, rồi tải lại trang) → cổng vẫn mở, sự kiện còn, có mạng thì gửi đúng một lần', async () => {
    edge.mode = 'down';
    const scan = kiosk();
    for (let i = 0; i < 5; i++) {
      expect(await scan(freshCode(100042 + i))).toMatchObject({ outcome: 'granted', gateOpened: true, event: { recordedOffline: true } });
    }
    expect(await syncOutbox(outbox, sender())).toMatchObject({ status: 'retry-later', sent: 0, reason: 'network: TypeError' });
    expect(await outbox.count()).toBe(5);
    expect(edge.stored.size).toBe(0);

    await reloadPage();
    expect(await outbox.count()).toBe(5);

    edge.mode = 'up';
    expect(await syncOutbox(outbox, sender())).toEqual({ status: 'drained', sent: 5 });
    expect(await outbox.count()).toBe(0);
    expect(edge.received).toBe(5);
    expectEveryOpenedGateAtEdgeOnce();
  });
});

// ---------------------------------------------------------------------------
describe('T48 điểm đứt (b): edge đã ghi lô nhưng kiosk không nhận được ack', () => {
  it.each<[EdgeMode, string]>([
    ['lose-response', 'network: TypeError'],
    ['timeout', 'network: TimeoutError'],
  ])('%s → giữ lô, gửi lại thì edge trả duplicates, outbox rỗng, edge không có dòng trùng', async (mode, reason) => {
    const scan = kiosk();
    for (let i = 0; i < 3; i++) await scan(freshCode());

    edge.mode = mode;
    expect(await syncOutbox(outbox, sender())).toEqual({ status: 'retry-later', sent: 0, reason });
    expect(await outbox.count()).toBe(3); // không xóa khi chưa có ack
    expect(edge.stored.size).toBe(3); // nhưng edge đã ghi

    edge.mode = 'up';
    expect(await syncOutbox(outbox, sender())).toEqual({ status: 'drained', sent: 3 });
    expect(edge.results.at(-1)).toEqual({ accepted: [], duplicates: opened.map((o) => o.eventId), rejected: [] });
    expect(await outbox.count()).toBe(0);
    expect(edge.received).toBe(6);
    expectEveryOpenedGateAtEdgeOnce();
  });

  it('250 sự kiện, lô thứ hai mất ack → lô một đã xóa, lô hai gửi lại thành duplicates, cuối cùng đủ 250 dòng', async () => {
    const scan = kiosk();
    for (let i = 0; i < 250; i++) await scan(freshCode());

    edge.nextBatches.push('up', 'lose-response');
    expect(await syncOutbox(outbox, sender())).toEqual({ status: 'retry-later', sent: 100, reason: 'network: TypeError' });
    expect(await outbox.count()).toBe(150);
    expect(edge.stored.size).toBe(200);

    expect(await syncOutbox(outbox, sender())).toEqual({ status: 'drained', sent: 150 });
    expect(edge.results.slice(2).map((r) => [r.accepted.length, r.duplicates.length])).toEqual([[0, 100], [50, 0]]);
    expect(await outbox.count()).toBe(0);
    expect(edge.received).toBe(350);
    expectEveryOpenedGateAtEdgeOnce();
  }, LONG_TEST_TIMEOUT_MS);

  it('mạng chập chờn (lần lượt tắt, mất ack, timeout, bình thường) với 320 sự kiện → 0 mất, 0 trùng', async () => {
    const scan = kiosk();
    for (let i = 0; i < 320; i++) await scan(freshCode());

    const pattern: EdgeMode[] = ['down', 'lose-response', 'up', 'timeout', 'lose-response', 'up', 'down'];
    let attempts = 0;
    while ((await outbox.count()) > 0) {
      expect(++attempts).toBeLessThan(50);
      edge.nextBatches.push(pattern[attempts % pattern.length]);
      await syncOutbox(outbox, sender());
    }
    expect(edge.received).toBeGreaterThan(320); // có gửi lại thật
    expectEveryOpenedGateAtEdgeOnce();
  }, LONG_TEST_TIMEOUT_MS);
});

// ---------------------------------------------------------------------------
describe('T48 kịch bản demo: dừng edge giữa ca (docker compose stop backend) qua runtime', () => {
  it('edge tắt: cổng vẫn mở, outbox tăng, online = false; edge bật lại: timer đồng bộ tự gửi hết, 0 mất, 0 trùng', async () => {
    let usable: UsableConfig = { usable: true, keySet, revocations };
    const rt = createKioskRuntime({
      config: {
        refresh: async (): Promise<RefreshResult> => (edge.mode === 'down' ? 'failed' : 'refreshed'),
        usable: () => usable,
        markKioskRevoked: async () => {
          usable = { usable: false, reason: 'kiosk-revoked' };
        },
      },
      outbox,
      sync: () => syncOutbox(outbox, sender()),
      now: () => NOW,
      syncIntervalMs: 20,
      refreshIntervalMs: 60_000,
    });
    const scan = kiosk(() => void rt.requestSync());
    await rt.start();

    // Trước khi dừng: quét online, đồng bộ ngay sau mỗi lượt.
    for (let i = 0; i < 2; i++) expect(await scan(freshCode())).toMatchObject({ outcome: 'granted', event: { recordedOffline: false } });
    await vi.waitFor(() => expect(edge.stored.size).toBe(2));

    // docker compose stop backend
    edge.mode = 'down';
    for (let i = 0; i < 10; i++) {
      expect(await scan(freshCode())).toMatchObject({ outcome: 'granted', gateOpened: true, event: { recordedOffline: true } });
    }
    await vi.waitFor(() => expect(rt.status()).toMatchObject({ online: false, outboxSize: 10 }));
    expect(edge.stored.size).toBe(2);

    // docker compose start backend: không cần thao tác gì, timer đồng bộ tự gửi.
    edge.mode = 'up';
    await vi.waitFor(() => expect(rt.status()).toMatchObject({ online: true, outboxSize: 0, syncError: null }));
    rt.stop();

    expect(opened).toHaveLength(12);
    expectEveryOpenedGateAtEdgeOnce();
    expect([...edge.stored.values()].filter((e) => e.recordedOffline)).toHaveLength(10);
  });
});
