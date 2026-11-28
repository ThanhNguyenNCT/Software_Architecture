
export function parseServerTimestamp(value: string): number
export function calculateServerOffset(
  serverTime: number,
  requestStartedAt: number,
  responseReceivedAt: number,
): number
export function calculateRemainingMs(
  expiresAt: number,
  now: number,
  serverOffset: number,
): number
export function getQrRetryDelayMs(failedAttempts: number): number
