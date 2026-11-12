import { afterEach, beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import type { SyncResult } from '../outbox';
import type { RefreshResult, UsableConfig } from './config';
import { createKioskRuntime, type KioskRuntimeDeps } from './runtime';
import { createHttpHeartbeat, type Heartbeat } from './turnstile';

const T0 = Date.parse('2026-11-11T01:00:00Z');

describe('createKioskRuntime', () => {
  let usable: UsableConfig;
  let size: number;
  let refresh: Mock<() => Promise<RefreshResult>>;
  let sync: Mock<() => Promise<SyncResult>>;
  let heartbeat: Mock<(hb: Heartbeat) => Promise<void>>;
  let markKioskRevoked: Mock<() => Promise<void>>;
  let purgeNonces: Mock<(step: number) => Promise<number>>;

  beforeEach(() => {
    vi.useFakeTimers({ now: T0 });
    usable = { usable: true, keySet: { keys: [] }, revocations: { revokedEmployeeIds: [], revokedKeyVersions: [] } };
    size = 0;
    refresh = vi.fn(async (): Promise<RefreshResult> => 'refreshed');
    sync = vi.fn(async (): Promise<SyncResult> => {
      const sent = size;
      size = 0;
      return { status: 'drained', sent };
    });
    heartbeat = vi.fn(async () => undefined);
    markKioskRevoked = vi.fn(async () => {
      usable = { usable: false, reason: 'kiosk-revoked' };
    });
    purgeNonces = vi.fn(async () => 0);
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  const runtime = (extra: Partial<KioskRuntimeDeps> = {}) =>
    createKioskRuntime({
      config: { refresh, usable: () => usable, markKioskRevoked },
      outbox: { count: async () => size, purgeNonces },
      sync,
      heartbeat,
      ...extra,
    });

  it('start: làm mới, đồng bộ, heartbeat ngay; online sau khi edge trả lời', async () => {
    size = 2;
    const rt = runtime();
    await rt.start();
    expect(refresh).toHaveBeenCalledOnce();
    expect(sync).toHaveBeenCalledOnce();
    expect(purgeNonces).toHaveBeenCalledWith(Math.floor(T0 / 30_000));
    expect(heartbeat).toHaveBeenLastCalledWith({ online: true, outboxSize: 0, lastSyncAt: new Date(T0).toISOString() });
    expect(rt.status()).toMatchObject({ online: true, outboxSize: 0, lastSyncAt: T0, syncError: null });
    rt.stop();
  });

  it('timer: heartbeat 5 s, đồng bộ 30 s, làm mới 5 phút; stop dừng hết', async () => {
    const rt = runtime();
    await rt.start();
    await vi.advanceTimersByTimeAsync(5 * 60_000);
    expect(heartbeat).toHaveBeenCalledTimes(1 + 60);
    expect(sync).toHaveBeenCalledTimes(1 + 10);
    expect(refresh).toHaveBeenCalledTimes(1 + 1);
    rt.stop();
    await vi.advanceTimersByTimeAsync(10 * 60_000);
    expect(refresh).toHaveBeenCalledTimes(2);
  });

  it('mất mạng: online = false, giữ outboxSize và lastSyncAt cũ', async () => {
    size = 1;
    const rt = runtime();
    await rt.start();
    size = 3;
    sync.mockResolvedValue({ status: 'retry-later', sent: 0, reason: 'network: TimeoutError' });
    await vi.advanceTimersByTimeAsync(30_000);
    expect(rt.status()).toMatchObject({ online: false, outboxSize: 3, lastSyncAt: T0 });
    rt.stop();
  });

  it.each([
    ['http 503', false],
    ['http 500', false],
    ['invalid body', true],
    ['empty ack', true],
  ])('retry-later %s → online = %s', async (reason, online) => {
    sync.mockResolvedValue({ status: 'retry-later', sent: 0, reason });
    refresh.mockResolvedValue('failed');
    const rt = runtime();
    await rt.start();
    expect(rt.status().online).toBe(online);
    rt.stop();
  });

  it('lỗi cả lô (fatal) → syncError cho UI; hết khi đồng bộ cạn', async () => {
    sync.mockResolvedValueOnce({ status: 'fatal', sent: 0, httpStatus: 401, problemType: 'p/kiosk-unauthenticated' });
    const rt = runtime();
    await rt.start();
    expect(rt.status().syncError).toEqual({ httpStatus: 401, problemType: 'p/kiosk-unauthenticated', detail: undefined });
    await rt.requestSync();
    expect(rt.status().syncError).toBeNull();
    rt.stop();
  });

  it('đồng bộ báo kiosk-revoked → đánh dấu cấu hình, status hiện kiosk-revoked', async () => {
    sync.mockResolvedValue({ status: 'kiosk-revoked', sent: 0 });
    const rt = runtime();
    await rt.start();
    expect(markKioskRevoked).toHaveBeenCalled();
    expect(rt.status().config).toEqual({ usable: false, reason: 'kiosk-revoked' });
    rt.stop();
  });

  it('requestSync gọi chồng: chỉ một lượt chạy, thêm đúng một lượt sau', async () => {
    let release!: () => void;
    sync.mockImplementationOnce(
      () => new Promise<SyncResult>((resolve) => (release = () => resolve({ status: 'drained', sent: 0 }))),
    );
    const rt = runtime();
    const a = rt.requestSync();
    const b = rt.requestSync();
    const c = rt.requestSync();
    expect(sync).toHaveBeenCalledTimes(1);
    release();
    await Promise.all([a, b, c]);
    expect(sync).toHaveBeenCalledTimes(2);
  });

  it('sync ném lỗi → không làm hỏng runtime', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    sync.mockRejectedValueOnce(new Error('idb'));
    const rt = runtime();
    await expect(rt.requestSync()).resolves.toBeUndefined();
    await rt.requestSync();
    expect(sync).toHaveBeenCalledTimes(2);
  });

  it('nudge: làm mới rồi đồng bộ', async () => {
    const order: string[] = [];
    refresh.mockImplementation(async () => {
      order.push('refresh');
      return 'refreshed';
    });
    sync.mockImplementation(async () => {
      order.push('sync');
      return { status: 'drained', sent: 0 };
    });
    await runtime().nudge();
    expect(order).toEqual(['refresh', 'sync']);
  });

  it('subscribe chỉ báo khi trạng thái đổi; reportReachable cập nhật online', () => {
    const rt = runtime();
    const seen: boolean[] = [];
    const off = rt.subscribe((s) => seen.push(s.online));
    rt.reportReachable(true);
    rt.reportReachable(true);
    rt.reportReachable(false);
    off();
    rt.reportReachable(true);
    expect(seen).toEqual([true, false]);
  });

  it('cấu hình quá hạn theo thời gian hiện ra ở lần cập nhật kế tiếp', async () => {
    const rt = runtime();
    await rt.start();
    usable = { usable: false, reason: 'config-stale' };
    await vi.advanceTimersByTimeAsync(5_000);
    expect(rt.status().config).toEqual({ usable: false, reason: 'config-stale' });
    rt.stop();
  });
});

describe('createHttpHeartbeat', () => {
  it('POST đúng endpoint và body', async () => {
    const f = vi.fn(async () => new Response(null, { status: 204 }));
    const hb: Heartbeat = { online: false, outboxSize: 12, lastSyncAt: null };
    await createHttpHeartbeat({ baseUrl: 'http://localhost:8081', kioskId: 'BD-K01', fetch: f as unknown as typeof fetch })(hb);
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe('http://localhost:8081/gates/kiosks/BD-K01/heartbeat');
    expect(JSON.parse(init.body as string)).toEqual(hb);
  });

  it('mock tắt → không ném', async () => {
    const f = async () => {
      throw new TypeError('Failed to fetch');
    };
    const send = createHttpHeartbeat({ baseUrl: '', kioskId: 'k', fetch: f as unknown as typeof fetch });
    await expect(send({ online: true, outboxSize: 0, lastSyncAt: null })).resolves.toBeUndefined();
  });
});
