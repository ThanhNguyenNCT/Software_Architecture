import { describe, expect, it, vi } from 'vitest';
import { createScreenWakeLock } from './wakeLock';

class FakeSentinel {
  released = false;
  private listeners: (() => void)[] = [];
  addEventListener(_: 'release', l: () => void) {
    this.listeners.push(l);
  }
  async release() {
    if (this.released) return;
    this.released = true;
    this.listeners.forEach((l) => l());
  }
}

function fakes() {
  const sentinels: FakeSentinel[] = [];
  const wakeLock = {
    request: vi.fn(async (_: 'screen') => {
      const s = new FakeSentinel();
      sentinels.push(s);
      return s;
    }),
  };
  const handlers = new Set<() => void>();
  const document = {
    visibilityState: 'visible',
    addEventListener: (_: 'visibilitychange', l: () => void) => handlers.add(l),
    removeEventListener: (_: 'visibilitychange', l: () => void) => handlers.delete(l),
  };
  const setVisibility = (v: 'visible' | 'hidden') => {
    document.visibilityState = v;
    handlers.forEach((l) => l());
  };
  return { wakeLock, document, sentinels, handlers, setVisibility };
}

const flush = () => new Promise((r) => setTimeout(r, 0));

describe('createScreenWakeLock', () => {
  it('trình duyệt không hỗ trợ → unsupported, start không ném lỗi', async () => {
    const lock = createScreenWakeLock({ wakeLock: null, document: fakes().document });
    expect(await lock.start()).toBe('unsupported');
    await lock.stop();
    expect(lock.state()).toBe('unsupported');
  });

  it('start xin khóa màn hình → active', async () => {
    const f = fakes();
    const lock = createScreenWakeLock(f);
    expect(lock.state()).toBe('idle');
    expect(await lock.start()).toBe('active');
    expect(f.wakeLock.request).toHaveBeenCalledWith('screen');
  });

  it('gọi start nhiều lần không xin trùng', async () => {
    const f = fakes();
    const lock = createScreenWakeLock(f);
    await Promise.all([lock.start(), lock.start()]);
    await lock.start();
    expect(f.wakeLock.request).toHaveBeenCalledTimes(1);
  });

  it('tab ẩn làm trình duyệt nhả khóa → idle; tab hiện lại → xin lại → active', async () => {
    const f = fakes();
    const lock = createScreenWakeLock(f);
    const seen: string[] = [];
    lock.subscribe((s) => seen.push(s));
    await lock.start();

    f.setVisibility('hidden');
    await f.sentinels[0].release(); // trình duyệt tự nhả
    expect(lock.state()).toBe('idle');

    f.setVisibility('visible');
    await flush();
    expect(lock.state()).toBe('active');
    expect(f.wakeLock.request).toHaveBeenCalledTimes(2);
    expect(seen).toEqual(['active', 'idle', 'active']);
  });

  it('bị từ chối → denied, không ném lỗi; lần hiện tab sau thử lại', async () => {
    const f = fakes();
    f.wakeLock.request.mockRejectedValueOnce(new DOMException('no', 'NotAllowedError'));
    const lock = createScreenWakeLock(f);
    expect(await lock.start()).toBe('denied');

    f.setVisibility('visible');
    await flush();
    expect(lock.state()).toBe('active');
  });

  it('stop nhả khóa và ngừng tự xin lại', async () => {
    const f = fakes();
    const lock = createScreenWakeLock(f);
    await lock.start();
    await lock.stop();
    expect(f.sentinels[0].released).toBe(true);
    expect(lock.state()).toBe('idle');
    expect(f.handlers.size).toBe(0);

    f.setVisibility('visible');
    await flush();
    expect(f.wakeLock.request).toHaveBeenCalledTimes(1);
  });

  it('stop trong lúc đang chờ xin khóa → khóa nhận về được nhả ngay', async () => {
    const f = fakes();
    let resolve!: (s: FakeSentinel) => void;
    f.wakeLock.request.mockImplementationOnce(() => new Promise((r) => (resolve = r)));
    const lock = createScreenWakeLock(f);
    const started = lock.start();
    await lock.stop();
    const s = new FakeSentinel();
    resolve(s);
    await started;
    expect(s.released).toBe(true);
    expect(lock.state()).toBe('idle');
  });

  it('stop trong lúc đang chờ xin khóa mà bị từ chối → vẫn idle, không chuyển denied', async () => {
    const f = fakes();
    let reject!: (e: unknown) => void;
    f.wakeLock.request.mockImplementationOnce(() => new Promise((_, r) => (reject = r)));
    const lock = createScreenWakeLock(f);
    const started = lock.start();
    await lock.stop();
    reject(new DOMException('no', 'NotAllowedError'));
    await started;
    expect(lock.state()).toBe('idle');
  });

  it('bỏ subscribe thì không còn nhận trạng thái', async () => {
    const f = fakes();
    const lock = createScreenWakeLock(f);
    const l = vi.fn();
    const off = lock.subscribe(l);
    off();
    await lock.start();
    expect(l).not.toHaveBeenCalled();
  });
});
