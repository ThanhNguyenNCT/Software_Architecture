// T50 (issue #52): đo tải Device API của edge như các kiosk thật trong giờ đổi ca.
//   ./run.sh S0        (S0 … S4, xem lib/scenarios.js và docs/testing/t50-do-tai.md)
// Mỗi lượt quét: ký mã QR mới → POST scan-claims → nếu 201 thì POST events:batch với 1 sự kiện GRANTED,
// giống kiosk gửi outbox ngay sau lượt quét khi đang online. Mọi sự kiện là GRANTED vì edge phải xác minh lại
// chữ ký khi nhận lô: trường hợp nặng nhất.
import exec from 'k6/execution';
import { Trend } from 'k6/metrics';
import { claimScan, grantedEvent, sendEvents } from './lib/kiosk-client.js';
import { assertQrMatchesVectors } from './lib/qr-vectors.js';
import { claimWindowAt, scanStreamOf, scenarioNamed, toK6Options } from './lib/scenarios.js';
import { kioskAt, SITES } from './lib/sites.js';
import { issueTestQr } from './lib/test-signer.js';

const SCENARIO_NAME = __ENV.SCENARIO || 'S0';
const SCENARIO = scenarioNamed(SCENARIO_NAME);
const MS_PER_SECOND = 1000;
const MS_PER_MINUTE = 60 * MS_PER_SECOND;

/** Thời gian một kiosk gửi hết outbox tồn, từ lô đầu tới phản hồi của lô cuối. */
const backlogFlushDuration = new Trend('backlog_flush_duration', true);

export const options = toK6Options(SCENARIO_NAME);

// Mã k6 tạo ra phải khớp test vector của hợp đồng, nếu không mọi số đo đều vô nghĩa.
export async function setup() {
  await assertQrMatchesVectors();
  console.log(`${SCENARIO_NAME}: ${SCENARIO.title}`);
}

export async function scan() {
  const stream = scanStreamOf(SCENARIO, exec.scenario.name);
  const index = exec.scenario.iterationInTest;
  // constant-arrival-rate có thể chạy dư một lượt ở biên thời gian; giữ đúng dải employeeId của kịch bản.
  if (index >= stream.total) return;

  const site = SITES[stream.site];
  const kiosk = kioskAt(site, index);
  const employeeId = stream.firstEmployeeId + index;
  const scannedAt = Date.now();
  const window = claimWindowAt(SCENARIO, site.id, (scannedAt - exec.scenario.startTime) / MS_PER_SECOND);
  const qr = await issueTestQr(employeeId, scannedAt);
  const eventId = crypto.randomUUID();

  if (claimScan(site, kiosk, eventId, qr.code, window)) {
    const event = grantedEvent({ eventId, gateId: kiosk.gateId, employeeId, scannedAt, qr, recordedOffline: false });
    sendEvents(site, kiosk, [event], 'live');
  }
}

// Mỗi VU là một kiosk vừa có mạng lại: gửi outbox tồn bằng các lô tuần tự, như src/outbox của kiosk.
// Sự kiện ghi lúc offline nên không qua scan-claims.
export async function flushBacklog() {
  const { site: siteId, eventsPerKiosk, batchSize, offlineMinutes, firstEmployeeId } = SCENARIO.backlog;
  const site = SITES[siteId];
  const kioskIndex = exec.scenario.iterationInTest; // per-vu-iterations, 1 lượt mỗi VU: 0 … số kiosk − 1
  const kiosk = site.kiosks[kioskIndex];
  const outbox = await offlineOutbox(kiosk, firstEmployeeId + kioskIndex * eventsPerKiosk, eventsPerKiosk, offlineMinutes);

  const flushStartedAt = Date.now();
  for (let from = 0; from < outbox.length; from += batchSize) {
    // Kiosk giữ lại lô lỗi và thử lại sau; ở đây dừng luôn, ngưỡng events_accepted sẽ báo thiếu.
    if (!sendEvents(site, kiosk, outbox.slice(from, from + batchSize), 'backlog')) break;
  }
  backlogFlushDuration.add(Date.now() - flushStartedAt, { site: site.id });
}

// Outbox của một kiosk sau `offlineMinutes` phút mất mạng: `count` lượt quét rải đều trong khoảng đó.
async function offlineOutbox(kiosk, firstEmployeeId, count, offlineMinutes) {
  const offlineMs = offlineMinutes * MS_PER_MINUTE;
  const offlineSince = Date.now() - offlineMs;
  const events = [];
  for (let n = 0; n < count; n++) {
    const employeeId = firstEmployeeId + n;
    const scannedAt = offlineSince + Math.floor((n * offlineMs) / count);
    const qr = await issueTestQr(employeeId, scannedAt);
    events.push(grantedEvent({ eventId: crypto.randomUUID(), gateId: kiosk.gateId, employeeId, scannedAt, qr, recordedOffline: true }));
  }
  return events;
}
