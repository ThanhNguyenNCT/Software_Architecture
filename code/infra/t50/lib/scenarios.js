// T50: bảng kịch bản S0–S4 (docs/testing/t50-do-tai.md mục 4) và cách đổi sang options của k6.
// Thêm kịch bản là thêm một dòng vào SCENARIOS, không phải sửa logic.
//
// Một "luồng quét" (scan stream) là một nhà máy quét `total` lượt rải đều trong `duration`. Lượt thứ i dùng
// employeeId = firstEmployeeId + i, nên mỗi kịch bản có dải riêng để count.sql đếm.
import { KIOSK_CLAIM_TIMEOUT_MS, MAX_BATCH_EVENTS } from './kiosk-client.js';
import { SITES } from './sites.js';

/** Đề bài: mỗi nhà máy khoảng 800 lượt quét trong 30 phút đổi ca (NFR-PER-01). */
const SHIFT_SCANS_PER_SITE = 800;
const SHIFT_WINDOW = '30m';
/** Giả định của T50 cho tải đỉnh: 800 lượt dồn vào 5 phút, gấp 6 lần trung bình. */
const PEAK_WINDOW = '5m';

export const SCENARIOS = {
  S0: {
    title: 'Chạy khói: kiểm stack, khóa ký, kiosk giả',
    scans: [scanStream('BD', 30, '1m', 500001), scanStream('LA', 30, '1m', 600001)],
  },
  S1: {
    title: 'Một nhà máy, 800 lượt trong 30 phút',
    scans: [scanStream('BD', SHIFT_SCANS_PER_SITE, SHIFT_WINDOW, 510001)],
  },
  S2: {
    title: 'Hai nhà máy đồng thời, 1.600 lượt trong 30 phút',
    scans: [
      scanStream('BD', SHIFT_SCANS_PER_SITE, SHIFT_WINDOW, 520001),
      scanStream('LA', SHIFT_SCANS_PER_SITE, SHIFT_WINDOW, 620001),
    ],
  },
  S3: {
    title: 'Tải đỉnh đổi ca: mỗi nhà máy 800 lượt trong 5 phút',
    scans: [
      scanStream('BD', SHIFT_SCANS_PER_SITE, PEAK_WINDOW, 530001),
      scanStream('LA', SHIFT_SCANS_PER_SITE, PEAK_WINDOW, 630001),
    ],
  },
  S4: {
    title: 'Kiosk xả outbox tồn trong lúc tải đỉnh',
    scans: [scanStream('BD', SHIFT_SCANS_PER_SITE, PEAK_WINDOW, 541001)],
    // 4 kiosk BD tồn tổng 800 sự kiện ghi trong 10 phút mất mạng; có mạng lại ở phút thứ 1 của tải đỉnh.
    backlog: { site: 'BD', events: 800, batchSize: MAX_BATCH_EVENTS, startTime: '1m', offlineMinutes: 10, firstEmployeeId: 540001 },
  },
};

// constant-arrival-rate tự thêm VU khi lượt quét chậm; 50 là trần an toàn cho tốc độ tối đa ~2,7 lượt/s/nhà máy.
const PRE_ALLOCATED_VUS = 5;
const MAX_VUS = 50;

export function scenarioNamed(name) {
  const scenario = SCENARIOS[name];
  if (!scenario) {
    throw new Error(`Không có kịch bản "${name}". Chọn một trong: ${Object.keys(SCENARIOS).join(', ')}`);
  }
  return scenario;
}

/** Luồng quét ứng với tên scenario k6 (do toK6Options đặt), ví dụ "scan-BD". */
export function scanStreamOf(scenario, k6ScenarioName) {
  return scenario.scans.find((stream) => k6ScenarioName === `scan-${stream.site}`);
}

/**
 * Options của k6 cho một kịch bản: mỗi luồng quét là một scenario constant-arrival-rate, backlog (nếu có) là
 * scenario shared-iterations, mỗi lượt gửi một lô. Ngưỡng theo docs/testing/t50-do-tai.md mục 2.
 */
export function toK6Options(name) {
  const scenario = scenarioNamed(name);
  const scenarios = {};
  const thresholds = {
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99'],
    dropped_iterations: ['count==0'],
  };

  for (const stream of scenario.scans) {
    scenarios[`scan-${stream.site}`] = {
      executor: 'constant-arrival-rate',
      exec: 'scan',
      rate: stream.total,
      timeUnit: stream.duration,
      duration: stream.duration,
      preAllocatedVUs: PRE_ALLOCATED_VUS,
      maxVUs: MAX_VUS,
    };
    thresholds[`http_req_duration{endpoint:scan-claims,site:${stream.site}}`] = [`p(95)<${KIOSK_CLAIM_TIMEOUT_MS}`];
    // Mảng rỗng: không chấm đạt/trượt, chỉ để k6 đưa chỉ số con này vào bản tóm tắt.
    thresholds[`http_req_duration{endpoint:events-batch,site:${stream.site},phase:live}`] = [];
    thresholds[`scan_claims_over_kiosk_timeout{site:${stream.site}}`] = [];
  }

  if (scenario.backlog) {
    const { site, events, batchSize, startTime } = scenario.backlog;
    scenarios.backlog = {
      executor: 'shared-iterations',
      exec: 'flushBacklog',
      vus: SITES[site].kiosks.length, // mọi kiosk của nhà máy xả cùng lúc, mỗi VU gửi lô tuần tự
      iterations: events / batchSize,
      startTime,
    };
    thresholds[`http_req_duration{endpoint:events-batch,site:${site},phase:backlog}`] = [];
  }

  return {
    scenarios,
    thresholds,
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max', 'count'],
  };
}

function scanStream(site, total, duration, firstEmployeeId) {
  return { site, total, duration, firstEmployeeId };
}
