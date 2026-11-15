
import jsQR from "jsqr";

export interface QrCameraOptions {
  video: HTMLVideoElement;
  onCode: (code: string) => void;
  onError?: (error: Error) => void;
}

export async function startQrCamera({
  video,
  onCode,
  onError,
}: QrCameraOptions): Promise<() => void> {
  if (!navigator.mediaDevices?.getUserMedia) {
    throw new Error("Trình duyệt không hỗ trợ truy cập camera.");
  }

  const stream = await navigator.mediaDevices.getUserMedia({
    audio: false,
    video: {
      facingMode: { ideal: "environment" },
      width: { ideal: 1280 },
      height: { ideal: 720 },
    },
  });

  video.srcObject = stream;
  video.playsInline = true;
  video.muted = true;

  try {
    await video.play();
  } catch (error) {
    stream.getTracks().forEach((track) => track.stop());
    throw error;
  }

  const canvas = document.createElement("canvas");
  const context = canvas.getContext("2d", {
    willReadFrequently: true,
  });

  if (!context) {
    stream.getTracks().forEach((track) => track.stop());
    throw new Error("Không thể khởi tạo bộ xử lý hình ảnh.");
  }

  let animationFrame = 0;
  let stopped = false;
  let pausedUntil = 0;

  const scanFrame = () => {
    if (stopped) return;

    if (
      video.readyState >= HTMLMediaElement.HAVE_ENOUGH_DATA &&
      video.videoWidth > 0 &&
      video.videoHeight > 0 &&
      Date.now() >= pausedUntil
    ) {
      const scale = Math.min(1, 960 / video.videoWidth);

      canvas.width = Math.round(video.videoWidth * scale);
      canvas.height = Math.round(video.videoHeight * scale);

      context.drawImage(video, 0, 0, canvas.width, canvas.height);

      const image = context.getImageData(
        0,
        0,
        canvas.width,
        canvas.height,
      );

      const result = jsQR(
        image.data,
        image.width,
        image.height,
        { inversionAttempts: "dontInvert" },
      );

      if (result?.data) {
        pausedUntil = Date.now() + 1500;

        try {
          onCode(result.data);
        } catch (error) {
          onError?.(
            error instanceof Error
              ? error
              : new Error("Không xử lý được mã QR."),
          );
        }
      }
    }

    animationFrame = requestAnimationFrame(scanFrame);
  };

  animationFrame = requestAnimationFrame(scanFrame);

  return () => {
    stopped = true;
    cancelAnimationFrame(animationFrame);
    stream.getTracks().forEach((track) => track.stop());
    video.srcObject = null;
  };
}
