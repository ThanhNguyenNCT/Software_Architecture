// T50 (issue #52): đo tải Device API của edge như các kiosk thật trong giờ đổi ca.
//   ./run.sh S0        (S0 … S4, xem lib/scenarios.js và docs/testing/t50-do-tai.md)
// Mỗi lượt quét: ký mã QR mới → POST scan-claims → nếu 201 thì POST events:batch với 1 sự kiện GRANTED,
// giống kiosk gửi outbox ngay sau lượt quét khi đang online. Mọi sự kiện là GRANTED vì edge phải xác minh lại
// chữ ký khi nhận lô: trường hợp nặng nhất.
import exec from 'k6/execution';
import { claimScan, grantedEvent, sendEvents } from './lib/kiosk-client.js';
import { assertQrMatchesVectors } from './lib/qr-vectors.js';
import { scanStreamOf, scenarioNamed, toK6Options } from './lib/scenarios.js';
import { kioskAt, SITES } from './lib/sites.js';
import { issueTestQr } from './lib/test-signer.js';

const SCENARIO_NAME = __ENV.SCENARIO || 'S0';
const SCENARIO = scenarioNamed(SCENARIO_NAME);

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
  const qr = await issueTestQr(employeeId, scannedAt);
  const eventId = crypto.randomUUID();

  if (claimScan(site, kiosk, eventId, qr.code)) {
    const event = grantedEvent({ eventId, gateId: kiosk.gateId, employeeId, scannedAt, qr, recordedOffline: false });
    sendEvents(site, kiosk, [event], 'live');
  }
}

// Một lượt = một lô của outbox tồn. Sự kiện ghi lúc offline nên không qua scan-claims, chỉ gửi lô.
export async function flushBacklog() {
  const { site: siteId, batchSize, offlineMinutes, firstEmployeeId } = SCENARIO.backlog;
  const site = SITES[siteId];
  const batchIndex = exec.scenario.iterationInTest;
  const kiosk = kioskAt(site, batchIndex);
  const offlineSince = Date.now() - offlineMinutes * 60_000;

  const events = [];
  for (let n = 0; n < batchSize; n++) {
    const employeeId = firstEmployeeId + batchIndex * batchSize + n;
    const scannedAt = offlineSince + n * 1000; // rải lượt quét trong lúc mất mạng
    const qr = await issueTestQr(employeeId, scannedAt);
    events.push(grantedEvent({ eventId: crypto.randomUUID(), gateId: kiosk.gateId, employeeId, scannedAt, qr, recordedOffline: true }));
  }
  sendEvents(site, kiosk, events, 'backlog');
}
