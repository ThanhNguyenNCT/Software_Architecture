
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
  createHttpHeartbeat,
  createHttpScanClaimer,
  createHttpTurnstile,
  createKioskRuntime,
  createScanner,
  type KioskStatus,
} from "./scan";
import {
  createHttpBatchSender,
  openKioskDb,
  Outbox,
  syncOutbox,
} from "./outbox";

type Direction = "IN" | "OUT";

type ScanMessage = {
  title: string;
  detail: string;
  success: boolean;
};

// Chuyển mã lỗi kỹ thuật thành thông báo dễ hiểu cho người sử dụng.
function getDenialMessage(reason: string): string {
  const messages: Record<string, string> = {
    "qr-malformed": "Mã QR không đúng định dạng hoặc không hợp lệ.",
    "qr-expired": "Mã QR đã hết hạn. Vui lòng lấy mã QR mới.",
    "signature-invalid": "Chữ ký xác thực của mã QR không hợp lệ.",
    "key-unknown": "Không tìm thấy khóa xác thực của mã QR.",
    "code-already-used": "Mã QR này đã được sử dụng trước đó.",
    "employee-revoked": "Tài khoản nhân viên đã bị thu hồi quyền.",
    "kiosk-revoked": "Thiết bị kiosk đã bị thu hồi quyền hoạt động.",
    "kiosk-unauthenticated": "Kiosk chưa được xác thực.",
    "batch-too-large": "Dữ liệu đồng bộ vượt quá giới hạn cho phép.",
    "validation-failed": "Dữ liệu xác thực không hợp lệ.",
    unauthenticated: "Yêu cầu xác thực không hợp lệ.",
    forbidden: "Bạn không được phép thực hiện thao tác này.",
    "config-stale": "Kiosk chưa cập nhật cấu hình xác thực mới nhất.",
    "outbox-unavailable": "Không thể lưu sự kiện chấm công. Vui lòng thử lại.",
  };

  if (messages[reason]) {
    return messages[reason];
  }

  const httpMatch = reason.match(/^http-(\d+)$/);

  if (httpMatch) {
    return `Máy chủ từ chối yêu cầu (HTTP ${httpMatch[1]}). Vui lòng liên hệ quản trị viên.`;
  }

  return "Mã QR không được chấp nhận. Vui lòng thử lại hoặc liên hệ quản trị viên.";
}

