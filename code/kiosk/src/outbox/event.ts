// Dựng AttendanceEvent từ kết quả xác minh (qr-format.md "Ghi sự kiện").

import type { QrVerification } from '../qr';
import type { AttendanceEvent, ProblemSlug } from './types';

export interface ScanContext {
  code: string;
  gateId: string;
  direction: 'IN' | 'OUT';
  eventId?: string;
  scannedAt?: Date;
  recordedOffline: boolean;
}

/**
 * `null` khi mã sai định dạng (bước 1): không có payload nên không tạo sự kiện, kiosk chỉ gọi /reject.
 * `denyReason` ghi đè kết quả xác minh, dùng cho lỗi sau bước 5 (ví dụ `code-already-used` từ scan-claims).
 */
export function buildEvent(
  verification: QrVerification,
  ctx: ScanContext,
  denyReason?: ProblemSlug,
): AttendanceEvent | null {
  if (!verification.valid && verification.problem === 'qr-malformed') return null;
  const { payload } = verification;
  const reason: ProblemSlug | null = denyReason ?? (verification.valid ? null : verification.problem);
  return {
    eventId: ctx.eventId ?? crypto.randomUUID(),
    gateId: ctx.gateId,
    employeeId: payload.employeeId,
    direction: ctx.direction,
    scannedAt: (ctx.scannedAt ?? new Date()).toISOString(),
    code: ctx.code,
    qrTimeStep: payload.timeStep,
    keyVersion: payload.keyVersion,
    nonce: payload.nonce,
    result: reason === null ? 'GRANTED' : 'DENIED',
    denyReason: reason,
    recordedOffline: ctx.recordedOffline,
  };
}
