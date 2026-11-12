import { IDBFactory } from 'fake-indexeddb';
import 'fake-indexeddb/auto';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { QrVerification } from '../qr';
import { openKioskDb, type KioskDb } from './db';
import { buildEvent } from './event';
import { NonceAlreadyUsedError, Outbox } from './outbox';
import { createHttpBatchSender, singleFlight, syncOutbox, type BatchSender } from './sync';
import { PROBLEM_BASE, type AttendanceEvent, type BatchResult } from './types';

const CODE = 'v1.AAGGygOQqHgAAbZW-2NKRf3T.jJsFG-qjfT1ONbZkr_CUFUNaNkjkpuCtUF6K6FOwUu1BZxeBFjWkxZf4WGb6ujG_g7Q9cFhpeJhrAmvbacMcDA';
const STEP = 59811960;

let seq = 0;
function event(overrides: Partial<AttendanceEvent> = {}): AttendanceEvent {
  seq++;
  return {
    eventId: `00000000-0000-4000-8000-${String(seq).padStart(12, '0')}`,
    gateId: 'BD-G01',
    employeeId: 100042,
    direction: 'IN',
    scannedAt: '2026-11-11T01:00:07.300Z',
    code: CODE,
    qrTimeStep: STEP,
    keyVersion: 1,
    nonce: `nonce-${seq}`,
    result: 'GRANTED',
    denyReason: null,
    recordedOffline: true,
    ...overrides,
  };
}

const ack = (r: Partial<BatchResult>): BatchResult => ({ accepted: [], duplicates: [], rejected: [], ...r });

let db: KioskDb;
let outbox: Outbox;

beforeEach(async () => {
  globalThis.indexedDB = new IDBFactory(); // DB mới cho mỗi test
  db = await openKioskDb();
  outbox = new Outbox(db, () => 1_000);
});
afterEach(() => db.close());

describe('Outbox.enqueue', () => {
  it('ghi bền và giữ thứ tự ghi', async () => {
    const events = [event(), event({ result: 'DENIED', denyReason: 'qr-expired' }), event()];
    for (const e of events) await outbox.enqueue(e);
    expect(await outbox.count()).toBe(3);
    expect((await outbox.peekBatch()).map((r) => r.eventId)).toEqual(events.map((e) => e.eventId));
  });

  it('còn sau khi mở lại DB (tải lại trang)', async () => {
    await outbox.enqueue(event());
    db.close();
    db = await openKioskDb();
    expect(await new Outbox(db).count()).toBe(1);
  });

  it('cùng kiosk không chấp nhận một mã hai lần, kể cả offline', async () => {
    const first = event({ nonce: 'same' });
    await outbox.enqueue(first);
    expect(await outbox.isNonceUsed(first)).toBe(true);
    await expect(outbox.enqueue(event({ nonce: 'same' }))).rejects.toBeInstanceOf(NonceAlreadyUsedError);
    expect(await outbox.count()).toBe(1); // lần thứ hai không ghi gì
  });

  it('sự kiện DENIED không ghi nonce và không bị chặn bởi nonce', async () => {
    const denied = event({ nonce: 'x', result: 'DENIED', denyReason: 'employee-revoked' });
    await outbox.enqueue(denied);
    expect(await outbox.isNonceUsed(denied)).toBe(false);
    await outbox.enqueue(event({ nonce: 'x' }));
    expect(await outbox.count()).toBe(2);
  });

  it('ghi hỏng (trùng eventId) thì ném lỗi và rollback cả nonce', async () => {
    const e = event();
    await outbox.enqueue(e);
    const dup = { ...e, nonce: 'other' };
    await expect(outbox.enqueue(dup)).rejects.toThrow();
    expect(await outbox.isNonceUsed(dup)).toBe(false);
    expect(await outbox.count()).toBe(1);
  });
});

describe('Outbox.acknowledge', () => {
  it('chỉ xóa accepted ∪ duplicates ∪ rejected, ghi log rejected', async () => {
    const [a, d, r, keep] = [event(), event(), event(), event()];
    for (const e of [a, d, r, keep]) await outbox.enqueue(e);

    const summary = await outbox.acknowledge(
      ack({
        accepted: [a.eventId],
        duplicates: [d.eventId],
        rejected: [{ eventId: r.eventId, type: `${PROBLEM_BASE}signature-invalid`, detail: 'sai' }],
      }),
    );

    expect(summary).toEqual({ removed: 3, rejected: 1 });
    expect((await outbox.peekBatch()).map((x) => x.eventId)).toEqual([keep.eventId]);
    const log = await outbox.rejectedLog();
    expect(log).toHaveLength(1);
    expect(log[0]).toMatchObject({ event: r, type: `${PROBLEM_BASE}signature-invalid`, rejectedAt: 1_000 });
  });

  it('bỏ qua eventId lạ', async () => {
    await outbox.enqueue(event());
    expect(await outbox.acknowledge(ack({ accepted: ['khong-co'] }))).toEqual({ removed: 0, rejected: 0 });
    expect(await outbox.count()).toBe(1);
  });
});

