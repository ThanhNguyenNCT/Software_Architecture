// T50: kiểm bộ mã hóa QR v1 của k6 bằng test vector, không cần stack chạy (không gọi mạng).
//   ./run.sh selftest
// Đạt: log "Mã QR khớp test vector: 5/5", exit 0. Lệch hoặc không ký được (k6 < 2.4): k6 dừng với exit 108.
import { assertQrMatchesVectors } from './lib/qr-vectors.js';

export const options = { vus: 1, iterations: 1 };

export default async function () {
  const checked = await assertQrMatchesVectors();
  console.log(`Mã QR khớp test vector: ${checked}/${checked}`);
}
