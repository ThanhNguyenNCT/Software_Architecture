// T49 — kiểm thử bảo mật QR ở lớp kiosk (bằng chứng cho Issue 2 "lộ QR").
// Bảng ca kiểm thử: docs/testing/t49-bao-mat-qr.md. File này chỉ thêm các ca chưa có trong
// verifyQr.test.ts / scan.test.ts / outbox.test.ts; mỗi ca ghi mã K-xx tương ứng trong bảng.

import { IDBFactory } from 'fake-indexeddb';
import 'fake-indexeddb/auto';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { openKioskDb, Outbox, type KioskDb } from '../outbox';
import {
  decodeBase64UrlStrict,
  defaultVerify,
  encodeBase64Url,
  nobleVerify,
  timeStepOf,
  verifyQr,
  webCryptoVerify,
  type Ed25519Verifier,
  type KeySet,
  type Revocations,
} from '../qr';
import type { ClaimOutcome } from './claim';
import { createScanner } from './scanner';
import type { TurnstileGateway } from './turnstile';

interface Vectors {
  now: { instant: string; timeStep: number };
  keys: KeySet['keys'];
  revocations: Revocations;
  cases: { id: string; code: string }[];
}
const vectors: Vectors = JSON.parse(
  readFileSync(fileURLToPath(new URL('../../../../docs/api/test-vectors/qr-v1.json', import.meta.url)), 'utf8'),
);
// Kiosk chỉ nhận public key: bỏ seed/PKCS#8 của file vector.
const keySet: KeySet = {
  keys: vectors.keys.map(({ keyVersion, alg, publicKey, notBefore, notAfter, status }) => ({
    keyVersion, alg, publicKey, notBefore, notAfter, status,
  })),
};
const revocations: Revocations = {
  revokedEmployeeIds: vectors.revocations.revokedEmployeeIds,
  revokedKeyVersions: vectors.revocations.revokedKeyVersions,
};
const codeOf = (id: string) => vectors.cases.find((c) => c.id === id)!.code;
const VALID = codeOf('valid-current-step');
const STEP = vectors.now.timeStep;
const NOW = Date.parse(vectors.now.instant) + 7_000;

const verifiers: [string, Ed25519Verifier][] = [
  ['default', defaultVerify],
  ['webcrypto', webCryptoVerify],
  ['noble', nobleVerify],
];

/** Lật một bit của byte thứ `index` trong chữ ký, rồi mã hóa lại base64url chuẩn tắc (vẫn qua bước 1). */
function flipSignatureByte(code: string, index: number): string {
  const [prefix, payload, sig] = code.split('.');
  const bytes = decodeBase64UrlStrict(sig)!;
  bytes[index] ^= 0x01;
  return `${prefix}.${payload}.${encodeBase64Url(bytes)}`;
}

// ---------------------------------------------------------------------------
describe('T49 xác minh tại kiosk (không mạng)', () => {
  describe.each(verifiers)('verifier %s', (_name, verify) => {
    // K-03: chữ ký giả bằng cách sửa chữ ký (khác vector tampered-payload là sửa payload).
    it.each([0, 31, 32, 63])('K-03 lật bit ở byte %i của chữ ký → signature-invalid', async (index) => {
      const forged = flipSignatureByte(VALID, index);
      expect(forged).not.toBe(VALID);
      const r = await verifyQr(forged, { keySet, revocations, nowStep: STEP, verify });
      expect(r).toMatchObject({ valid: false, problem: 'signature-invalid' });
    });
  });

  // K-01: biên cửa sổ ±1 bước. Cùng một mã, đồng hồ kiosk ở t−2 … t+2.
  it.each([
    [-2, false],
    [-1, true],
    [0, true],
    [1, true],
    [2, false],
  ])('K-01 đồng hồ kiosk lệch %i bước so với timeStep của mã → hợp lệ = %s', async (delta, valid) => {
    const r = await verifyQr(VALID, { keySet, revocations, nowStep: STEP + delta });
    expect(r.valid).toBe(valid);
    if (!valid) expect(r).toMatchObject({ problem: 'qr-expired' });
  });

  // K-05: core thu hồi keyVersion 1; kiosk đã nhận revocations mới nhưng keyset cache vẫn ghi ACTIVE.
  it('K-05 keyVersion nằm trong revokedKeyVersions (keyset còn ghi ACTIVE) → key-unknown', async () => {
    const r = await verifyQr(VALID, {
      keySet,
      revocations: { ...revocations, revokedKeyVersions: [...revocations.revokedKeyVersions, 1] },
      nowStep: STEP,
    });
    expect(r).toMatchObject({ valid: false, problem: 'key-unknown' });
  });

  // K-05: xoay khóa xong, keyset mới không còn keyVersion 1.
  it('K-05 keyset mới không còn keyVersion của mã → key-unknown', async () => {
    const rotated: KeySet = { keys: keySet.keys.filter((k) => k.keyVersion !== 1) };
    const r = await verifyQr(VALID, { keySet: rotated, revocations, nowStep: STEP });
    expect(r).toMatchObject({ valid: false, problem: 'key-unknown' });
  });
});

