import type { RefObject } from "react";
import { Camera } from "lucide-react";

const CORNERS = [
  "left-0 top-0 border-l-4 border-t-4 rounded-tl-xl",
  "right-0 top-0 border-r-4 border-t-4 rounded-tr-xl",
  "left-0 bottom-0 border-l-4 border-b-4 rounded-bl-xl",
  "right-0 bottom-0 border-r-4 border-b-4 rounded-br-xl",
];

// Khung camera: video + 4 góc trắng + vạch quét vàng (DESIGN-SYSTEM.md §6.1).
// Khi camera tắt, góc mờ 25% và không có vạch quét.
export function ScanViewfinder({
  videoRef,
  running,
  facingLabel,
}: {
  videoRef: RefObject<HTMLVideoElement | null>;
  running: boolean;
  facingLabel: string;
}) {
  return (
    <div className="relative min-h-[200px] flex-1 overflow-hidden [@media(orientation:portrait)]:h-[30dvh] [@media(orientation:portrait)]:flex-none rounded-xl bg-black shadow-raised ring-1 ring-kiosk-line sm:min-h-[320px]">
      <video
        ref={videoRef}
        autoPlay
        muted
        playsInline
        className="absolute inset-0 h-full w-full object-cover"
      />

      {/* Viền tối quanh khung giúp mắt tập trung vào giữa. */}
      <div
        className="pointer-events-none absolute inset-0 bg-[radial-gradient(ellipse_at_center,transparent_42%,rgb(0_0_0/0.55)_100%)]"
        aria-hidden="true"
      />

      {!running && (
        <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center gap-3 text-(color:--kiosk-sub)">
          <Camera className="size-10" strokeWidth={1.75} aria-hidden="true" />
          <p className="text-base">Camera sẽ hiển thị tại đây</p>
        </div>
      )}

      <div className="pointer-events-none absolute inset-0 flex items-center justify-center px-[11%] pb-[16%] pt-[10%]" aria-hidden="true">
        <div
          className={`relative aspect-square h-full max-w-full transition-opacity duration-(--dur-base) ${
            running ? "opacity-100" : "opacity-25"
          }`}
        >
          {CORNERS.map((position) => (
            <span
              key={position}
              className={`absolute size-[18%] border-kiosk-viewfinder drop-shadow-[0_0_6px_rgb(0_0_0/0.6)] ${position}`}
            />
          ))}
          {running && <span className="kiosk-scanline absolute inset-0" />}
        </div>
      </div>

      <span className="pointer-events-none absolute left-3 top-3 rounded-md bg-black/70 px-2.5 py-1 text-xs font-semibold text-kiosk-fg backdrop-blur-sm">
        {facingLabel}
      </span>

      <span className="pointer-events-none absolute inset-x-0 bottom-4 mx-auto w-fit rounded-full bg-black/70 px-4 py-1.5 text-sm text-kiosk-fg backdrop-blur-sm">
        Đặt mã QR vào giữa khung
      </span>
    </div>
  );
}
