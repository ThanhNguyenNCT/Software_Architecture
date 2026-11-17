// Các việc chạy nền của kiosk, không phụ thuộc React:
// - làm mới keyset + danh sách thu hồi mỗi 5 phút (qr-format.md "Tuổi cấu hình");
// - đồng bộ outbox định kỳ, ngay sau mỗi lượt quét (`requestSync`) và khi có mạng lại (`nudge`);
// - heartbeat mỗi 5 s cho trang mô phỏng (turnstile-mock.yaml).
// UI đọc `status()` và đăng ký `subscribe()` để hiện online/offline, số sự kiện chờ, lỗi đồng bộ.

import type { Outbox, SyncResult } from '../outbox';
import type { RefreshResult, UsableConfig } from './config';
import { REFRESH_INTERVAL_MS } from './config';
import type { HeartbeatSender } from './turnstile';

export const SYNC_INTERVAL_MS = 30_000;
export const HEARTBEAT_INTERVAL_MS = 5_000;

export interface KioskStatus {
  /** Lần gần nhất gọi edge có nhận được phản hồi (không phải lỗi mạng/timeout/5xx). */
  online: boolean;
  outboxSize: number;
  /** Lần cuối edge xác nhận ít nhất một sự kiện (epoch ms), null nếu chưa từng. */
  lastSyncAt: number | null;
  /** Kiosk có quét được không; lý do nếu không. */
  config: { usable: true } | { usable: false; reason: 'kiosk-revoked' | 'config-stale' };
  /**
   * Edge từ chối cả lô (4xx): đồng bộ dừng (timer và `requestSync` không gửi lại) tới khi quản trị
   * bấm thử lại (`retrySync`) hoặc có mạng lại (`nudge`). UI phải hiện "báo quản trị".
   */
  syncError: { httpStatus: number; problemType?: string; detail?: string } | null;
}

export interface KioskRuntimeDeps {
  config: { refresh(): Promise<RefreshResult>; usable(): UsableConfig; markKioskRevoked(): Promise<void> };
  outbox: Pick<Outbox, 'count' | 'purgeNonces'>;
  /** `syncOutbox` đã gói sẵn sender, ví dụ `() => syncOutbox(outbox, sender)`. Runtime tự chặn chạy chồng. */
  sync: () => Promise<SyncResult>;
  heartbeat?: HeartbeatSender;
  now?: () => number;
  refreshIntervalMs?: number;
  syncIntervalMs?: number;
  heartbeatIntervalMs?: number;
}

export interface KioskRuntime {
  start(): Promise<void>;
  stop(): void;
  /**
   * Gọi sau mỗi lần ghi outbox (truyền vào `ScannerDeps.onEnqueued`). Bỏ qua khi đồng bộ đang dừng
   * vì `fatal` hoặc kiosk đã bị thu hồi.
   */
  requestSync(): Promise<void>;
  /** Nút "thử lại" cho quản trị: gỡ trạng thái dừng sau `fatal` rồi đồng bộ ngay. */
  retrySync(): Promise<void>;
  /** Có mạng lại (sự kiện `online` của trình duyệt): gỡ trạng thái dừng, làm mới cấu hình rồi đồng bộ ngay. */
  nudge(): Promise<void>;
  /** Báo kết quả gọi edge từ chỗ khác (ví dụ scan-claims offline). */
  reportReachable(online: boolean): void;
  status(): KioskStatus;
  subscribe(listener: (s: KioskStatus) => void): () => void;
}

/** retry-later vì mạng/timeout/5xx là offline; các kết quả khác nghĩa là edge đã trả lời. */
function reachedEdge(r: SyncResult): boolean {
  if (r.status !== 'retry-later') return true;
  return !(r.reason.startsWith('network') || /^http 5\d\d$/.test(r.reason));
}

