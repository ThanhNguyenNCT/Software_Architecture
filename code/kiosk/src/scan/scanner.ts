// Luồng một lượt quét ở kiosk (qr-format.md §4 và "Ghi sự kiện"):
//   cấu hình còn dùng được → xác minh bước 1–5 → cache nonce cục bộ → scan-claims (bước 6, fail-open)
//   → ghi outbox → mở cổng. Ghi outbox lỗi thì KHÔNG mở cổng.

import { buildEvent, NonceAlreadyUsedError, type AttendanceEvent, type Outbox, type ProblemSlug } from '../outbox';
import { timeStepOf, verifyQr, type Ed25519Verifier, type QrPayload } from '../qr';
import type { ScanClaimer } from './claim';
import type { UsableConfig } from './config';
import type { TurnstileGateway } from './turnstile';

export const EMPLOYEE_REPEAT_GUARD_MS = 35_000;

export type ScanOutcome =
  /** Cổng đã mở (hoặc đã ghi GRANTED nhưng cổng không phản hồi: `gateOpened = false`). */
  | { outcome: 'granted'; event: AttendanceEvent; gateOpened: boolean }
  /** Từ chối. `event` null khi mã sai định dạng, lỗi edge không có slug, hoặc quét lặp trong thời gian bảo vệ. */
  | { outcome: 'denied'; reason: string; event: AttendanceEvent | null; payload: QrPayload | null }
  /** Không quét được: cấu hình quá cũ, kiosk bị thu hồi, hoặc không ghi được outbox. */
  | { outcome: 'unavailable'; reason: 'config-stale' | 'kiosk-revoked' | 'outbox-unavailable' };

export interface ScannerDeps {
  gateId: string;
  direction: 'IN' | 'OUT';
  config: { usable(): UsableConfig; markKioskRevoked(): Promise<void> };
  outbox: Outbox;
  claim: ScanClaimer;
  turnstile: TurnstileGateway;
  /** Gọi sau mỗi lần ghi outbox thành công, ví dụ để kích đồng bộ. */
  onEnqueued?: () => void;
  now?: () => number;
  newEventId?: () => string;
  verify?: Ed25519Verifier;
  /** Chặn cùng employee trong khoảng thời gian này; mặc định tắt để scanner phục vụ các luồng quét độc lập. */
  employeeRepeatGuardMs?: number;
}

