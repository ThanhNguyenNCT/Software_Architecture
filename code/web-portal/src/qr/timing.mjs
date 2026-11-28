
export function parseServerTimestamp(value) {
  if (typeof value !== 'string') return Number.NaN

  // Java Instant may contain micro/nanoseconds; browser Date supports milliseconds.
  const normalized = value.replace(/\.(\d{3})\d+(?=Z|[+-]\d{2}:?\d{2}$)/, '.$1')
  return Date.parse(normalized)
}

export function calculateServerOffset(serverTime, requestStartedAt, responseReceivedAt) {
  return serverTime - (requestStartedAt + responseReceivedAt) / 2
}

export function calculateRemainingMs(expiresAt, now, serverOffset) {
  return Math.max(0, expiresAt - (now + serverOffset))
}

export function getQrRetryDelayMs(failedAttempts) {
  const attempt = Math.max(1, Math.floor(failedAttempts))
  return Math.min(2_000 * (2 ** (attempt - 1)), 10_000)
}
