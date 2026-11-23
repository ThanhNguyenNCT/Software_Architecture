// T50: phát mã QR mới cho một lượt quét, ký bằng khóa TEST ONLY keyVersion 1 của test vector.
// Mỗi VU của k6 có runtime JS riêng nên khóa được nhập một lần cho mỗi VU rồi dùng lại.
import { encodeQr, importSigningKey, nonceToText, randomNonce, timeStepAt } from './qr.js';
import { ACTIVE_TEST_KEY } from './qr-vectors.js';

let privateKeyOfThisVu;

/**
 * Mã QR như điện thoại nhân viên hiển thị lúc `epochMs`.
 *
 * @returns {Promise<{code: string, timeStep: number, keyVersion: number, nonce: string}>}
 */
export async function issueTestQr(employeeId, epochMs) {
  if (!privateKeyOfThisVu) {
    privateKeyOfThisVu = await importSigningKey(ACTIVE_TEST_KEY.privateKeyPkcs8Pem);
  }
  const fields = {
    employeeId,
    timeStep: timeStepAt(epochMs),
    keyVersion: ACTIVE_TEST_KEY.keyVersion,
    nonce: randomNonce(),
  };
  const code = await encodeQr(fields, privateKeyOfThisVu);
  return { code, timeStep: fields.timeStep, keyVersion: fields.keyVersion, nonce: nonceToText(fields.nonce) };
}