export function createKioskRuntime(deps: KioskRuntimeDeps): KioskRuntime {
  const now = deps.now ?? Date.now;
  const timers: ReturnType<typeof setInterval>[] = [];
  const listeners = new Set<(s: KioskStatus) => void>();

  let state: KioskStatus = {
    online: false,
    outboxSize: 0,
    lastSyncAt: null,
    config: toConfigStatus(deps.config.usable()),
    syncError: null,
  };

  function update(patch: Partial<KioskStatus>) {
    const next = { ...state, ...patch, config: toConfigStatus(deps.config.usable()) };
    const changed = (Object.keys(next) as (keyof KioskStatus)[]).some((k) => JSON.stringify(next[k]) !== JSON.stringify(state[k]));
    state = next;
    if (changed) for (const l of listeners) l(state);
  }

  async function countOutbox(): Promise<number> {
    try {
      return await deps.outbox.count();
    } catch {
      return state.outboxSize;
    }
  }

  // Gặp `fatal` thì gửi lại cũng vẫn lỗi; dừng hẳn tới khi `retrySync` hoặc `nudge`.
  let halted = false;

  // Một lượt đồng bộ tại một thời điểm; yêu cầu tới giữa chừng sẽ chạy thêm đúng một lượt sau đó
  // để không bỏ sót sự kiện vừa ghi.
  let inFlight: Promise<void> | undefined;
  let again = false;
  function requestSync(): Promise<void> {
    if (halted) return inFlight ?? Promise.resolve();
    // Khóa API đã bị thu hồi: gửi cũng bị 403. Refresh vẫn chạy để phát hiện khi kiosk được cấp lại.
    const c = deps.config.usable();
    if (!c.usable && c.reason === 'kiosk-revoked') return inFlight ?? Promise.resolve();
    if (inFlight) {
      again = true;
      return inFlight;
    }
    inFlight = (async () => {
      do {
        again = false;
        await syncOnce();
      } while (again && !halted);
    })().finally(() => {
      inFlight = undefined;
    });
    return inFlight;
  }

  async function syncOnce() {
    let result: SyncResult;
    try {
      result = await deps.sync();
    } catch (err) {
      console.error('[runtime] đồng bộ lỗi', err);
      update({ outboxSize: await countOutbox() });
      return;
    }
    let syncError = state.syncError;
    switch (result.status) {
      case 'fatal':
        halted = true;
        syncError = { httpStatus: result.httpStatus, problemType: result.problemType, detail: result.detail };
        break;
      case 'drained':
        syncError = null;
        break;
      case 'kiosk-revoked':
        try {
          await deps.config.markKioskRevoked();
        } catch (err) {
          console.error('[runtime] không lưu được trạng thái kiosk bị thu hồi', err);
        }
        break;
      case 'retry-later':
        break;
      default:
        assertNever(result);
    }
    update({
      online: reachedEdge(result),
      lastSyncAt: result.sent > 0 ? now() : state.lastSyncAt,
      syncError,
      outboxSize: await countOutbox(),
    });
  }

  // Làm mới chạy chồng thì lượt về sau có thể ghi đè dữ liệu cũ lên dữ liệu mới (ví dụ xóa cờ
  // kioskRevoked), nên các lời gọi trùng nhau dùng chung một lượt.
  let refreshing: Promise<void> | undefined;
  function refresh(): Promise<void> {
    refreshing ??= refreshOnce().finally(() => {
      refreshing = undefined;
    });
    return refreshing;
  }

  async function refreshOnce() {
    let r: RefreshResult;
    try {
      r = await deps.config.refresh();
    } catch (err) {
      console.error('[runtime] làm mới cấu hình lỗi', err);
      r = 'failed';
    }
    // Dọn nonce hết hạn sau mỗi lần làm mới (rẻ, không cần timer riêng).
    try {
      await deps.outbox.purgeNonces(Math.floor(now() / 30_000));
    } catch (err) {
      console.warn('[runtime] dọn nonce hết hạn lỗi', err);
    }
    update(r === 'refreshed' || r === 'kiosk-revoked' ? { online: true } : {});
  }

  async function beat() {
    if (!deps.heartbeat) return;
    const outboxSize = await countOutbox();
    update({ outboxSize });
    try {
      await deps.heartbeat({
        online: state.online,
        outboxSize,
        lastSyncAt: state.lastSyncAt === null ? null : new Date(state.lastSyncAt).toISOString(),
      });
    } catch (err) {
      console.warn('[runtime] heartbeat lỗi', err);
    }
  }

  function resume() {
    halted = false;
  }

  return {
    async start() {
      if (timers.length) return;
      timers.push(
        setInterval(() => void refresh(), deps.refreshIntervalMs ?? REFRESH_INTERVAL_MS),
        setInterval(() => void requestSync(), deps.syncIntervalMs ?? SYNC_INTERVAL_MS),
      );
      if (deps.heartbeat) timers.push(setInterval(() => void beat(), deps.heartbeatIntervalMs ?? HEARTBEAT_INTERVAL_MS));
      update({ outboxSize: await countOutbox() });
      await refresh();
      await requestSync();
      await beat();
    },
    stop() {
      for (const t of timers.splice(0)) clearInterval(t);
    },
    requestSync,
    async retrySync() {
      resume();
      await requestSync();
    },
    async nudge() {
      resume();
      await refresh();
      await requestSync();
    },
    reportReachable(online) {
      update({ online });
    },
    status: () => state,
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}

function toConfigStatus(c: UsableConfig): KioskStatus['config'] {
  return c.usable ? { usable: true } : { usable: false, reason: c.reason };
}

function assertNever(x: never): never {
  throw new Error(`SyncResult chưa xử lý: ${JSON.stringify(x)}`);
}
