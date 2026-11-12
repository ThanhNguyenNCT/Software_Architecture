// Đồng bộ outbox lên edge qua POST /api/kiosk/events:batch.
// Lỗi cả lô (4xx/5xx, timeout, mất mạng) → giữ nguyên lô, lần sau gửi lại.
// 403 kiosk-revoked → báo cho lớp trên để ngừng quét.

import type { Outbox } from './outbox';
import { PROBLEM_BASE, type AttendanceEvent, type BatchResult } from './types';

export type SendOutcome =
  | { kind: 'ok'; result: BatchResult }
  | { kind: 'kiosk-revoked' }
  /** Lỗi cả lô hoặc mất mạng: giữ lô, thử lại sau. */
  | { kind: 'retry'; reason: string };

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
      try {
        return { kind: 'ok', result: (await res.json()) as BatchResult };
      } catch {
        return { kind: 'retry', reason: 'invalid json' };
      }
    }
    if (res.status === 403) {
      const type = await res.json().then((p: { type?: string }) => p.type, () => undefined);
      if (type === `${PROBLEM_BASE}kiosk-revoked`) return { kind: 'kiosk-revoked' };
    }
    return { kind: 'retry', reason: `http ${res.status}` };
  };
}

export type SyncResult =
  | { status: 'drained'; sent: number }
  | { status: 'kiosk-revoked'; sent: number }
  | { status: 'retry-later'; sent: number; reason: string };

/** Gửi lần lượt từng lô cho tới khi outbox rỗng hoặc gặp lỗi. */
export async function syncOutbox(outbox: Outbox, send: BatchSender): Promise<SyncResult> {
  let sent = 0;
  for (;;) {
    const batch = await outbox.peekBatch();
    if (batch.length === 0) return { status: 'drained', sent };

    const outcome = await send(batch.map((r) => r.event));
    if (outcome.kind === 'kiosk-revoked') return { status: 'kiosk-revoked', sent };
    if (outcome.kind === 'retry') return { status: 'retry-later', sent, reason: outcome.reason };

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
