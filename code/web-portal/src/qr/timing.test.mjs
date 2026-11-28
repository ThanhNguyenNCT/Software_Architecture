
import test from 'node:test'
import assert from 'node:assert/strict'
import {
  calculateRemainingMs,
  calculateServerOffset,
  getQrRetryDelayMs,
  parseServerTimestamp,
} from './timing.mjs'

test('calculates server offset when the phone clock is 5 seconds behind', () => {
  const requestStartedAt = 100_000
  const responseReceivedAt = 100_200
  const serverTime = 105_100

  assert.equal(
    calculateServerOffset(serverTime, requestStartedAt, responseReceivedAt),
    5_000,
  )
})

test('calculates server offset when the phone clock is 5 seconds ahead', () => {
  const requestStartedAt = 110_000
  const responseReceivedAt = 110_200
  const serverTime = 105_100

  assert.equal(
    calculateServerOffset(serverTime, requestStartedAt, responseReceivedAt),
    -5_000,
  )
})

test('uses server offset to calculate remaining QR lifetime', () => {
  assert.equal(calculateRemainingMs(140_000, 110_000, 5_000), 25_000)
  assert.equal(calculateRemainingMs(140_000, 140_000, 0), 0)
})

test('uses bounded exponential retry delays after a failed QR refresh', () => {
  assert.deepEqual(
    [1, 2, 3, 4, 5].map(getQrRetryDelayMs),
    [2_000, 4_000, 8_000, 10_000, 10_000],
  )
})

test('parses Java Instant timestamps containing microseconds', () => {
  assert.equal(
    parseServerTimestamp('2026-11-28T02:30:07.412345Z'),
    Date.parse('2026-11-28T02:30:07.412Z'),
  )
})
