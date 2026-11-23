// T50: mọi thứ lấy từ file test vector của hợp đồng (docs/api/test-vectors/qr-v1.json).
// Khóa trong file là TEST ONLY, công khai; chỉ dùng trên stack đo tải, không bao giờ cho demo.
import exec from 'k6/execution';
import { encodeQr, importSigningKey, nonceFromText } from './qr.js';

// open() chỉ gọi được lúc khởi tạo module; đường dẫn tính từ thư mục của file này.
export const QR_VECTORS = JSON.parse(open('../../../../docs/api/test-vectors/qr-v1.json'));

/** Khóa ACTIVE (keyVersion 1) mà seed-loadtest.sql đăng ký public key ở core. */
export const ACTIVE_TEST_KEY = QR_VECTORS.keys.find((key) => key.status === 'ACTIVE');

/**
 * Mã hóa và ký lại các ca hợp lệ của test vector rồi so từng ký tự với `code` mong đợi.
 * Ed25519 ký tất định nên phải khớp tuyệt đối. Lệch nghĩa là k6 sẽ gửi mã edge từ chối
 * (signature-invalid) và mọi số đo sau đó vô nghĩa, nên dừng cả lượt chạy.
 *
 * @returns {Promise<number>} số ca đã kiểm
 */
export async function assertQrMatchesVectors(vectors = QR_VECTORS) {
  const validCases = vectors.cases.filter((testCase) => testCase.expected.valid);
  const mismatches = [];
  for (const testCase of validCases) {
    const { employeeId, timeStep, keyVersion, nonce } = testCase.decoded;
    const signingKey = vectors.keys.find((key) => key.keyVersion === keyVersion);
    if (!signingKey) {
      throw new Error(`Test vector ${testCase.id}: không có khóa keyVersion ${keyVersion}`);
    }
    const privateKey = await importSigningKey(signingKey.privateKeyPkcs8Pem);
    const code = await encodeQr({ employeeId, timeStep, keyVersion, nonce: nonceFromText(nonce) }, privateKey);
    if (code !== testCase.code) mismatches.push(testCase.id);
  }
  if (validCases.length === 0 || mismatches.length > 0) {
    exec.test.abort(`Mã QR của k6 lệch test vector: ${mismatches.join(', ') || 'không có ca hợp lệ nào'}`);
  }
  return validCases.length;
}
