import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { startQrCamera } from './qrCamera';
import jsQR from 'jsqr';

vi.mock('jsqr', () => ({ default: vi.fn() }));

const mockedJsQr = vi.mocked(jsQR);

type Frame = FrameRequestCallback;

function setupCamera() {
  const frames: Frame[] = [];
  const trackStop = vi.fn();
  const stream = { getTracks: () => [{ stop: trackStop }] } as unknown as MediaStream;
  const context = {
    drawImage: vi.fn(),
    getImageData: vi.fn(() => ({ data: new Uint8ClampedArray(4), width: 1, height: 1 })),
  };
  const canvas = { width: 0, height: 0, getContext: vi.fn(() => context) };
  const video = {
    srcObject: null,
    playsInline: false,
    muted: false,
    readyState: 4,
    videoWidth: 640,
    videoHeight: 480,
    play: vi.fn(async () => undefined),
  } as unknown as HTMLVideoElement;

  vi.stubGlobal('HTMLMediaElement', { HAVE_ENOUGH_DATA: 4 });
  vi.stubGlobal('requestAnimationFrame', vi.fn((callback: Frame) => {
    frames.push(callback);
    return frames.length;
  }));
  vi.stubGlobal('cancelAnimationFrame', vi.fn());
  vi.stubGlobal('document', { createElement: vi.fn(() => canvas) });
  vi.stubGlobal('navigator', {
    mediaDevices: { getUserMedia: vi.fn(async () => stream) },
  });

  const nextFrame = () => {
    const frame = frames.shift();
    if (!frame) throw new Error('No animation frame queued');
    frame(0);
  };

  return { video, frames, nextFrame, trackStop };
}

beforeEach(() => {
  vi.restoreAllMocks();
  mockedJsQr.mockReset();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('startQrCamera', () => {
  it('uses the rear camera by default and the front camera when facing is user (?cam=front)', async () => {
    const { video } = setupCamera();
    const getUserMedia = vi.mocked(navigator.mediaDevices.getUserMedia);

    const stopRear = await startQrCamera({ video, onCode: () => true });
    stopRear();
    const stopFront = await startQrCamera({ video, onCode: () => true, facing: 'user' });
    stopFront();

    const facing = getUserMedia.mock.calls.map(
      ([constraints]) => ((constraints as MediaStreamConstraints).video as MediaTrackConstraints).facingMode,
    );
    expect(facing).toEqual([{ ideal: 'environment' }, { ideal: 'user' }]);
  });

  it('retries B on the next frame when onCode rejected it while A was being processed', async () => {
    const { video, nextFrame } = setupCamera();
    const busy = { current: false };
    const received: string[] = [];
    const onCode = vi.fn((code: string) => {
      received.push(code);
      if (code === 'A') {
        busy.current = true;
        return true;
      }
      if (busy.current) return false;
      return true;
    });

    mockedJsQr
      .mockReturnValueOnce({ data: 'A' } as ReturnType<typeof jsQR>)
      .mockReturnValueOnce({ data: 'B' } as ReturnType<typeof jsQR>)
      .mockReturnValueOnce({ data: 'B' } as ReturnType<typeof jsQR>);

    const stop = await startQrCamera({ video, onCode });
    nextFrame(); // A is accepted and the app becomes busy.
    nextFrame(); // B is rejected while A is still running; B must not be remembered.
    busy.current = false;
    nextFrame(); // B remains visible and must be offered again.

    expect(received).toEqual(['A', 'B', 'B']);
    expect(onCode).toHaveBeenCalledTimes(3);
    stop();
  });

  it('does not repeatedly submit a stationary QR, but allows it again after it leaves for 5 seconds', async () => {
    const { video, nextFrame } = setupCamera();
    const onCode = vi.fn(() => true);
    const now = vi.spyOn(Date, 'now');
    mockedJsQr
      .mockReturnValueOnce({ data: 'A' } as ReturnType<typeof jsQR>)
      .mockReturnValueOnce({ data: 'A' } as ReturnType<typeof jsQR>)
      .mockReturnValueOnce(null)
      .mockReturnValueOnce({ data: 'A' } as ReturnType<typeof jsQR>);

    const stop = await startQrCamera({ video, onCode });
    now.mockReturnValue(1_000);
    nextFrame(); // first A
    now.mockReturnValue(2_000);
    nextFrame(); // same A remains in view; ignored
    now.mockReturnValue(7_001);
    nextFrame(); // no QR for >= 5 seconds; reset remembered code
    now.mockReturnValue(7_002);
    nextFrame(); // A can now be accepted again

    expect(onCode).toHaveBeenCalledTimes(2);
    expect(onCode).toHaveBeenNthCalledWith(1, 'A');
    expect(onCode).toHaveBeenNthCalledWith(2, 'A');
    stop();
  });
});
