
import jsQR from "jsqr";

export interface QrCameraOptions {
  video: HTMLVideoElement;
  onCode: (code: string) => boolean;
  onError?: (error: Error) => void;
  /** Camera sau (`environment`, mặc định) hoặc trước (`user`), lấy từ `?cam=`. */
  facing?: "environment" | "user";
}

// Chờ QR biến mất ít nhất 5 giây trước khi cho phép đọc lại cùng mã.
const QR_RESET_DELAY_MS = 5000;

export async function startQrCamera({
  video,
  onCode,
  onError,
  facing = "environment",
}: QrCameraOptions): Promise<() => void> {
  if (!navigator.mediaDevices?.getUserMedia) {
    throw new Error("Trình duyệt không hỗ trợ truy cập camera.");
  }

  const stream = await navigator.mediaDevices.getUserMedia({
    audio: false,
    video: {
      facingMode: { ideal: facing },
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
    video.srcObject = null;
    throw error;
  }

  const canvas = document.createElement("canvas");
  const context = canvas.getContext("2d", {
    willReadFrequently: true,
  });

  if (!context) {
    stream.getTracks().forEach((track) => track.stop());
    video.srcObject = null;
    throw new Error("Không thể khởi tạo bộ xử lý hình ảnh.");
  }

  let animationFrame = 0;
  let stopped = false;

  // Theo dõi mã QR gần nhất để tránh gửi lặp khi QR vẫn nằm trước camera.
  let lastDetectedCode: string | null = null;
  let lastSeenAt = 0;

  const scanFrame = () => {
    if (stopped) return;

    if (
      video.readyState >= HTMLMediaElement.HAVE_ENOUGH_DATA &&
      video.videoWidth > 0 &&
      video.videoHeight > 0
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

      const now = Date.now();

      if (result?.data) {
        const detectedCode = result.data;

        // Ghi nhận thời điểm QR được nhìn thấy gần nhất.
        lastSeenAt = now;

        // Chỉ đánh dấu đã nhận diện khi tầng xử lý chấp nhận mã.
        // Nếu đang bận, giữ mã ở trạng thái chưa nhận để thử lại ở frame sau.
        if (detectedCode !== lastDetectedCode) {
          try {
            const accepted = onCode(detectedCode);
            if (accepted) {
              lastDetectedCode = detectedCode;
            }
          } catch (error) {
            onError?.(
              error instanceof Error
                ? error
                : new Error("Không xử lý được mã QR."),
            );
          }
        }
      } else if (
        lastDetectedCode !== null &&
        now - lastSeenAt >= QR_RESET_DELAY_MS
      ) {
        // QR đã biến mất đủ 5 giây: cho phép đọc lại mã đó.
        lastDetectedCode = null;
        lastSeenAt = 0;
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
