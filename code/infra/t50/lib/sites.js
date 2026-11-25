// T50: hai nhà máy và kiosk dùng khi đo tải. Mỗi nhà máy 4 kiosk (4 cổng): giả định của T50,
// vì Mục 3 chưa có số cổng thật (docs/testing/t50-do-tai.md mục 4).
// BD-K01, BD-K02 có sẵn trong seed dev (db/dev/R__dev_seed.sql). Các kiosk còn lại do seed-loadtest.sql thêm,
// key theo mẫu t50-kiosk-key-<id>. Mọi key ở đây là giá trị thử công khai.

export const SITES = {
  BD: {
    id: 'BD',
    // Edge Bình Dương: service `backend` (core + edge) trong compose.
    baseUrl: __ENV.BD_URL || 'http://backend:8080',
    kiosks: [
      { id: 'BD-K01', gateId: 'BD-G01', apiKey: 'dev-kiosk-key-BD-K01' },
      { id: 'BD-K02', gateId: 'BD-G02', apiKey: 'dev-kiosk-key-BD-K02' },
      { id: 'BD-K03', gateId: 'BD-G03', apiKey: 't50-kiosk-key-BD-K03' },
      { id: 'BD-K04', gateId: 'BD-G04', apiKey: 't50-kiosk-key-BD-K04' },
    ],
  },
  LA: {
    id: 'LA',
    // Edge Long An: service `backend-edge2` (chỉ vai edge, DB riêng), chạy với --profile edge2.
    baseUrl: __ENV.LA_URL || 'http://backend-edge2:8080',
    kiosks: [
      { id: 'LA-K01', gateId: 'LA-G01', apiKey: 't50-kiosk-key-LA-K01' },
      { id: 'LA-K02', gateId: 'LA-G02', apiKey: 't50-kiosk-key-LA-K02' },
      { id: 'LA-K03', gateId: 'LA-G03', apiKey: 't50-kiosk-key-LA-K03' },
      { id: 'LA-K04', gateId: 'LA-G04', apiKey: 't50-kiosk-key-LA-K04' },
    ],
  },
};

/** Kiosk thứ `n` của nhà máy, xoay vòng để tải chia đều các cổng. */
export function kioskAt(site, n) {
  return site.kiosks[n % site.kiosks.length];
}
