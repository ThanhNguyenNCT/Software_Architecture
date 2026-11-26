// T50: bảng kịch bản S0–S4 (docs/testing/t50-do-tai.md mục 4) và cách đổi sang options của k6.
// Thêm kịch bản là thêm một dòng vào SCENARIOS, không phải sửa logic.
//
// Một luồng quét (`scans[]`) là một nhà máy quét `total` lượt rải đều trong `duration`. Lượt thứ i dùng
// employeeId = firstEmployeeId + i, nên mỗi kịch bản có dải riêng để count.sql đếm.
// Outbox tồn (`backlog`) là mọi kiosk của một nhà máy, mỗi kiosk `eventsPerKiosk` sự kiện ghi lúc mất mạng,
// có mạng lại sau `startAfterSeconds` giây thì xả bằng các lô tuần tự.
import { KIOSK_CLAIM_TIMEOUT_MS, MAX_BATCH_EVENTS } from './contract.js';
import { SITES } from './sites.js';

/** Đề bài: mỗi nhà máy khoảng 800 lượt quét trong 30 phút đổi ca (NFR-PER-01). */
const SHIFT_SCANS_PER_SITE = 800;
const SHIFT_WINDOW = '30m';
/** Giả định của T50 cho tải đỉnh: 800 lượt dồn vào 5 phút, gấp 6 lần trung bình. */
const PEAK_WINDOW = '5m';

/** Ngưỡng đạt: tỉ lệ lỗi < 1 % (docs/testing/t50-do-tai.md mục 2). */
const MAX_ERROR_RATE = 0.01;

/**
 * Sau khi kiosk bắt đầu xả outbox, quan sát scan-claims thêm 30 s: gửi 800 sự kiện chỉ mất vài giây, sau đó relay
 * của edge (2 s một lần, mỗi lần lặp tới khi outbox rỗng) còn đẩy 800 dòng lên RabbitMQ trên cùng database.
 * 30 s phủ dư cả hai giai đoạn (lần đo ngày 24/11: core nhận đủ trong khoảng 3,4 s).
 */
const FLUSH_OBSERVATION_SECONDS = 30;

// constant-arrival-rate thêm VU khi lượt quét chậm. Trường hợp xấu nhất mỗi lượt chờ 2 request × 10 s ở tốc độ
// 2,7 lượt/s, cần khoảng 54 VU; quá trần thì k6 bỏ lượt và ngưỡng dropped_iterations báo trượt.
const PRE_ALLOCATED_VUS = 5;
const MAX_VUS = 60;

export const SCENARIOS = {
  S0: {
    title: 'Chạy khói: kiểm stack, khóa ký, kiosk giả',
    scans: [
      { site: 'BD', total: 30, duration: '1m', firstEmployeeId: 500001 },
      { site: 'LA', total: 30, duration: '1m', firstEmployeeId: 600001 },
    ],
  },
  S1: {
    title: 'Một nhà máy, 800 lượt trong 30 phút',
    scans: [{ site: 'BD', total: SHIFT_SCANS_PER_SITE, duration: SHIFT_WINDOW, firstEmployeeId: 510001 }],
  },
  S2: {
    title: 'Hai nhà máy đồng thời, 1.600 lượt trong 30 phút',
    scans: [
      { site: 'BD', total: SHIFT_SCANS_PER_SITE, duration: SHIFT_WINDOW, firstEmployeeId: 520001 },
      { site: 'LA', total: SHIFT_SCANS_PER_SITE, duration: SHIFT_WINDOW, firstEmployeeId: 620001 },
    ],
  },
  S3: {
    title: 'Tải đỉnh đổi ca: mỗi nhà máy 800 lượt trong 5 phút',
    scans: [
      { site: 'BD', total: SHIFT_SCANS_PER_SITE, duration: PEAK_WINDOW, firstEmployeeId: 530001 },
      { site: 'LA', total: SHIFT_SCANS_PER_SITE, duration: PEAK_WINDOW, firstEmployeeId: 630001 },
    ],
  },
  S4: {
    title: 'Kiosk xả outbox tồn trong lúc tải đỉnh',
    scans: [{ site: 'BD', total: SHIFT_SCANS_PER_SITE, duration: PEAK_WINDOW, firstEmployeeId: 541001 }],
    backlog: {
      site: 'BD',
      eventsPerKiosk: 200, // 4 kiosk × 200 = 800 sự kiện
      batchSize: MAX_BATCH_EVENTS,
      offlineMinutes: 10,
      startAfterSeconds: 60,
      firstEmployeeId: 540001,
    },
  },
};

export function scenarioNamed(name) {
  const scenario = SCENARIOS[name];
  if (!scenario) {
    throw new Error(`Không có kịch bản "${name}". Chọn một trong: ${Object.keys(SCENARIOS).join(', ')}`);
  }
  return scenario;
}