describe('Outbox.purgeNonces', () => {
  it('xóa nonce có timeStep < nowStep − 1, giữ phần còn hiệu lực', async () => {
    const old = event({ qrTimeStep: STEP - 2 });
    const prev = event({ qrTimeStep: STEP - 1 });
    const cur = event({ qrTimeStep: STEP });
    for (const e of [old, prev, cur]) await outbox.enqueue(e);

    expect(await outbox.purgeNonces(STEP)).toBe(1);
    expect(await outbox.isNonceUsed(old)).toBe(false);
    expect(await outbox.isNonceUsed(prev)).toBe(true);
    expect(await outbox.isNonceUsed(cur)).toBe(true);
  });
});

describe('syncOutbox', () => {
  const acceptAll: BatchSender = async (events) => ({ kind: 'ok', result: ack({ accepted: events.map((e) => e.eventId) }) });

  it('gửi theo lô ≤ 100 cho tới khi outbox về 0', async () => {
    for (let i = 0; i < 250; i++) await outbox.enqueue(event());
    const send = vi.fn(acceptAll);

    expect(await syncOutbox(outbox, send)).toEqual({ status: 'drained', sent: 250 });
    expect(send.mock.calls.map(([evs]) => evs.length)).toEqual([100, 100, 50]);
    expect(await outbox.count()).toBe(0);
  });

  it('lỗi cả lô thì giữ nguyên outbox, có mạng lại thì gửi hết', async () => {
    for (let i = 0; i < 3; i++) await outbox.enqueue(event());
    const offline: BatchSender = async () => ({ kind: 'retry', reason: 'network: TypeError' });

    expect(await syncOutbox(outbox, offline)).toMatchObject({ status: 'retry-later', sent: 0 });
    expect(await outbox.count()).toBe(3);

    expect(await syncOutbox(outbox, acceptAll)).toEqual({ status: 'drained', sent: 3 });
    expect(await outbox.count()).toBe(0);
  });

  it('kiosk bị thu hồi thì dừng và giữ outbox', async () => {
    await outbox.enqueue(event());
    expect(await syncOutbox(outbox, async () => ({ kind: 'kiosk-revoked' }))).toEqual({ status: 'kiosk-revoked', sent: 0 });
    expect(await outbox.count()).toBe(1);
  });

  it('lỗi 4xx của cả lô thì dừng ngay, giữ outbox, không gửi lại lô đó', async () => {
    for (let i = 0; i < 3; i++) await outbox.enqueue(event());
    const send = vi.fn<BatchSender>(async () => ({
      kind: 'fatal',
      status: 401,
      problemType: `${PROBLEM_BASE}kiosk-unauthenticated`,
    }));

    expect(await syncOutbox(outbox, send)).toEqual({
      status: 'fatal',
      sent: 0,
      httpStatus: 401,
      problemType: `${PROBLEM_BASE}kiosk-unauthenticated`,
      detail: undefined,
    });
    expect(send).toHaveBeenCalledTimes(1);
    expect(await outbox.count()).toBe(3);
  });

  it('ack rỗng thì dừng, không lặp vô hạn', async () => {
    await outbox.enqueue(event());
    const send = vi.fn<BatchSender>(async () => ({ kind: 'ok', result: ack({}) }));
    expect(await syncOutbox(outbox, send)).toMatchObject({ status: 'retry-later', reason: 'empty ack' });
    expect(send).toHaveBeenCalledTimes(1);
  });

  it('singleFlight chỉ chạy một lượt cùng lúc', async () => {
    let calls = 0;
    const run = singleFlight(async () => {
      calls++;
      await new Promise((r) => setTimeout(r, 5));
      return { status: 'drained', sent: 0 };
    });
    await Promise.all([run(), run(), run()]);
    expect(calls).toBe(1);
    await run();
    expect(calls).toBe(2);
  });
});