export default function App() {
  const videoRef = useRef<HTMLVideoElement>(null);
  const stopCameraRef = useRef<(() => void) | null>(null);
  const scannerRef = useRef<ReturnType<typeof createScanner> | null>(null);
  const runtimeRef = useRef<ReturnType<typeof createKioskRuntime> | null>(
    null,
  );
  const scanningRef = useRef(false);

  const [initialized, setInitialized] = useState(false);
  const [configUsable, setConfigUsable] = useState(false);
  const [cameraRunning, setCameraRunning] = useState(false);
  const [loading, setLoading] = useState(false);
  const [online, setOnline] = useState(navigator.onLine);
  const [outboxCount, setOutboxCount] = useState(0);
  const [status, setStatus] = useState("Đang khởi tạo kiosk...");
  const [error, setError] = useState("");
  const [scanMessage, setScanMessage] = useState<ScanMessage | null>(null);
  const [syncError, setSyncError] = useState<string | null>(null);

  const stopCamera = useCallback(() => {
    stopCameraRef.current?.();
    stopCameraRef.current = null;
    scanningRef.current = false;
    setCameraRunning(false);
  }, []);

  const handleCode = useCallback(async (code: string) => {
    if (scanningRef.current) return;

    const scanner = scannerRef.current;

    if (!scanner) {
      setScanMessage({
        title: "Kiosk chưa sẵn sàng",
        detail: "Bộ phận xác minh QR chưa được khởi tạo. Vui lòng thử lại.",
        success: false,
      });
      return;
    }

    scanningRef.current = true;

    setScanMessage({
      title: "Đang xác minh mã QR...",
      detail: "Vui lòng giữ nguyên mã QR trong giây lát.",
      success: false,
    });

    try {
      const result = await scanner(code);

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
          detail: getDenialMessage(result.reason),
          success: false,
        });
      } else {
        setScanMessage({
          title: "Kiosk chưa thể ghi nhận chấm công",
          detail: getDenialMessage(result.reason),
          success: false,
        });
      }
    } catch (err) {
      setScanMessage({
        title: "Có lỗi khi xử lý mã QR",
        detail:
          err instanceof Error
            ? err.message
            : "Đã xảy ra lỗi không xác định. Vui lòng thử lại.",
        success: false,
      });
    } finally {
      scanningRef.current = false;
    }
  }, []);

  // Khởi tạo ConfigStore, Outbox, Scanner và KioskRuntime.
  useEffect(() => {
    let disposed = false;
    let db: Awaited<ReturnType<typeof openKioskDb>> | null = null;
    let unsubscribe: (() => void) | null = null;

    const initialize = async () => {
      try {
        const kioskKey = import.meta.env.VITE_KIOSK_KEY?.trim() ?? "";
        const gateId = import.meta.env.VITE_GATE_ID?.trim() ?? "";
        const kioskId = import.meta.env.VITE_KIOSK_ID?.trim() ?? "";
        const directionValue =
          import.meta.env.VITE_DIRECTION?.trim() ?? "IN";

        if (
          !kioskKey ||
          !gateId ||
          !kioskId ||
          kioskKey === "YOUR_KIOSK_KEY" ||
          gateId === "YOUR_GATE_ID" ||
          kioskId === "YOUR_KIOSK_ID"
        ) {
          throw new Error(
            "Thiếu cấu hình VITE_KIOSK_KEY, VITE_GATE_ID hoặc VITE_KIOSK_ID trong .env.local.",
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

        const heartbeat = createHttpHeartbeat({
          baseUrl: "",
          kioskId,
        });

        const runtime = createKioskRuntime({
          config,
          outbox,
          sync: () => syncOutbox(outbox, sender),
          heartbeat,
        });

        runtimeRef.current = runtime;

        const scanner = createScanner({
          gateId,
          direction,
          config,
          outbox,
          claim,
          turnstile,
          onEnqueued: () => {
            void runtime.requestSync();
          },
        });

        scannerRef.current = scanner;

        unsubscribe = runtime.subscribe((runtimeStatus: KioskStatus) => {
          if (disposed) return;

          setOutboxCount(runtimeStatus.outboxSize);
          setOnline(runtimeStatus.online);
          setConfigUsable(runtimeStatus.config.usable);

          // Dừng camera ngay khi cấu hình kiosk không còn hợp lệ.
          if (!runtimeStatus.config.usable) {
            stopCamera();
          }

          if (runtimeStatus.config.usable) {
            setStatus("Kiosk đã sẵn sàng.");
          } else if (runtimeStatus.config.reason === "kiosk-revoked") {
            setStatus("Thiết bị kiosk đã bị thu hồi.");
          } else {
            setStatus(
              "Chưa có cấu hình xác thực hợp lệ. Kiểm tra kết nối backend.",
            );
          }

          if (runtimeStatus.syncError) {
            setSyncError(
              `Lỗi đồng bộ HTTP ${runtimeStatus.syncError.httpStatus}: ${
                runtimeStatus.syncError.detail ?? "Cần quản trị viên kiểm tra."
              }`,
            );
          } else {
            setSyncError(null);
          }
        });

        await runtime.start();

        if (disposed) return;

        const currentStatus = runtime.status();

        setOutboxCount(currentStatus.outboxSize);
        setConfigUsable(currentStatus.config.usable);
        setOnline(currentStatus.online);

        if (currentStatus.config.usable) {
          setStatus("Kiosk đã sẵn sàng.");
        } else if (currentStatus.config.reason === "kiosk-revoked") {
          setStatus("Thiết bị kiosk đã bị thu hồi.");
        } else {
          setStatus(
            "Chưa có cấu hình xác thực hợp lệ. Kiểm tra kết nối backend.",
          );
        }

        setInitialized(true);
      } catch (err) {
        if (!disposed) {
          setError(
            err instanceof Error
              ? err.message
              : "Không thể khởi tạo kiosk.",
          );
          setStatus("Backend chưa sẵn sàng.");
          setConfigUsable(false);
        }
      }
    };

    void initialize();

    const handleOnline = () => {
      void runtimeRef.current?.nudge();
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

      unsubscribe?.();

      runtimeRef.current?.stop();
      runtimeRef.current = null;

      scannerRef.current = null;

      stopCameraRef.current?.();
      stopCameraRef.current = null;

      db?.close();
    };
  }, [stopCamera]);

  const handleStartCamera = async () => {
    if (
      !videoRef.current ||
      cameraRunning ||
      loading ||
      !initialized ||
      !configUsable
    ) {
      return;
    }

    setError("");
    setScanMessage(null);
    setLoading(true);

    try {
      const stop = await startQrCamera({
        video: videoRef.current,

        onCode: (code) => {
          void handleCode(code);
        },

        onError: (err) => {
          setError(err.message);
        },
      });

      // Kiểm tra lại sau khi xin quyền camera vì cấu hình có thể
      // đã hết hạn trong lúc trình duyệt đang khởi động camera.
      const latestStatus = runtimeRef.current?.status();

      if (!latestStatus?.config.usable) {
        stop();
        setConfigUsable(false);
        setStatus("Cấu hình kiosk không còn hợp lệ. Camera đã được tắt.");
        return;
      }

      stopCameraRef.current = stop;
      setCameraRunning(true);
      setStatus("Kiosk đã sẵn sàng quét QR.");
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

  const handleRetrySync = async () => {
    setSyncError(null);

    try {
      await runtimeRef.current?.retrySync();
    } catch (err) {
      setSyncError(
        err instanceof Error
          ? err.message
          : "Không thể đồng bộ dữ liệu.",
      );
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
                disabled={
                  cameraRunning || loading || !initialized || !configUsable
                }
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

            {!initialized && (
              <p className="mt-3 text-sm text-muted">
                Đang chờ khởi tạo và xác thực cấu hình kiosk.
              </p>
            )}

            {!configUsable && (initialized || Boolean(error)) && import.meta.env.DEV && (
              <div className="mt-3 flex w-full items-start gap-2 rounded-lg border border-warn/30 bg-warn-soft p-4 text-left text-sm text-warn">
                <CircleAlert className="mt-0.5 h-5 w-5 shrink-0" />
                <p>Chưa ghi nhận: kiosk chưa cấu hình</p>
              </div>
            )}

            {initialized && !configUsable && !import.meta.env.DEV && (
              <p className="mt-3 text-sm text-warn">
                Camera bị khóa cho đến khi cấu hình xác thực hợp lệ.
              </p>
            )}

            {error && (
              <div className="mt-4 flex w-full items-start gap-2 rounded-lg bg-warn-soft p-4 text-left text-sm text-warn">
                <CircleAlert className="mt-0.5 h-5 w-5 shrink-0" />
                <p>{error}</p>
              </div>
            )}

            {syncError && (
              <div className="mt-4 w-full rounded-lg border border-line bg-warn-soft p-4 text-left">
                <div className="flex items-start gap-2 text-sm text-warn">
                  <CircleAlert className="mt-0.5 h-5 w-5 shrink-0" />
                  <p>{syncError}</p>
                </div>

                <button
                  type="button"
                  onClick={handleRetrySync}
                  className="mt-3 rounded-lg border border-line bg-surface px-4 py-2 text-sm font-semibold"
                >
                  Thử đồng bộ lại
                </button>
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