/** Luồng quét ứng với tên scenario k6 (do toK6Options đặt), ví dụ "scan-BD". */
export function scanStreamOf(scenario, k6ScenarioName) {
  return scenario.scans.find((stream) => k6ScenarioName === scanScenarioName(stream));
}

/**
 * Lượt quét ở nhà máy `siteId`, sau `elapsedSeconds` giây từ đầu lượt chạy, có rơi vào lúc kiosk cùng nhà máy
 * đang xả outbox không. Tag `window: flush` tách các lượt này ra để p95 riêng của chúng không bị 800 mẫu khác che.
 *
 * @returns {'normal' | 'flush'}
 */
export function claimWindowAt(scenario, siteId, elapsedSeconds) {
  const backlog = scenario.backlog;
  if (!backlog || backlog.site !== siteId) return 'normal';
  const sinceFlushStart = elapsedSeconds - backlog.startAfterSeconds;
  return sinceFlushStart >= 0 && sinceFlushStart < FLUSH_OBSERVATION_SECONDS ? 'flush' : 'normal';
}

/**
 * Options của k6 cho một kịch bản: mỗi luồng quét là một scenario constant-arrival-rate; outbox tồn là scenario
 * per-vu-iterations, mỗi VU là một kiosk. Ngưỡng theo docs/testing/t50-do-tai.md mục 2, đặt riêng cho từng
 * scenario để lỗi của phần nhỏ (8 lô outbox) không bị pha loãng bởi hàng nghìn check của phần quét.
 */
export function toK6Options(name) {
  const scenario = scenarioNamed(name);
  const scenarios = {};
  const thresholds = { dropped_iterations: ['count==0'] };

  for (const stream of scenario.scans) {
    const k6Name = scanScenarioName(stream);
    scenarios[k6Name] = {
      executor: 'constant-arrival-rate',
      exec: 'scan',
      rate: stream.total,
      timeUnit: stream.duration,
      duration: stream.duration,
      preAllocatedVUs: PRE_ALLOCATED_VUS,
      maxVUs: MAX_VUS,
    };
    Object.assign(thresholds, errorThresholds(k6Name), {
      [`http_req_duration{endpoint:scan-claims,site:${stream.site}}`]: [`p(95)<${KIOSK_CLAIM_TIMEOUT_MS}`],
      [`scan_claims_over_kiosk_timeout{site:${stream.site}}`]: [overKioskTimeoutThreshold()],
      [`events_accepted{site:${stream.site},phase:live}`]: [`count>=${minAccepted(stream.total)}`],
      // Mảng rỗng: không chấm đạt/trượt, chỉ để k6 đưa chỉ số con này vào bản tóm tắt.
      [`http_req_duration{endpoint:events-batch,site:${stream.site},phase:live}`]: [],
    });
  }

  if (scenario.backlog) {
    const { site, eventsPerKiosk, startAfterSeconds } = scenario.backlog;
    const kiosks = SITES[site].kiosks.length;
    scenarios.backlog = {
      executor: 'per-vu-iterations',
      exec: 'flushBacklog',
      vus: kiosks,
      iterations: 1,
      startTime: `${startAfterSeconds}s`,
    };
    Object.assign(thresholds, errorThresholds('backlog'), {
      [`http_req_duration{endpoint:scan-claims,site:${site},window:flush}`]: [`p(95)<${KIOSK_CLAIM_TIMEOUT_MS}`],
      [`scan_claims_over_kiosk_timeout{site:${site},window:flush}`]: [overKioskTimeoutThreshold()],
      [`events_accepted{site:${site},phase:backlog}`]: [`count>=${minAccepted(kiosks * eventsPerKiosk)}`],
      [`http_req_duration{endpoint:events-batch,site:${site},phase:backlog}`]: [],
      [`backlog_flush_duration{site:${site}}`]: [],
    });
  }

  return {
    scenarios,
    thresholds,
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max', 'count'],
  };
}

function scanScenarioName(stream) {
  return `scan-${stream.site}`;
}

// Cấu hình sai thì mọi request đều lỗi: dừng sau 1 phút thay vì chạy hết 30 phút.
function errorThresholds(k6ScenarioName) {
  const failFast = (threshold) => ({ threshold, abortOnFail: true, delayAbortEval: '1m' });
  return {
    [`checks{scenario:${k6ScenarioName}}`]: [failFast(`rate>${1 - MAX_ERROR_RATE}`)],
    [`http_req_failed{scenario:${k6ScenarioName}}`]: [failFast(`rate<${MAX_ERROR_RATE}`)],
  };
}

// Claim quá 800 ms thì kiosk thật chuyển fail-open: mở cổng theo kết quả cục bộ, mất lớp chống dùng lại mã giữa
// các kiosk. Chấm tỉ lệ này cùng mức lỗi < 1 %, không chỉ dựa vào p95.
function overKioskTimeoutThreshold() {
  return `rate<${MAX_ERROR_RATE}`;
}

function minAccepted(expectedEvents) {
  return Math.ceil(expectedEvents * (1 - MAX_ERROR_RATE));
}
