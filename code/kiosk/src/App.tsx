
import { useCallback, useEffect, useRef, useState } from "react";
import {
  Camera,
  CameraOff,
  CheckCircle2,
  CircleAlert,
  Loader2,
  ShieldCheck,
  Wifi,
  WifiOff,
} from "lucide-react";

import { startQrCamera } from "./camera/qrCamera";
import {
  ConfigStore,
  createHttpScanClaimer,
  createHttpTurnstile,
  createScanner,
} from "./scan";
import {
  createHttpBatchSender,
  openKioskDb,
  Outbox,
  singleFlight,
  syncOutbox,
} from "./outbox";

type Direction = "IN" | "OUT";

type ScanMessage = {
  title: string;
  detail: string;
  success: boolean;
};

export default function App() {
  const videoRef = useRef<HTMLVideoElement>(null);
  const stopCameraRef = useRef<(() => void) | null>(null);
  const scannerRef = useRef<ReturnType<typeof createScanner> | null>(null);
  const syncRef = useRef<(() => Promise<unknown>) | null>(null);
  const scanningRef = useRef(false);

  const [initialized, setInitialized] = useState(false);
  const [cameraRunning, setCameraRunning] = useState(false);
  const [loading, setLoading] = useState(false);
  const [online, setOnline] = useState(navigator.onLine);
  const [outboxCount, setOutboxCount] = useState(0);
  const [status, setStatus] = useState("Đang khởi tạo kiosk...");
  const [error, setError] = useState("");
  const [scanMessage, setScanMessage] = useState<ScanMessage | null>(null);

  const stopCamera = useCallback(() => {
    stopCameraRef.current?.();
    stopCameraRef.current = null;
    scanningRef.current = false;
    setCameraRunning(false);
  }, []);

  const updateOutboxCount = useCallback(async (outbox: Outbox) => {
    setOutboxCount(await outbox.count());
  }, []);

  // Khởi tạo backend và các module chấm công.
  // Nếu backend chưa cấu hình, camera vẫn có thể hoạt động độc lập.
  useEffect(() => {
    let disposed = false;
    let db: Awaited<ReturnType<typeof openKioskDb>> | null = null;
    let refreshInterval: ReturnType<typeof setInterval> | undefined;

    const initialize = async () => {
      try {
        const kioskKey = import.meta.env.VITE_KIOSK_KEY?.trim() ?? "";
        const gateId = import.meta.env.VITE_GATE_ID?.trim() ?? "";
        const directionValue = import.meta.env.VITE_DIRECTION?.trim() ?? "IN";

        if (
          !kioskKey ||
          !gateId ||
          kioskKey === "YOUR_KIOSK_KEY" ||
          gateId === "YOUR_GATE_ID"
        ) {
          throw new Error(
            "Bạn cần cấu hình VITE_KIOSK_KEY và VITE_GATE_ID trong file .env.local.",
          );
        }

        if (directionValue !== "IN" && directionValue !== "OUT") {
          throw new Error("VITE_DIRECTION chỉ được phép là IN hoặc OUT.");
        }

        const direction = directionValue as Direction;

        db = await openKioskDb();
        const outbox = new Outbox(db);

        const config = await ConfigStore.load(db, {
          baseUrl: "",
          kioskKey,
        });

        const turnstile = createHttpTurnstile({
          baseUrl: "",
        });

        const claim = createHttpScanClaimer({
          baseUrl: "",
          kioskKey,
        });

        const sender = createHttpBatchSender({
          baseUrl: "",
          kioskKey,
        });

        const sync = singleFlight(() => syncOutbox(outbox, sender));
        syncRef.current = sync;

        const refreshResult = await config.refresh();

        if (disposed) return;

        if (refreshResult === "kiosk-revoked") {
          setStatus("Thiết bị kiosk đã bị thu hồi.");
        } else if (config.usable().usable) {
          setStatus("Kiosk đã sẵn sàng.");
        } else {
          setStatus(
            "Chưa có cấu hình xác thực hợp lệ. Kiểm tra kết nối backend.",
          );
        }

        const scanner = createScanner({
          gateId,
          direction,
          config,
          outbox,
          claim,
          turnstile,
          onEnqueued: () => {
            void updateOutboxCount(outbox);
            void sync();
          },
        });

        scannerRef.current = scanner;

        await updateOutboxCount(outbox);

        if (disposed) return;

        setInitialized(true);

        refreshInterval = setInterval(async () => {
          const result = await config.refresh();

          if (disposed) return;

          if (result === "kiosk-revoked") {
            setStatus("Thiết bị kiosk đã bị thu hồi.");
            stopCamera();
          } else if (config.usable().usable) {
            setStatus("Kiosk đã sẵn sàng.");
          } else {
            setStatus("Cấu hình xác thực đã hết hạn hoặc không hợp lệ.");
          }
        }, 5 * 60_000);

        if (navigator.onLine) {
          void sync();
        }
      } catch (err) {
        if (!disposed) {
          setError(
            err instanceof Error
              ? err.message
              : "Không thể khởi tạo kiosk.",
          );
          setStatus("Backend chưa sẵn sàng.");
        }
      }
    };

    void initialize();

    const handleOnline = () => {
      setOnline(true);
      void syncRef.current?.();
    };

    const handleOffline = () => {
      setOnline(false);
    };

    window.addEventListener("online", handleOnline);
    window.addEventListener("offline", handleOffline);

    return () => {
      disposed = true;

      window.removeEventListener("online", handleOnline);
      window.removeEventListener("offline", handleOffline);

      if (refreshInterval) {
        clearInterval(refreshInterval);
      }

      stopCameraRef.current?.();
      stopCameraRef.current = null;
      scannerRef.current = null;
      syncRef.current = null;
      db?.close();
    };
  }, [stopCamera, updateOutboxCount]);

  // Bật camera độc lập với trạng thái backend.
  const handleStartCamera = async () => {
    if (!videoRef.current || cameraRunning || loading) return;

    setError("");
    setScanMessage(null);
    setLoading(true);

    try {
      const stop = await startQrCamera({
        video: videoRef.current,

        onCode: (code) => {
          if (scanningRef.current) return;

          const scanner = scannerRef.current;

          // Backend chưa sẵn sàng:
          // Chỉ đọc và hiển thị nội dung QR, không ghi nhận chấm công.
          if (!scanner || !initialized) {
            setScanMessage({
              title: "Đã đọc được mã QR",
              detail: `Nội dung: ${code}`,
              success: true,
            });
            return;
          }

          scanningRef.current = true;

          setScanMessage({
            title: "Đang xác minh mã QR...",
            detail: "Vui lòng giữ nguyên mã QR trong giây lát.",
            success: false,
          });

          void scanner(code)
            .then(async (result) => {
              if (result.outcome === "granted") {
                setScanMessage({
                  title: result.gateOpened
                    ? "Chấm công thành công"
                    : "Đã ghi nhận chấm công",
                  detail: result.gateOpened
                    ? `Nhân viên ${result.event.employeeId} · ${
                        result.event.direction === "IN" ? "Vào" : "Ra"
                      }`
                    : "Không nhận được xác nhận mở cổng. Sự kiện vẫn được lưu.",
                  success: true,
                });
              } else if (result.outcome === "denied") {
                setScanMessage({
                  title: "Không thể xác nhận mã QR",
                  detail: `Lý do: ${result.reason}`,
                  success: false,
                });
              } else {
                setScanMessage({
                  title: "Kiosk tạm thời không thể quét",
                  detail: `Lý do: ${result.reason}`,
                  success: false,
                });
              }
            })
            .catch((err: unknown) => {
              setScanMessage({
                title: "Có lỗi khi xử lý mã QR",
                detail:
                  err instanceof Error
                    ? err.message
                    : "Lỗi không xác định.",
                success: false,
              });
            })
            .finally(() => {
              scanningRef.current = false;
            });
        },

        onError: (err) => {
          setError(err.message);
        },
      });

      stopCameraRef.current = stop;
      setCameraRunning(true);

      setStatus(
        initialized
          ? "Kiosk đã sẵn sàng."
          : "Camera đang hoạt động ở chế độ kiểm thử QR.",
      );
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Không thể khởi động camera.",
      );
    } finally {
      setLoading(false);
    }
  };

  return (
    <main className="min-h-screen bg-bg px-5 py-8 text-fg sm:px-8">
      <div className="mx-auto flex min-h-[calc(100vh-4rem)] w-full max-w-3xl flex-col">
        <header className="flex items-center justify-between border-b border-line pb-5">
          <div>
            <p className="text-sm font-semibold tracking-[0.18em] text-accent-ink">
              TMC · ATTENDANCE
            </p>
            <h1 className="mt-1 text-2xl font-bold">Kiosk chấm công</h1>
          </div>

          <div className="flex items-center gap-2 rounded-full border border-line bg-surface px-3 py-2 text-xs">
            {online ? (
              <Wifi className="h-4 w-4 text-ok" />
            ) : (
              <WifiOff className="h-4 w-4 text-warn" />
            )}
            {online ? "Online" : "Offline"}
          </div>
        </header>

        <section className="my-auto py-8">
          <div className="mx-auto flex max-w-xl flex-col items-center text-center">
            <div className="mb-5 flex h-16 w-16 items-center justify-center rounded-xl border border-line bg-surface">
              <Camera className="h-9 w-9 text-accent-ink" />
            </div>

            <p className="text-sm font-semibold uppercase tracking-widest text-subtle">
              Kiosk nội bộ
            </p>

            <h2 className="mt-3 text-3xl font-bold leading-tight sm:text-4xl">
              Quét mã QR chấm công
            </h2>

            <p className="mt-3 text-sm text-muted">{status}</p>

            <div className="mt-6 w-full overflow-hidden rounded-xl border border-line bg-black">
              <video
                ref={videoRef}
                autoPlay
                muted
                playsInline
                className="aspect-video w-full object-cover"
              />
            </div>

            <div className="mt-4 flex w-full flex-col gap-3 sm:flex-row">
              <button
                type="button"
                onClick={handleStartCamera}
                disabled={cameraRunning || loading}
                className="flex flex-1 items-center justify-center gap-2 rounded-lg bg-accent-ink px-5 py-3 font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50"
              >
                {loading ? (
                  <Loader2 className="h-5 w-5 animate-spin" />
                ) : (
                  <Camera className="h-5 w-5" />
                )}
                Bật camera
              </button>

              <button
                type="button"
                onClick={stopCamera}
                disabled={!cameraRunning}
                className="flex flex-1 items-center justify-center gap-2 rounded-lg border border-line bg-surface px-5 py-3 font-semibold disabled:cursor-not-allowed disabled:opacity-50"
              >
                <CameraOff className="h-5 w-5" />
                Tắt camera
              </button>
            </div>

            {error && (
              <div className="mt-4 flex w-full items-start gap-2 rounded-lg bg-warn-soft p-4 text-left text-sm text-warn">
                <CircleAlert className="mt-0.5 h-5 w-5 shrink-0" />
                <p>{error}</p>
              </div>
            )}

            {scanMessage && (
              <div
                className={`mt-4 flex w-full items-start gap-3 rounded-lg border p-4 text-left ${
                  scanMessage.success
                    ? "border-line bg-surface"
                    : "border-line bg-warn-soft"
                }`}
              >
                {scanMessage.success ? (
                  <CheckCircle2 className="h-5 w-5 shrink-0 text-ok" />
                ) : (
                  <CircleAlert className="h-5 w-5 shrink-0 text-warn" />
                )}

                <div>
                  <p className="font-semibold">{scanMessage.title}</p>
                  <p className="mt-1 text-sm text-muted">
                    {scanMessage.detail}
                  </p>
                </div>
              </div>
            )}

            <div className="mt-6 grid w-full gap-3 text-left sm:grid-cols-2">
              <div className="flex items-center gap-3 rounded-lg border border-line bg-surface p-4">
                <ShieldCheck className="h-5 w-5 shrink-0 text-ok" />
                <div>
                  <p className="font-semibold">Xác minh QR</p>
                  <p className="text-sm text-muted">
                    Chữ ký, thời hạn và trạng thái nhân viên
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-3 rounded-lg border border-line bg-surface p-4">
                <Wifi className="h-5 w-5 shrink-0 text-info" />
                <div>
                  <p className="font-semibold">Sự kiện chờ đồng bộ</p>
                  <p className="text-sm text-muted">
                    {outboxCount} sự kiện
                  </p>
                </div>
              </div>
            </div>
          </div>
        </section>

        <footer className="border-t border-line pt-4 text-center text-xs text-subtle">
          TMC Attendance System · Kiosk PWA
        </footer>
      </div>
    </main>
  );
}
