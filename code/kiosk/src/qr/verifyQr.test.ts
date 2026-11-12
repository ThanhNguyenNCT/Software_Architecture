import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { decodeBase64UrlStrict, encodeBase64Url } from './base64url';
import { defaultVerify, nobleVerify, webCryptoVerify, type Ed25519Verifier } from './ed25519';
import { parseQrCode } from './qrCode';
import { timeStepOf, verifyQr, type KeySet, type Revocations } from './verifyQr';

// Nguồn sự thật dùng chung với JUnit ở backend. Không chép vector vào đây.
interface VectorCase {
  id: string;
  code: string;
  nowTimeStep: number;
  decoded: { employeeId: number; timeStep: number; keyVersion: number; nonce: string } | null;
  expected: { valid: boolean; problem: string | null };
}
interface VectorFile {
  now: { instant: string; timeStep: number };
  keys: KeySet['keys'];
  revocations: Revocations;
  cases: VectorCase[];
}

const vectorPath = fileURLToPath(new URL('../../../../docs/api/test-vectors/qr-v1.json', import.meta.url));
const vectors: VectorFile = JSON.parse(readFileSync(vectorPath, 'utf8'));
// Kiosk chỉ nhận public key; bỏ seed/PKCS#8 khỏi keyset cho đúng thực tế.
const keySet: KeySet = {
  keys: vectors.keys.map(({ keyVersion, alg, publicKey, notBefore, notAfter, status }) => ({
    keyVersion, alg, publicKey, notBefore, notAfter, status,
  })),
};

const verifiers: [string, Ed25519Verifier][] = [
  ['default', defaultVerify],
  ['webcrypto', webCryptoVerify],
  ['noble', nobleVerify],
];

describe('qr-v1 test vectors', () => {
  it('có đủ vector', () => {
    expect(vectors.cases.length).toBeGreaterThanOrEqual(22);
  });

  describe.each(verifiers)('verifier %s', (_name, verify) => {
    it.each(vectors.cases.map((c) => [c.id, c] as const))('%s', async (_id, c) => {
      const result = await verifyQr(c.code, {
        keySet,
        revocations: vectors.revocations,
        nowStep: c.nowTimeStep,
        verify,
      });

      expect(result.valid).toBe(c.expected.valid);
      expect(result.valid ? null : result.problem).toBe(c.expected.problem);
    });
  });

  it.each(vectors.cases.filter((c) => c.decoded).map((c) => [c.id, c] as const))(
    'giải payload đúng: %s',
    (_id, c) => {
      expect(parseQrCode(c.code)?.payload).toEqual(c.decoded);
    },
  );

  it.each(vectors.cases.filter((c) => !c.decoded).map((c) => [c.id, c] as const))(
    'không parse được: %s',
    (_id, c) => {
      expect(parseQrCode(c.code)).toBeNull();
    },
  );

  it('lỗi bước 2–5 vẫn trả payload để ghi sự kiện DENIED', async () => {
    const c = vectors.cases.find((x) => x.id === 'employee-revoked')!;
    const result = await verifyQr(c.code, { keySet, revocations: vectors.revocations, nowStep: c.nowTimeStep });
    expect(result).toEqual({ valid: false, problem: 'employee-revoked', payload: c.decoded });
  });
});

describe('timeStepOf', () => {
  it('khớp now trong vector', () => {
    expect(timeStepOf(Date.parse(vectors.now.instant))).toBe(vectors.now.timeStep);
  });
});

describe('base64url', () => {
  it('mã hóa và giải lại mọi độ dài 0..20', () => {
    for (let n = 0; n <= 20; n++) {
      const bytes = Uint8Array.from({ length: n }, (_, i) => (i * 37 + n) & 0xff);
      expect(decodeBase64UrlStrict(encodeBase64Url(bytes))).toEqual(bytes);
    }
  });

  it.each([
    ['padding', 'AA=='],
    ['ký tự +', 'A+A'],
    ['ký tự /', 'A/A'],
    ['độ dài 4k+1', 'AAAAA'],
    ['bit đệm khác 0 (2 ký tự)', 'AB'],
    ['bit đệm khác 0 (3 ký tự)', 'AAB'],
  ])('từ chối %s', (_name, text) => {
    expect(decodeBase64UrlStrict(text)).toBeNull();
  });
});
