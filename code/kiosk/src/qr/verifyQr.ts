// Xác minh mã QR v1 tại kiosk, bước 1–5 của docs/api/qr-format.md §4 (không gọi mạng).
// Bước 6 (POST /api/kiosk/scan-claims) và quy tắc fail-open nằm ở lớp gọi.

import { decodeBase64UrlStrict } from './base64url';
import { defaultVerify, type Ed25519Verifier } from './ed25519';
import { parseQrCode, type QrPayload } from './qrCode';

export const STEP_SECONDS = 30;
export const SKEW_STEPS = 1;

/** Khớp schema `PublicKey` trong docs/api/openapi.yaml. */
export interface PublicKeyEntry {
  keyVersion: number;
  alg: 'Ed25519';
  /** 32 byte, base64url không padding. */
  publicKey: string;
  notBefore: string;
  notAfter: string;
  status: 'ACTIVE' | 'RETIRED' | 'REVOKED';
}

/** Khớp schema `KeySet`. */
export interface KeySet {
  keys: PublicKeyEntry[];
}

/** Phần dùng tới của schema `Revocations`. */
export interface Revocations {
  revokedEmployeeIds: number[];
  revokedKeyVersions: number[];
}

/** Slug problem có thể sinh ở bước 1–5 (phần cuối của https://tmc.example/problems/<slug>). */
export type QrProblem = 'qr-malformed' | 'key-unknown' | 'signature-invalid' | 'qr-expired' | 'employee-revoked';

export type QrVerification =
  | { valid: true; payload: QrPayload }
  /** Lỗi bước 1: không có payload, kiosk chỉ gọi /reject, không tạo AttendanceEvent. */
  | { valid: false; problem: 'qr-malformed' }
  /** Lỗi bước 2–5: tạo AttendanceEvent DENIED. `employeeId` trong payload coi là chưa xác thực. */
  | { valid: false; problem: Exclude<QrProblem, 'qr-malformed'>; payload: QrPayload };

export interface VerifyQrContext {
  keySet: KeySet;
  revocations: Revocations;
  /** `floor(giờ kiosk / 30)`; xem `timeStepOf`. */
  nowStep: number;
  /** Mặc định WebCrypto, fallback @noble/ed25519. Test truyền vào để thử cả hai. */
  verify?: Ed25519Verifier;
}

export function timeStepOf(epochMillis: number): number {
  return Math.floor(epochMillis / 1000 / STEP_SECONDS);
}

/**
 * Bước 2: khóa dùng được khi status ∈ {ACTIVE, RETIRED}, không bị thu hồi và
 * notBefore ≤ timeStep × 30 s ≤ notAfter (giờ ký, không phải giờ quét).
 */
export function findUsableKey(payload: QrPayload, keySet: KeySet, revocations: Revocations): Uint8Array | null {
  if (revocations.revokedKeyVersions.includes(payload.keyVersion)) return null;
  const entry = keySet.keys.find((k) => k.keyVersion === payload.keyVersion);
  if (!entry || (entry.status !== 'ACTIVE' && entry.status !== 'RETIRED')) return null;

  const signedAt = payload.timeStep * STEP_SECONDS * 1000;
  const notBefore = Date.parse(entry.notBefore);
  const notAfter = Date.parse(entry.notAfter);
  if (Number.isNaN(notBefore) || Number.isNaN(notAfter)) return null;
  if (signedAt < notBefore || signedAt > notAfter) return null;

  const key = decodeBase64UrlStrict(entry.publicKey);
  return key && key.length === 32 ? key : null;
}

/** Chạy bước 1–5, dừng ở bước lỗi đầu tiên. */
export async function verifyQr(code: string, ctx: VerifyQrContext): Promise<QrVerification> {
  // 1. Parse
  const parsed = parseQrCode(code);
  if (!parsed) return { valid: false, problem: 'qr-malformed' };
  const { payload } = parsed;

  // 2. Tra khóa
  const publicKey = findUsableKey(payload, ctx.keySet, ctx.revocations);
  if (!publicKey) return { valid: false, problem: 'key-unknown', payload };

  // 3. Chữ ký — trước bước này payload chưa được xác thực.
  const verify = ctx.verify ?? defaultVerify;
  if (!(await verify(publicKey, parsed.signature, parsed.signedData))) {
    return { valid: false, problem: 'signature-invalid', payload };
  }

  // 4. Thời gian
  if (Math.abs(payload.timeStep - ctx.nowStep) > SKEW_STEPS) {
    return { valid: false, problem: 'qr-expired', payload };
  }

  // 5. Thu hồi nhân viên
  if (ctx.revocations.revokedEmployeeIds.includes(payload.employeeId)) {
    return { valid: false, problem: 'employee-revoked', payload };
  }

  return { valid: true, payload };
}
