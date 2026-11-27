import { IDBFactory } from 'fake-indexeddb';
import 'fake-indexeddb/auto';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { openKioskDb, Outbox, type KioskDb } from '../outbox';
import { timeStepOf, verifyQr, type KeySet, type Revocations } from '../qr';
import type { ClaimOutcome } from './claim';
import { createScanner } from './scanner';
import type { UsableConfig } from './config';
import type { TurnstileGateway } from './turnstile';

interface Vectors {
  now: { instant: string };
  keys: KeySet['keys'];
  revocations: Revocations;
  cases: { id: string; code: string }[];
}
const vectors: Vectors = JSON.parse(
  readFileSync(fileURLToPath(new URL('../../../../docs/api/test-vectors/qr-v1.json', import.meta.url)), 'utf8'),
);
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
const NOW = Date.parse(vectors.now.instant) + 7_000;

let db: KioskDb;
let outbox: Outbox;
beforeEach(async () => {
  globalThis.indexedDB = new IDBFactory();
  db = await openKioskDb();
  outbox = new Outbox(db, () => NOW);
});
afterEach(() => db.close());

describe('employee repeat guard (35 seconds)', () => {
  it('blocks a fresh QR for the same employee within 35 seconds after GRANTED', async () => {
    const currentCode = codeOf('valid-current-step');
    const freshStepCode = codeOf('valid-previous-step');
    const current = await verifyQr(currentCode, {
      keySet, revocations, nowStep: timeStepOf(NOW),
    });
    const freshStep = await verifyQr(freshStepCode, {
      keySet, revocations, nowStep: timeStepOf(NOW),
    });
    expect(current.valid).toBe(true);
    expect(freshStep.valid).toBe(true);
    if (!current.valid || !freshStep.valid) return;
    expect(freshStep.payload.employeeId).toBe(current.payload.employeeId);

    let now = NOW;
    let ids = 0;
    const usable: UsableConfig = { usable: true, keySet, revocations };
    const claim = vi.fn(async (): Promise<ClaimOutcome> => ({ kind: 'claimed' }));
    const turnstile = {
      open: vi.fn<TurnstileGateway['open']>(async () => true),
      reject: vi.fn<TurnstileGateway['reject']>(async () => undefined),
    };
    const scan = createScanner({
      gateId: 'BD-G01',
      direction: 'IN',
      config: { usable: () => usable, markKioskRevoked: async () => undefined },
      outbox,
      claim,
      turnstile,
      now: () => now,
      newEventId: () => `repeat-${++ids}`,
      employeeRepeatGuardMs: 35_000,
    });

    expect(await scan(currentCode)).toMatchObject({ outcome: 'granted' });
    now += 5_000;
    expect(await scan(freshStepCode)).toMatchObject({
      outcome: 'denied',
      reason: 'code-already-used',
      event: { result: 'DENIED', denyReason: 'code-already-used' },
    });
    expect(claim).toHaveBeenCalledOnce();
    expect(turnstile.open).toHaveBeenCalledOnce();
  });
});