describe('createHttpBatchSender', () => {
  const json = (status: number, body: unknown) =>
    new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

  it('gửi đúng endpoint, header và body', async () => {
    const fetchMock = vi.fn(async () => json(200, ack({ accepted: ['a'] })));
    const send = createHttpBatchSender({ baseUrl: 'https://edge', kioskKey: 'k', fetch: fetchMock as typeof fetch });
    const e = event();

    expect(await send([e])).toEqual({ kind: 'ok', result: ack({ accepted: ['a'] }) });
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe('https://edge/api/kiosk/events:batch');
    expect(init.method).toBe('POST');
    expect(init.headers).toMatchObject({ 'X-Kiosk-Key': 'k', 'Content-Type': 'application/json' });
    expect(JSON.parse(init.body as string)).toEqual({ events: [e] });
  });

  it.each([
    ['403 kiosk-revoked', json(403, { type: `${PROBLEM_BASE}kiosk-revoked` }), 'kiosk-revoked'],
    ['403 khác', json(403, { type: `${PROBLEM_BASE}forbidden` }), 'fatal'],
    ['400 batch-too-large', json(400, { type: `${PROBLEM_BASE}batch-too-large` }), 'fatal'],
    ['400 validation-failed', json(400, { type: `${PROBLEM_BASE}validation-failed` }), 'fatal'],
    ['401', json(401, { type: `${PROBLEM_BASE}kiosk-unauthenticated` }), 'fatal'],
    ['400 không có body', new Response('', { status: 400 }), 'fatal'],
    ['408', new Response('', { status: 408 }), 'retry'],
    ['429', new Response('', { status: 429 }), 'retry'],
    ['503', new Response('', { status: 503 }), 'retry'],
    ['200 body không phải JSON', new Response('oops', { status: 200 }), 'retry'],
    ['200 thiếu rejected', json(200, { accepted: [], duplicates: [] }), 'retry'],
    ['200 accepted không phải mảng', json(200, { accepted: 'a', duplicates: [], rejected: [] }), 'retry'],
    ['200 rejected thiếu eventId', json(200, { accepted: [], duplicates: [], rejected: [{ type: 't' }] }), 'retry'],
  ])('%s', async (_n, response, kind) => {
    const send = createHttpBatchSender({ baseUrl: '', kioskKey: 'k', fetch: (async () => response) as typeof fetch });
    expect((await send([event()])).kind).toBe(kind);
  });

  it('400 trả kèm status, type và detail để UI báo lỗi', async () => {
    const response = json(400, { type: `${PROBLEM_BASE}validation-failed`, detail: 'events thiếu' });
    const send = createHttpBatchSender({ baseUrl: '', kioskKey: 'k', fetch: (async () => response) as typeof fetch });
    expect(await send([event()])).toEqual({
      kind: 'fatal',
      status: 400,
      problemType: `${PROBLEM_BASE}validation-failed`,
      detail: 'events thiếu',
    });
  });

  it('mất mạng thì retry', async () => {
    const send = createHttpBatchSender({
      baseUrl: '',
      kioskKey: 'k',
      fetch: (async () => {
        throw new TypeError('Failed to fetch');
      }) as typeof fetch,
    });
    expect(await send([event()])).toEqual({ kind: 'retry', reason: 'network: TypeError' });
  });
});

describe('buildEvent', () => {
  const payload = { employeeId: 100042, timeStep: STEP, keyVersion: 1, nonce: 'tlb7Y0pF_dM' };
  const ctx = { code: CODE, gateId: 'BD-G01', direction: 'IN' as const, recordedOffline: false, eventId: 'e1', scannedAt: new Date('2026-11-11T01:00:07.300Z') };

  it('GRANTED khi hợp lệ', () => {
    expect(buildEvent({ valid: true, payload }, ctx)).toEqual({
      eventId: 'e1', gateId: 'BD-G01', employeeId: 100042, direction: 'IN', scannedAt: '2026-11-11T01:00:07.300Z',
      code: CODE, qrTimeStep: STEP, keyVersion: 1, nonce: 'tlb7Y0pF_dM', result: 'GRANTED', denyReason: null, recordedOffline: false,
    });
  });

  it('DENIED với slug khi lỗi bước 2–5', () => {
    const v: QrVerification = { valid: false, problem: 'qr-expired', payload };
    expect(buildEvent(v, ctx)).toMatchObject({ result: 'DENIED', denyReason: 'qr-expired' });
  });

  it('DENIED code-already-used khi scan-claims trả 409', () => {
    expect(buildEvent({ valid: true, payload }, ctx, 'code-already-used')).toMatchObject({ result: 'DENIED', denyReason: 'code-already-used' });
  });

  it('không tạo sự kiện cho qr-malformed', () => {
    expect(buildEvent({ valid: false, problem: 'qr-malformed' }, ctx)).toBeNull();
  });

  it('tự sinh eventId UUID', () => {
    const { eventId: _omit, ...rest } = ctx;
    expect(buildEvent({ valid: true, payload }, rest)?.eventId).toMatch(/^[0-9a-f-]{36}$/);
  });
});
