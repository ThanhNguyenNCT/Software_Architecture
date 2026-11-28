import assert from 'node:assert/strict'
import test from 'node:test'
import {
  EVENT_ROWS,
  anyKioskOffline,
  applyHeartbeat,
  fromGateConfig,
  isHeartbeatStale,
  pushEventRow,
  reasonText,
  toEventRow,
  toGateConfig,
} from './panelState.mjs'

test('reasonText dịch slug, http-<n> và giữ slug lạ', () => {
  assert.equal(reasonText('qr-expired'), 'mã hết hạn')
  assert.equal(reasonText('http-503'), 'máy chủ lỗi (503)')
  assert.equal(reasonText('slug-moi'), 'slug-moi')
  assert.equal(reasonText(undefined), 'không rõ')
  assert.equal(reasonText('toString'), 'toString')
})

test('toEventRow phân loại cổng mở online/offline, từ chối và cổng không phản hồi', () => {
  const opened = { gateId: 'BD-G01', eventId: 'e1', employeeId: 100042, at: '2026-11-11T01:00:07Z' }
  assert.equal(toEventRow('gate-opened', opened, false).result, 'Vào ca')
  assert.equal(toEventRow('gate-opened', opened, false).synced, 'đã ack')
  const offline = toEventRow('gate-opened', opened, true)
  assert.equal(offline.result, 'Vào ca, offline')
  assert.equal(offline.synced, 'chờ gửi')
  const rejected = toEventRow('gate-rejected', { gateId: 'BD-G01', reason: 'code-already-used', at: 'x' }, false)
  assert.equal(rejected.result, 'Từ chối: mã đã dùng')
  assert.equal(rejected.eventId, null)
  assert.equal(toEventRow('gate-unavailable', { gateId: 'BD-G01' }, false).result, 'Từ chối: cổng không phản hồi')
  assert.equal(toEventRow('kiosk-heartbeat', { kioskId: 'BD-K01' }, false), null)
  assert.equal(toEventRow('gate-opened', null, false), null)
})

test('pushEventRow đưa dòng mới lên đầu, bỏ trùng và giới hạn số dòng', () => {
  let rows = []
  for (let i = 0; i < EVENT_ROWS + 3; i++) {
    rows = pushEventRow(rows, toEventRow('gate-opened', { eventId: `e${i}`, at: `t${i}` }, false))
  }
  assert.equal(rows.length, EVENT_ROWS)
  assert.equal(rows[0].eventId, `e${EVENT_ROWS + 2}`)
  const again = pushEventRow(rows, toEventRow('gate-opened', { eventId: 'e5', at: 't5' }, false))
  assert.equal(again.filter((r) => r.eventId === 'e5').length, 1)
  assert.equal(again[0].eventId, 'e5')
  assert.equal(pushEventRow(rows, null), rows)
})

test('heartbeat: ghi theo kiosk, cũ hơn 3 nhịp thì stale, offline chỉ tính heartbeat còn mới', () => {
  let kiosks = applyHeartbeat({}, { kioskId: 'BD-K01', online: false, outboxSize: 12, lastSyncAt: null }, 1000)
  kiosks = applyHeartbeat(kiosks, { kioskId: 'BD-K02', online: true, outboxSize: 0 }, 1000)
  assert.equal(kiosks['BD-K01'].outboxSize, 12)
  assert.equal(applyHeartbeat(kiosks, { online: true }, 2000), kiosks)
  assert.equal(isHeartbeatStale(kiosks['BD-K01'], 16000), false)
  assert.equal(isHeartbeatStale(kiosks['BD-K01'], 16001), true)
  assert.equal(anyKioskOffline(kiosks, 5000), true)
  assert.equal(anyKioskOffline(kiosks, 20000), false)
})

test('cấu hình cổng: slider ↔ body PUT /gates/config, kẹp vào khoảng của panel', () => {
  assert.deepEqual(toGateConfig(1500, 20), { latencyMs: 1500, failureRate: 0.2 })
  assert.deepEqual(toGateConfig(9000, 80), { latencyMs: 3000, failureRate: 0.5 })
  assert.deepEqual(toGateConfig(-5, Number.NaN), { latencyMs: 0, failureRate: 0 })
  assert.deepEqual(fromGateConfig({ latencyMs: 120, failureRate: 0.07 }), { latencyMs: 120, failurePercent: 7 })
  assert.deepEqual(fromGateConfig({ latencyMs: 10000, failureRate: 1 }), { latencyMs: 3000, failurePercent: 50 })
  assert.deepEqual(fromGateConfig(null), { latencyMs: 0, failurePercent: 0 })
})
