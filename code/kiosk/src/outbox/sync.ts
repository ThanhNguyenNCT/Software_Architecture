// Đồng bộ outbox lên edge qua POST /api/kiosk/events:batch.
// - 5xx, 408, 429, timeout, mất mạng, 200 có body sai dạng → giữ nguyên lô, lần sau gửi lại.
// - 4xx còn lại (400 validation-failed/batch-too-large, 401, 403 khác kiosk-revoked, 404...) → `fatal`:
//   gửi lại lô y hệt vẫn lỗi, nên dừng và báo lên UI thay vì thử mãi làm kẹt cả outbox.
// - 403 kiosk-revoked → báo cho lớp trên để ngừng quét.

import type { Outbox } from './outbox';
import { PROBLEM_BASE, type AttendanceEvent, type BatchResult } from './types';

export type SendOutcome =
  | { kind: 'ok'; result: BatchResult }
  | { kind: 'kiosk-revoked' }
  /** Lỗi tạm thời (mạng, 5xx): giữ lô, thử lại sau. */
  | { kind: 'retry'; reason: string }
  /** Lỗi không tự hết khi gửi lại (4xx): giữ lô, ngừng đồng bộ, UI báo quản trị. */
  | { kind: 'fatal'; status: number; problemType?: string; detail?: string };

export type BatchSender = (events: AttendanceEvent[]) => Promise<SendOutcome>;

export interface HttpSenderOptions {
  /** Gốc của edge, ví dụ '' (cùng origin qua proxy) hoặc 'https://192.168.1.10'. */
  baseUrl: string;
  kioskKey: string;
  timeoutMs?: number;
  fetch?: typeof fetch;
}

export function createHttpBatchSender(opts: HttpSenderOptions): BatchSender {
  const doFetch = opts.fetch ?? globalThis.fetch.bind(globalThis);
  const timeoutMs = opts.timeoutMs ?? 10_000;
  return async (events) => {
    let res: Response;
    try {
      res = await doFetch(`${opts.baseUrl}/api/kiosk/events:batch`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Kiosk-Key': opts.kioskKey },
        body: JSON.stringify({ events }),
        signal: AbortSignal.timeout(timeoutMs),
      });
    } catch (err) {
      return { kind: 'retry', reason: `network: ${(err as Error).name}` };
    }
    if (res.status === 200) {
      const body: unknown = await res.json().catch(() => undefined);
      return isBatchResult(body) ? { kind: 'ok', result: body } : { kind: 'retry', reason: 'invalid body' };
    }
    if (res.status >= 400 && res.status < 500 && !RETRYABLE_4XX.has(res.status)) {
      const problem: { type?: unknown; detail?: unknown } = await res.json().catch(() => ({}));
      const problemType = typeof problem?.type === 'string' ? problem.type : undefined;
      if (res.status === 403 && problemType === `${PROBLEM_BASE}kiosk-revoked`) return { kind: 'kiosk-revoked' };
      const detail = typeof problem?.detail === 'string' ? problem.detail : undefined;
      console.error('[outbox] edge từ chối cả lô, ngừng đồng bộ', res.status, problemType, detail);
      return { kind: 'fatal', status: res.status, problemType, detail };
    }
    return { kind: 'retry', reason: `http ${res.status}` };
  };
}

/** 408 Request Timeout và 429 Too Many Requests: thử lại sau là đúng. */
const RETRYABLE_4XX = new Set([408, 429]);

const isStringArray = (v: unknown): v is string[] => Array.isArray(v) && v.every((x) => typeof x === 'string');

/** Body 200 phải đúng schema BatchResult; sai dạng thì không đụng tới outbox. */
export function isBatchResult(v: unknown): v is BatchResult {
  if (typeof v !== 'object' || v === null) return false;
  const r = v as Record<string, unknown>;
  return (
    isStringArray(r.accepted) &&
    isStringArray(r.duplicates) &&
    Array.isArray(r.rejected) &&
    r.rejected.every((x: unknown) => {
      if (typeof x !== 'object' || x === null) return false;
      const rej = x as Record<string, unknown>;
      return typeof rej.eventId === 'string' && typeof rej.type === 'string';
    })
  );
}

export type SyncResult =
  | { status: 'drained'; sent: number }
  | { status: 'kiosk-revoked'; sent: number }
  | { status: 'retry-later'; sent: number; reason: string }
  /** Lô đầu outbox bị edge từ chối cả lô (4xx). Đồng bộ dừng tới khi quản trị xử lý; UI phải hiện lỗi. */
  | { status: 'fatal'; sent: number; httpStatus: number; problemType?: string; detail?: string };

/** Gửi lần lượt từng lô cho tới khi outbox rỗng hoặc gặp lỗi. */
export async function syncOutbox(outbox: Outbox, send: BatchSender): Promise<SyncResult> {
  let sent = 0;
  for (;;) {
    const batch = await outbox.peekBatch();
    if (batch.length === 0) return { status: 'drained', sent };

    const outcome = await send(batch.map((r) => r.event));
    if (outcome.kind === 'kiosk-revoked') return { status: 'kiosk-revoked', sent };
    if (outcome.kind === 'retry') return { status: 'retry-later', sent, reason: outcome.reason };
    if (outcome.kind === 'fatal') {
      return { status: 'fatal', sent, httpStatus: outcome.status, problemType: outcome.problemType, detail: outcome.detail };
    }

    const { removed } = await outbox.acknowledge(outcome.result);
    sent += removed;
    // Edge trả 200 nhưng không nhắc eventId nào của lô: dừng để khỏi lặp vô hạn.
    if (removed === 0) return { status: 'retry-later', sent, reason: 'empty ack' };
  }
}

/** Gói `syncOutbox` để mỗi lúc chỉ có một lượt đồng bộ chạy (online event, timer, sau mỗi lượt quét). */
export function singleFlight(run: () => Promise<SyncResult>): () => Promise<SyncResult> {
  let inFlight: Promise<SyncResult> | undefined;
  return () => {
    inFlight ??= run().finally(() => {
      inFlight = undefined;
    });
    return inFlight;
  };
}