export function createScanner(deps: ScannerDeps) {
  const now = deps.now ?? Date.now;
  const newEventId = deps.newEventId ?? (() => crypto.randomUUID());
  // Guard chỉ bật ở UI kiosk; các luồng scanner độc lập/test nghiệp vụ không bị chặn quét liên tiếp.
  // Mỗi scanner gắn với một direction nên IN và OUT có bộ nhớ riêng.
  const repeatGuardMs = Math.max(0, deps.employeeRepeatGuardMs ?? 0);
  const recentGrants = new Map<number, number>();

  /**
   * Ghi DENIED rồi báo cổng. Sau bước 6 phải truyền `eventId` đã gửi lên scan-claims: openapi.yaml
   * yêu cầu dùng đúng id đó cho AttendanceEvent của lượt quét, để audit ghép được claim và sự kiện.
   */
  async function deny(
    reason: ProblemSlug,
    payloadCtx: { code: string; payload: QrPayload; scannedAt: Date; recordedOffline: boolean },
    eventId: string = newEventId(),
  ): Promise<ScanOutcome> {
    const event = buildEvent(
      { valid: true, payload: payloadCtx.payload },
      { code: payloadCtx.code, gateId: deps.gateId, direction: deps.direction, eventId,
        scannedAt: payloadCtx.scannedAt, recordedOffline: payloadCtx.recordedOffline },
      reason,
    )!;
    // Sự kiện DENIED chỉ để kiểm toán; ghi hỏng thì vẫn từ chối bình thường.
    let recorded: AttendanceEvent | null = event;
    try {
      await deps.outbox.enqueue(event);
      deps.onEnqueued?.();
    } catch (err) {
      console.warn('[scan] không ghi được sự kiện DENIED', err);
      recorded = null;
    }
    await deps.turnstile.reject({ gateId: deps.gateId, eventId: recorded?.eventId, reason });
    return { outcome: 'denied', reason, event: recorded, payload: payloadCtx.payload };
  }

  return async function scan(code: string): Promise<ScanOutcome> {
    const config = deps.config.usable();
    if (!config.usable) {
      await deps.turnstile.reject({ gateId: deps.gateId, reason: config.reason });
      return { outcome: 'unavailable', reason: config.reason };
    }

    const scannedAt = new Date(now());
    const verification = await verifyQr(code, {
      keySet: config.keySet,
      revocations: config.revocations,
      nowStep: timeStepOf(scannedAt.getTime()),
      verify: deps.verify,
    });

    // Bước 1 lỗi: không có payload, không tạo sự kiện.
    if (!verification.valid && verification.problem === 'qr-malformed') {
      await deps.turnstile.reject({ gateId: deps.gateId, reason: 'qr-malformed' });
      return { outcome: 'denied', reason: 'qr-malformed', event: null, payload: null };
    }

    const { payload } = verification;
    const base = { code, payload, scannedAt, recordedOffline: false };

    // Bước 2–5 lỗi.
    if (!verification.valid) return deny(verification.problem, base);

    if (repeatGuardMs > 0) {
      // Dọn các mốc đã hết hạn, tránh giữ dữ liệu nhân viên cũ trong bộ nhớ.
      for (const [employeeId, grantedAt] of recentGrants) {
        if (scannedAt.getTime() - grantedAt >= repeatGuardMs) recentGrants.delete(employeeId);
      }

      // Chặn cùng nhân viên quét lại bằng QR mới (nonce mới) trong khoảng đã cấu hình.
      // Chỉ cache sau khi lượt GRANTED được ghi thành công vào outbox.
      const lastGrantedAt = recentGrants.get(payload.employeeId);
      if (lastGrantedAt !== undefined && scannedAt.getTime() - lastGrantedAt < repeatGuardMs) {
        return deny('code-already-used', base);
      }
    }

    // Cache nonce: cùng kiosk không nhận một mã hai lần, kể cả offline. Kiểm trước khi claim.
    if (await deps.outbox.isNonceUsed({ employeeId: payload.employeeId, qrTimeStep: payload.timeStep, nonce: payload.nonce })) {
      return deny('code-already-used', base);
    }

    // Bước 6.
    const eventId = newEventId();
    const claim = await deps.claim({ eventId, code, gateId: deps.gateId });
    if (claim.kind === 'kiosk-revoked') {
      await deps.config.markKioskRevoked();
      await deps.turnstile.reject({ gateId: deps.gateId, reason: 'kiosk-revoked' });
      return { outcome: 'unavailable', reason: 'kiosk-revoked' };
    }
    if (claim.kind === 'denied') {
      if (claim.problem) return deny(claim.problem, base, eventId);
      // Status không có slug (500, ...): từ chối, không có denyReason hợp lệ để ghi sự kiện.
      const reason = `http-${claim.status}`;
      await deps.turnstile.reject({ gateId: deps.gateId, reason });
      return { outcome: 'denied', reason, event: null, payload };
    }
    const recordedOffline = claim.kind === 'offline';

    // Ghi outbox TRƯỚC khi mở cổng.
    const event = buildEvent(verification, {
      code, gateId: deps.gateId, direction: deps.direction, eventId, scannedAt, recordedOffline,
    })!;
    try {
      await deps.outbox.enqueue(event);
    } catch (err) {
      if (err instanceof NonceAlreadyUsedError) return deny('code-already-used', { ...base, recordedOffline }, eventId);
      console.error('[scan] không ghi được outbox, không mở cổng', err);
      await deps.turnstile.reject({ gateId: deps.gateId, eventId, reason: 'outbox-unavailable' });
      return { outcome: 'unavailable', reason: 'outbox-unavailable' };
    }

    if (repeatGuardMs > 0) recentGrants.set(payload.employeeId, scannedAt.getTime());
    deps.onEnqueued?.();

    const gateOpened = await deps.turnstile.open({
      gateId: deps.gateId, eventId, employeeId: payload.employeeId, direction: deps.direction,
    });
    return { outcome: 'granted', event, gateOpened };
  };
}

export type Scanner = ReturnType<typeof createScanner>;
