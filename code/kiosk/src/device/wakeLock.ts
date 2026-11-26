// Giữ màn hình kiosk luôn sáng bằng Screen Wake Lock API (DESIGN-SYSTEM.md §6.1).
// Trình duyệt tự nhả khóa khi tab bị ẩn, nên xin lại khi tab hiện trở lại.
// Không hỗ trợ hoặc bị từ chối thì kiosk vẫn chạy bình thường, chỉ báo trạng thái.

export type WakeLockState = 'unsupported' | 'idle' | 'active' | 'denied';

interface SentinelLike {
  readonly released: boolean;
  release(): Promise<void>;
  addEventListener(type: 'release', listener: () => void): void;
}

interface WakeLockLike {
  request(type: 'screen'): Promise<SentinelLike>;
}

interface DocumentLike {
  readonly visibilityState: string;
  addEventListener(type: 'visibilitychange', listener: () => void): void;
  removeEventListener(type: 'visibilitychange', listener: () => void): void;
}

export interface ScreenWakeLockDeps {
  wakeLock?: WakeLockLike | null;
  document?: DocumentLike;
}

export interface ScreenWakeLock {
  /** Xin khóa và tự xin lại khi tab hiện trở lại. Không ném lỗi. */
  start(): Promise<WakeLockState>;
  /** Nhả khóa và ngừng tự xin lại. */
  stop(): Promise<void>;
  state(): WakeLockState;
  subscribe(listener: (state: WakeLockState) => void): () => void;
}

export function createScreenWakeLock(deps: ScreenWakeLockDeps = {}): ScreenWakeLock {
  const wakeLock =
    deps.wakeLock !== undefined
      ? deps.wakeLock
      : ((globalThis.navigator as { wakeLock?: WakeLockLike } | undefined)?.wakeLock ?? null);
  const doc = deps.document ?? (globalThis.document as DocumentLike | undefined);

  let current: WakeLockState = wakeLock ? 'idle' : 'unsupported';
  let sentinel: SentinelLike | null = null;
  let running = false;
  let pending: Promise<WakeLockState> | null = null;
  const listeners = new Set<(state: WakeLockState) => void>();

  const set = (next: WakeLockState) => {
    if (next === current) return;
    current = next;
    for (const l of listeners) l(next);
  };

  const acquire = (): Promise<WakeLockState> => {
    if (!wakeLock) return Promise.resolve(current);
    if (sentinel && !sentinel.released) return Promise.resolve(current);
    // Một lần xin tại một thời điểm (start và visibilitychange có thể trùng nhau).
    pending ??= (async () => {
      try {
        const s = await wakeLock.request('screen');
        if (!running) {
          await s.release();
          return current;
        }
        sentinel = s;
        s.addEventListener('release', () => {
          if (sentinel === s) {
            sentinel = null;
            if (current === 'active') set('idle');
          }
        });
        set('active');
      } catch {
        // NotAllowedError: tab ẩn, chế độ tiết kiệm pin hoặc chính sách trình duyệt.
        // Đã stop() trong lúc chờ thì giữ nguyên 'idle'.
        if (running) set('denied');
      } finally {
        pending = null;
      }
      return current;
    })();
    return pending;
  };

  const onVisibility = () => {
    if (running && doc?.visibilityState === 'visible') void acquire();
  };

  return {
    async start() {
      if (!wakeLock) return current;
      if (!running) {
        running = true;
        doc?.addEventListener('visibilitychange', onVisibility);
      }
      return acquire();
    },
    async stop() {
      if (!running) return;
      running = false;
      doc?.removeEventListener('visibilitychange', onVisibility);
      const s = sentinel;
      sentinel = null;
      if (s && !s.released) await s.release().catch(() => undefined);
      if (wakeLock) set('idle');
    },
    state: () => current,
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}
