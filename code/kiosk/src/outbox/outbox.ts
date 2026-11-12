// Outbox sự kiện chấm công của kiosk.
// Quy tắc (code/kiosk/AGENTS.md, qr-format.md "Ghi sự kiện", openapi events:batch):
// - Ghi outbox TRƯỚC khi mở cổng; `enqueue` ném lỗi thì caller không được mở cổng.
// - Chỉ xóa eventId nằm trong accepted ∪ duplicates ∪ rejected của BatchResult.
// - Sự kiện rejected được ghi log, không gửi lại.
// - Cùng một kiosk không chấp nhận một mã hai lần, kể cả offline: sự kiện GRANTED
//   ghi nonce vào cache trong CÙNG giao dịch với outbox.

import type { KioskDb, OutboxRecord, RejectedLogRecord } from './db';
import { MAX_BATCH, type AttendanceEvent, type BatchResult } from './types';

/** Mã này đã được kiosk này chấp nhận trước đó. */
export class NonceAlreadyUsedError extends Error {
  constructor(readonly nonceKey: string) {
    super(`Mã QR đã được dùng tại kiosk này (${nonceKey}).`);
    this.name = 'NonceAlreadyUsedError';
  }
}

export function nonceKeyOf(e: Pick<AttendanceEvent, 'employeeId' | 'qrTimeStep' | 'nonce'>): string {
  return `${e.employeeId}:${e.qrTimeStep}:${e.nonce}`;
}

export interface AckSummary {
  removed: number;
  rejected: number;
}

export class Outbox {
  constructor(
    private readonly db: KioskDb,
    private readonly now: () => number = Date.now,
  ) {}

  /** Mã đã được kiosk này chấp nhận chưa. Kiểm trước khi gọi scan-claims để khỏi claim thừa. */
  async isNonceUsed(e: Pick<AttendanceEvent, 'employeeId' | 'qrTimeStep' | 'nonce'>): Promise<boolean> {
    return (await this.db.get('nonces', nonceKeyOf(e))) !== undefined;
  }

  /**
   * Ghi sự kiện vào outbox. Resolve nghĩa là sự kiện đã nằm bền trong IndexedDB.
   * Ném `NonceAlreadyUsedError` nếu GRANTED với mã đã dùng; ném lỗi IndexedDB nếu ghi hỏng
   * (kể cả trùng eventId). Mọi trường hợp ném → không mở cổng.
   *
   * Bắt `NonceAlreadyUsedError` thì caller KHÔNG được bỏ qua lượt quét: phải ghi tiếp một sự kiện
   * `DENIED` với `denyReason: 'code-already-used'` (cùng `code`; nếu đã gọi scan-claims thì dùng lại eventId đã gửi) để edge/core có bằng
   * chứng mã bị dùng lại (qr-format.md "Ghi sự kiện"), ví dụ
   * `await outbox.enqueue(buildEvent(verification, ctx, 'code-already-used')!)`.
   */
  async enqueue(event: AttendanceEvent): Promise<void> {
    const tx = this.db.transaction(['outbox', 'nonces'], 'readwrite', { durability: 'strict' });
    try {
      if (event.result === 'GRANTED') {
        const key = nonceKeyOf(event);
        if (await tx.objectStore('nonces').get(key)) throw new NonceAlreadyUsedError(key);
        await tx.objectStore('nonces').add({ key, timeStep: event.qrTimeStep });
      }
      await tx.objectStore('outbox').add({ eventId: event.eventId, event, enqueuedAt: this.now() });
      await tx.done;
    } catch (err) {
      try {
        tx.abort();
      } catch {
        // giao dịch đã tự hủy
      }
      await tx.done.catch(() => undefined);
      throw err;
    }
  }

  /** Lô cũ nhất theo thứ tự ghi, tối đa 100 (giới hạn của events:batch). */
  async peekBatch(limit = MAX_BATCH): Promise<OutboxRecord[]> {
    const out: OutboxRecord[] = [];
    let cursor = await this.db.transaction('outbox').store.openCursor();
    while (cursor && out.length < Math.min(limit, MAX_BATCH)) {
      out.push(cursor.value);
      cursor = await cursor.continue();
    }
    return out;
  }

  count(): Promise<number> {
    return this.db.count('outbox');
  }

  /**
   * Áp kết quả của events:batch: xóa accepted ∪ duplicates ∪ rejected, ghi log rejected.
   * eventId không có trong kết quả thì giữ lại để lần sau gửi tiếp.
   */
  async acknowledge(result: BatchResult): Promise<AckSummary> {
    const rejectedById = new Map(result.rejected.map((r) => [r.eventId, r]));
    const ids = new Set([...result.accepted, ...result.duplicates, ...rejectedById.keys()]);

    const tx = this.db.transaction(['outbox', 'rejectedLog'], 'readwrite');
    const byEventId = tx.objectStore('outbox').index('eventId');
    let removed = 0;
    let rejected = 0;
    for (const eventId of ids) {
      const seq = await byEventId.getKey(eventId);
      if (seq === undefined) continue;
      const rej = rejectedById.get(eventId);
      if (rej) {
        const record = await tx.objectStore('outbox').get(seq);
        const log: RejectedLogRecord = { event: record!.event, type: rej.type, detail: rej.detail, rejectedAt: this.now() };
        await tx.objectStore('rejectedLog').add(log);
        console.warn('[outbox] edge từ chối sự kiện', eventId, rej.type, rej.detail);
        rejected++;
      }
      await tx.objectStore('outbox').delete(seq);
      removed++;
    }
    await tx.done;
    return { removed, rejected };
  }

  /** Xóa nonce có timeStep < nowStep − 1 (mã đó đã hết hạn ở bước 4). */
  async purgeNonces(nowStep: number): Promise<number> {
    const tx = this.db.transaction('nonces', 'readwrite');
    let n = 0;
    let cursor = await tx.store.index('timeStep').openCursor(IDBKeyRange.upperBound(nowStep - 1, true));
    while (cursor) {
      await cursor.delete();
      n++;
      cursor = await cursor.continue();
    }
    await tx.done;
    return n;
  }

  rejectedLog(): Promise<RejectedLogRecord[]> {
    return this.db.getAll('rejectedLog');
  }
}
