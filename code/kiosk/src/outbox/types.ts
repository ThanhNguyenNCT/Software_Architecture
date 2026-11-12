// Kiểu dữ liệu khớp docs/api/openapi.yaml (AttendanceEvent, BatchResult). Khi có
// src/api/schema.d.ts sinh bằng openapi-typescript thì có thể thay bằng kiểu sinh ra.

export type ProblemSlug =
  | 'qr-malformed'
  | 'qr-expired'
  | 'signature-invalid'
  | 'key-unknown'
  | 'code-already-used'
  | 'employee-revoked'
  | 'kiosk-revoked'
  | 'kiosk-unauthenticated'
  | 'batch-too-large'
  | 'validation-failed'
  | 'unauthenticated'
  | 'forbidden';

export const PROBLEM_BASE = 'https://tmc.example/problems/';

const SLUGS: ReadonlySet<string> = new Set<ProblemSlug>([
  'qr-malformed', 'qr-expired', 'signature-invalid', 'key-unknown', 'code-already-used', 'employee-revoked',
  'kiosk-revoked', 'kiosk-unauthenticated', 'batch-too-large', 'validation-failed', 'unauthenticated', 'forbidden',
]);

/** `https://tmc.example/problems/<slug>` → slug; `null` nếu không phải slug đã biết. */
export function parseProblemSlug(type: unknown): ProblemSlug | null {
  if (typeof type !== 'string' || !type.startsWith(PROBLEM_BASE)) return null;
  const slug = type.slice(PROBLEM_BASE.length);
  return SLUGS.has(slug) ? (slug as ProblemSlug) : null;
}

export interface AttendanceEvent {
  eventId: string;
  gateId: string;
  employeeId: number;
  direction: 'IN' | 'OUT';
  /** RFC 3339, theo đồng hồ kiosk. */
  scannedAt: string;
  code: string;
  qrTimeStep: number;
  keyVersion: number;
  nonce: string;
  result: 'GRANTED' | 'DENIED';
  denyReason: ProblemSlug | null;
  recordedOffline: boolean;
}

export interface RejectedEvent {
  eventId: string;
  type: string;
  detail: string;
}

export interface BatchResult {
  accepted: string[];
  duplicates: string[];
  rejected: RejectedEvent[];
}

/** Lô tối đa của POST /api/kiosk/events:batch. */
export const MAX_BATCH = 100;