// ---------------------------------------------------------------------------
describe('T49 luồng quét tại kiosk', () => {
  const dbs: KioskDb[] = [];
  let ids = 0;

  beforeEach(() => {
    globalThis.indexedDB = new IDBFactory();
  });
  afterEach(() => {
    while (dbs.length) dbs.pop()!.close();
  });

  async function open(name?: string) {
    const db = await openKioskDb(name);
    dbs.push(db);
    return db;
  }

  /** Một kiosk: DB riêng, edge trả `claim` (mặc định offline do timeout), cổng luôn mở được. */
  function kiosk(db: KioskDb, now: () => number, claim: ClaimOutcome = { kind: 'offline', reason: 'timeout' }) {
    const outbox = new Outbox(db, now);
    const turnstile = {
      open: vi.fn<TurnstileGateway['open']>(async () => true),
      reject: vi.fn<TurnstileGateway['reject']>(async () => undefined),
    };
    const claimFn = vi.fn(async () => claim);
    const scan = createScanner({
      gateId: 'BD-G01',
      direction: 'IN',
      config: { usable: () => ({ usable: true, keySet, revocations }), markKioskRevoked: async () => undefined },
      outbox,
      claim: claimFn,
      turnstile,
      now,
      newEventId: () => `00000000-0000-4000-8000-${String(++ids).padStart(12, '0')}`,
    });
    return { scan, outbox, turnstile, claimFn };
  }

  // K-02: kẻ chụp được mã đưa lại vào cùng kiosk sau khi kiosk tải lại trang, vẫn đang offline.
  it('K-02 offline: mã chụp lại bị từ chối ở cùng kiosk kể cả sau khi tải lại trang', async () => {
    const first = kiosk(await open(), () => NOW);
    expect(await first.scan(VALID)).toMatchObject({ outcome: 'granted', event: { recordedOffline: true } });
    dbs.pop()!.close(); // tải lại trang: đóng DB, mở lại từ IndexedDB

    const reloaded = kiosk(await open(), () => NOW + 20_000);
    const r = await reloaded.scan(VALID);
    expect(r).toMatchObject({ outcome: 'denied', reason: 'code-already-used', event: { result: 'DENIED' } });
    expect(reloaded.turnstile.open).not.toHaveBeenCalled();
    expect(reloaded.claimFn).not.toHaveBeenCalled(); // chặn ở cache nonce, trước bước 6
  });

  // K-02: dọn cache nonce không mở lại cửa sổ dùng lại, vì mã đã quá ±1 bước.
  it('K-02 offline: sau khi dọn cache nonce, mã cũ vẫn bị từ chối (qr-expired)', async () => {
    let clock = NOW;
    const k = kiosk(await open(), () => clock);
    await k.scan(VALID);
    clock = NOW + 2 * 30_000;
    expect(await k.outbox.purgeNonces(timeStepOf(clock))).toBe(1);

    expect(await k.scan(VALID)).toMatchObject({ outcome: 'denied', reason: 'qr-expired' });
    expect(k.turnstile.open).toHaveBeenCalledTimes(1);
  });

  // K-04 / rủi ro còn lại R1: hai kiosk cùng mất LAN, mỗi kiosk có cache nonce riêng nên đều mở cổng.
  // Đây là hành vi đã chấp nhận trong qr-format.md; core phát hiện khi đồng bộ
  // (TmcApplicationTests.sameCodeGrantedAtTwoKiosksIsAudited).
  it('K-04 hai kiosk cùng offline: cùng mã mở được cả hai cổng, hai sự kiện mang cùng nonce để core đối chiếu', async () => {
    const a = kiosk(await open('kiosk-a'), () => NOW);
    const b = kiosk(await open('kiosk-b'), () => NOW + 40_000); // vẫn trong ±1 bước

    const ra = await a.scan(VALID);
    const rb = await b.scan(VALID);
    expect(ra).toMatchObject({ outcome: 'granted', event: { recordedOffline: true } });
    expect(rb).toMatchObject({ outcome: 'granted', event: { recordedOffline: true } });
    const ea = (ra as { event: { employeeId: number; qrTimeStep: number; nonce: string; eventId: string } }).event;
    const eb = (rb as { event: { employeeId: number; qrTimeStep: number; nonce: string; eventId: string } }).event;
    expect([eb.employeeId, eb.qrTimeStep, eb.nonce]).toEqual([ea.employeeId, ea.qrTimeStep, ea.nonce]);
    expect(eb.eventId).not.toBe(ea.eventId);
  });

  // K-04: kiosk thứ hai còn LAN, edge trả 409 → không mở cổng (kiosk thứ nhất đã claim).
  it('K-04 kiosk thứ hai online nhận 409 code-already-used → không mở cổng', async () => {
    const a = kiosk(await open('kiosk-a'), () => NOW, { kind: 'claimed' });
    const b = kiosk(await open('kiosk-b'), () => NOW + 5_000, { kind: 'denied', status: 409, problem: 'code-already-used' });
    expect(await a.scan(VALID)).toMatchObject({ outcome: 'granted', event: { recordedOffline: false } });
    expect(await b.scan(VALID)).toMatchObject({ outcome: 'denied', reason: 'code-already-used' });
    expect(b.turnstile.open).not.toHaveBeenCalled();
  });
});
