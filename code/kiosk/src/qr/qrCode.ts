// Parse chuỗi mã QR v1 (bước 1 trong docs/api/qr-format.md §4). Không kiểm chữ ký ở đây.

import { decodeBase64UrlStrict, encodeBase64Url } from './base64url';

export const QR_VERSION_PREFIX = 'v1';
export const PAYLOAD_BYTES = 18;
export const SIGNATURE_BYTES = 64;

/** Các trường giải từ payload. Chưa qua bước chữ ký thì chưa được tin. */
export interface QrPayload {
  employeeId: number;
  timeStep: number;
  keyVersion: number;
  /** 8 byte nonce, dạng base64url như trong AttendanceEvent.nonce. */
  nonce: string;
}

export interface ParsedQrCode {
  payload: QrPayload;
  /** Byte ASCII của `"v1." + base64url(payload)` — dữ liệu được ký. */
  signedData: Uint8Array;
  signature: Uint8Array;
}

/** Trả `null` khi mã sai định dạng (`qr-malformed`). */
export function parseQrCode(code: string): ParsedQrCode | null {
  const parts = code.split('.');
  if (parts.length !== 3 || parts[0] !== QR_VERSION_PREFIX) return null;

  const payloadBytes = decodeBase64UrlStrict(parts[1]);
  const signature = decodeBase64UrlStrict(parts[2]);
  if (!payloadBytes || payloadBytes.length !== PAYLOAD_BYTES) return null;
  if (!signature || signature.length !== SIGNATURE_BYTES) return null;

  const view = new DataView(payloadBytes.buffer, payloadBytes.byteOffset, payloadBytes.byteLength);
  const payload: QrPayload = {
    employeeId: view.getUint32(0, false),
    timeStep: view.getUint32(4, false),
    keyVersion: view.getUint16(8, false),
    nonce: encodeBase64Url(payloadBytes.subarray(10, 18)),
  };

  // Chuỗi đã qua regex base64url nên toàn ASCII; TextEncoder cho ra đúng byte ASCII.
  const signedData = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
  return { payload, signedData, signature };
}
