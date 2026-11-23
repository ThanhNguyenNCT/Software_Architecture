// T50: tạo mã QR v1 trong k6, đúng docs/api/qr-format.md:
//   v1.<base64url(payload)>.<base64url(chữ ký)>, base64url không padding;
//   payload 18 byte big-endian: employeeId u32 | timeStep u32 | keyVersion u16 | nonce 8 byte;
//   chữ ký Ed25519 trên các byte ASCII của "v1." + base64url(payload).
// Module này không gọi mạng; đúng sai được kiểm bằng test vector (qr-vectors.js).
import encoding from 'k6/encoding';

/** Độ dài một bước thời gian của mã, tính bằng giây (qr-format.md mục 2). */
export const QR_STEP_SECONDS = 30;

// Bố cục payload (qr-format.md mục 2): vị trí byte của từng trường.
const PAYLOAD_BYTES = 18;
const EMPLOYEE_ID_OFFSET = 0;
const TIME_STEP_OFFSET = 4;
const KEY_VERSION_OFFSET = 8;
const NONCE_OFFSET = 10;
const NONCE_BYTES = 8;

/** `timeStep` của thời điểm `epochMs`: floor(unixSeconds / 30). */
export function timeStepAt(epochMs) {
  return Math.floor(epochMs / 1000 / QR_STEP_SECONDS);
}

/** Nonce 8 byte ngẫu nhiên (CSPRNG), để mỗi mã là duy nhất. */
export function randomNonce() {
  return crypto.getRandomValues(new Uint8Array(NONCE_BYTES));
}

/** Nonce dạng chuỗi như trường `nonce` của AttendanceEvent (base64url không padding). */
export function nonceToText(nonce) {
  return encoding.b64encode(Uint8Array.from(nonce).buffer, 'rawurl'); // chép ra để không mã hóa thừa byte của buffer gốc
}

/** Ngược của nonceToText: chuỗi base64url không padding → 8 byte. */
export function nonceFromText(text) {
  return new Uint8Array(encoding.b64decode(text, 'rawurl'));
}

/** Nhập khóa riêng Ed25519 từ PEM PKCS#8 (dạng trong test vector). */
export async function importSigningKey(pkcs8Pem) {
  const base64Body = pkcs8Pem.replace(/-----[A-Z ]+-----/g, '').replace(/\s+/g, '');
  return crypto.subtle.importKey('pkcs8', encoding.b64decode(base64Body, 'std'), 'Ed25519', false, ['sign']);
}

/**
 * Tạo và ký một mã QR v1.
 *
 * @param {{employeeId: number, timeStep: number, keyVersion: number, nonce: Uint8Array}} fields
 * @param {CryptoKey} privateKey khóa Ed25519 có quyền `sign`
 * @returns {Promise<string>} chuỗi mã, ví dụ `v1.AAGGygOQ….jJsFG-qj…`
 */
export async function encodeQr({ employeeId, timeStep, keyVersion, nonce }, privateKey) {
  if (nonce.length !== NONCE_BYTES) {
    throw new RangeError(`nonce phải đúng ${NONCE_BYTES} byte, nhận ${nonce.length}`);
  }
  const payload = new Uint8Array(PAYLOAD_BYTES);
  const view = new DataView(payload.buffer);
  view.setUint32(EMPLOYEE_ID_OFFSET, employeeId); // DataView mặc định big-endian
  view.setUint32(TIME_STEP_OFFSET, timeStep);
  view.setUint16(KEY_VERSION_OFFSET, keyVersion);
  payload.set(nonce, NONCE_OFFSET);

  const signedPart = `v1.${encoding.b64encode(payload.buffer, 'rawurl')}`;
  const signature = await crypto.subtle.sign('Ed25519', privateKey, new TextEncoder().encode(signedPart));
  return `${signedPart}.${encoding.b64encode(signature, 'rawurl')}`;
}
