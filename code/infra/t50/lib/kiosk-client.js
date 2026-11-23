// T50: gọi Device API của edge như một kiosk (docs/api/openapi.yaml: claimScan, ingestEventBatch).
// Check kiểm kết quả cụ thể chứ không chỉ "status < 400": cấu hình sai thì edge từ chối rất nhanh,
// p95 trông đẹp nhưng vô nghĩa. Ngưỡng `checks` và `events_accepted` (lib/scenarios.js) bắt trường hợp đó.
import { check } from 'k6';
import http from 'k6/http';
import { Counter, Rate } from 'k6/metrics';
import { KIOSK_CLAIM_TIMEOUT_MS } from './contract.js';

// k6 chờ lâu hơn kiosk để đo được cả lượt chậm, thay vì cắt ngang ở 800 ms.
const HTTP_TIMEOUT = '10s';

/** Tỉ lệ lượt claim chậm hơn 800 ms, tức số lượt kiosk thật sẽ chuyển sang offline. */
const claimsOverKioskTimeout = new Rate('scan_claims_over_kiosk_timeout');

/** Số sự kiện edge xác nhận đã ghi (`accepted`), theo nhà máy và `phase`; count.sql phải ra đúng số này. */
const eventsAccepted = new Counter('events_accepted');

/**
 * POST /api/kiosk/scan-claims. Đạt khi edge trả 201 và claim thuộc đúng kiosk đã gửi.
 *
 * @param {'normal' | 'flush'} window lượt quét có rơi vào lúc kiosk khác đang xả outbox không (lib/scenarios.js)
 * @returns {boolean} true nếu claim thành công (kiosk được mở cổng)
 */
export function claimScan(site, kiosk, eventId, code, window = 'normal') {
  const tags = { endpoint: 'scan-claims', site: site.id, window };
  const response = http.post(
    `${site.baseUrl}/api/kiosk/scan-claims`,
    JSON.stringify({ eventId, code, gateId: kiosk.gateId }),
    requestParams(kiosk, tags),
  );
  claimsOverKioskTimeout.add(response.timings.duration > KIOSK_CLAIM_TIMEOUT_MS, { site: site.id, window });
  return check(
    response,
    {
      'scan-claims: 201': (r) => r.status === 201,
      'scan-claims: claim thuộc đúng kiosk': (r) => r.status === 201 && r.json('kioskId') === kiosk.id,
    },
    tags,
  );
}

/**
 * POST /api/kiosk/events:batch. Đạt khi edge trả 200 và mọi `eventId` vừa gửi nằm trong `accepted`
 * (sự kiện nào cũng mới nên không được rơi vào `duplicates` hay `rejected`).
 *
 * @param {'live' | 'backlog'} phase gửi ngay sau lượt quét, hay xả outbox tồn sau khi có mạng lại
 * @returns {boolean} true nếu cả lô được nhận
 */
export function sendEvents(site, kiosk, events, phase) {
  const tags = { endpoint: 'events-batch', site: site.id, phase };
  const response = http.post(`${site.baseUrl}/api/kiosk/events:batch`, JSON.stringify({ events }), requestParams(kiosk, tags));
  const acceptedIds = (response.status === 200 && response.json('accepted')) || [];
  eventsAccepted.add(acceptedIds.length, { site: site.id, phase });
  return check(
    response,
    {
      'events:batch: 200': (r) => r.status === 200,
      'events:batch: nhận đủ cả lô': () => containsAll(acceptedIds, events),
    },
    tags,
  );
}

/** Sự kiện GRANTED theo schema AttendanceEvent của hợp đồng. */
export function grantedEvent({ eventId, gateId, employeeId, scannedAt, qr, recordedOffline }) {
  return {
    eventId,
    gateId,
    employeeId,
    direction: 'IN',
    scannedAt: new Date(scannedAt).toISOString(),
    code: qr.code,
    qrTimeStep: qr.timeStep,
    keyVersion: qr.keyVersion,
    nonce: qr.nonce,
    result: 'GRANTED',
    denyReason: null,
    recordedOffline,
  };
}

function requestParams(kiosk, tags) {
  return {
    headers: { 'Content-Type': 'application/json', 'X-Kiosk-Key': kiosk.apiKey },
    tags,
    timeout: HTTP_TIMEOUT,
  };
}

function containsAll(acceptedIds, events) {
  const accepted = new Set(acceptedIds);
  return events.every((event) => accepted.has(event.eventId));
}
