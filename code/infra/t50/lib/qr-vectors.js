// T50: mọi thứ lấy từ file test vector của hợp đồng (docs/api/test-vectors/qr-v1.json).
// Khóa trong file là TEST ONLY, công khai; chỉ dùng trên stack đo tải, không bao giờ cho demo.
import exec from 'k6/execution';
import { encodeQr, importSigningKey, nonceFromText } from './qr.js';

// open() chỉ gọi được lúc khởi tạo module; đường dẫn tính từ thư mục của file này.
export const QR_VECTORS = JSON.parse(open('../../../../docs/api/test-vectors/qr-v1.json'));

/** Phiên bản khóa test mà seed-loadtest.sql đăng ký public key ở core.signing_key. Hai nơi phải khớp. */
export const TEST_KEY_VERSION = 1;

/** Khóa ký mã cho các lượt quét giả. */
export const TEST_SIGNING_KEY = QR_VECTORS.keys.find((key) => key.keyVersion === TEST_KEY_VERSION);
if (!TEST_SIGNING_KEY || TEST_SIGNING_KEY.status !== 'ACTIVE') {
  throw new Error(`Test vector không có khóa ACTIVE keyVersion ${TEST_KEY_VERSION}; sửa TEST_KEY_VERSION và seed-loadtest.sql`);
}

/**
 * Mã hóa và ký lại các ca hợp lệ của test vector rồi so từng ký tự với `code` mong đợi.
 * Ed25519 ký tất định nên phải khớp tuyệt đối. Lệch, hoặc không ký được (ví dụ bản k6 không có Ed25519),
 * nghĩa là k6 sẽ gửi mã edge từ chối và mọi số đo sau đó vô nghĩa, nên dừng cả lượt chạy (exit 108).
 *
 * @returns {Promise<number>} số ca đã kiểm
 */
export async function assertQrMatchesVectors(vectors = QR_VECTORS) {
  const validCases = vectors.cases.filter((testCase) => testCase.expected.valid);
  let mismatches;
  try {
    mismatches = await mismatchedCases(validCases, vectors.keys);
  } catch (error) {
    exec.test.abort(`Không tự kiểm được bộ mã hóa QR: ${error}`);
  }
  if (validCases.length === 0 || mismatches.length > 0) {
    exec.test.abort(`Mã QR của k6 lệch test vector: ${mismatches.join(', ') || 'không có ca hợp lệ nào'}`);
  }
  return validCases.length;
}

async function mismatchedCases(validCases, keys) {
  const mismatches = [];
  for (const testCase of validCases) {
    const { employeeId, timeStep, keyVersion, nonce } = testCase.decoded;
    const signingKey = keys.find((key) => key.keyVersion === keyVersion);
    if (!signingKey) {
      throw new Error(`ca ${testCase.id} cần khóa keyVersion ${keyVersion} nhưng file không có`);
    }
    const privateKey = await importSigningKey(signingKey.privateKeyPkcs8Pem);
    const code = await encodeQr({ employeeId, timeStep, keyVersion, nonce: nonceFromText(nonce) }, privateKey);
    if (code !== testCase.code) mismatches.push(testCase.id);
  }
  return mismatches;
}
