export const RECENT_GRANT_GUARD_MS = 10_000;

/**
 * Suppress a second scan only after the same employee was GRANTED and the
 * turnstile actually opened. The map stores successful grants per employee.
 */
export function shouldSuppressRecentGrant(
  employeeId: number,
  recentGrants: ReadonlyMap<number, number>,
  now: number,
  windowMs = RECENT_GRANT_GUARD_MS,
): boolean {
  const grantedAt = recentGrants.get(employeeId);
  if (grantedAt === undefined) return false;
  const elapsed = now - grantedAt;
  return elapsed >= 0 && elapsed < windowMs;
}

export function formatGrantTime(timestamp: number): string {
  return new Date(timestamp).toLocaleTimeString("vi-VN", {
    hour: "2-digit",
    minute: "2-digit",
  });
}
