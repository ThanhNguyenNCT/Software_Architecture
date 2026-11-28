
import { useCallback, useEffect, useRef, useState } from "react";
import {
  Camera,
  CameraOff,
  CheckCircle2,
  CircleAlert,
  Loader2,
  ShieldCheck,
  Sun,
  Wifi,
  WifiOff,
} from "lucide-react";

import { startQrCamera } from "./camera/qrCamera";
import {
  createScreenWakeLock,
  parseKioskParams,
  type KioskParamsError,
  type WakeLockState,
} from "./device";
import { parseQrCode } from "./qr";
import {
  RECENT_GRANT_GUARD_MS,
  formatGrantTime,
  shouldSuppressRecentGrant,
} from "./scan/recentGrantGuard";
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

// Chuyển mã lỗi kỹ thuật/HTTP thành thông báo tiếng Việt cho người dùng.
function getDenialMessage(reason: string): string {
  const normalized = reason.toLowerCase().trim();

  const messages: Record<string, string> = {
    "qr-malformed": "Mã QR không đúng định dạng hoặc không hợp lệ.",
    "qr-expired": "Mã QR đã hết hạn. Vui lòng mở ứng dụng để lấy mã QR mới.",
    "signature-invalid": "Mã QR không hợp lệ. Vui lòng lấy mã mới trên ứng dụng.",
    "key-unknown": "Không thể xác minh mã QR. Vui lòng thử lại hoặc liên hệ quản trị viên.",
    "code-already-used": "Mã QR này đã được sử dụng. Vui lòng lấy mã QR mới.",
    "anti-passback": "Mã QR này đã được sử dụng tại trạm khác. Vui lòng liên hệ bảo vệ để kiểm tra.",
    passback: "Mã QR này đã được sử dụng tại trạm khác. Vui lòng liên hệ bảo vệ để kiểm tra.",
    "http-409": "Mã QR này đã được sử dụng. Vui lòng lấy mã QR mới.",
    "employee-revoked": "Tài khoản nhân viên đã bị thu hồi quyền chấm công. Vui lòng liên hệ quản trị viên.",
    "kiosk-revoked": "Thiết bị kiosk đã bị thu hồi quyền hoạt động. Vui lòng liên hệ quản trị viên.",
    "kiosk-unauthenticated": "Kiosk chưa được xác thực. Vui lòng liên hệ quản trị viên.",
    "batch-too-large": "Dữ liệu đồng bộ quá lớn. Vui lòng thử lại sau.",
    "validation-failed": "Thông tin xác thực không hợp lệ. Vui lòng thử lại.",
    unauthenticated: "Phiên xác thực không hợp lệ. Vui lòng liên hệ quản trị viên.",
    forbidden: "Thiết bị không được phép thực hiện thao tác này.",
    "config-stale": "Cấu hình kiosk đã cũ hoặc chưa được cập nhật. Vui lòng kiểm tra kết nối và thử lại.",
    "outbox-unavailable": "Không thể lưu sự kiện chấm công. Vui lòng thử lại.",
    "http-401": "Kiosk chưa được xác thực. Vui lòng liên hệ quản trị viên.",
    "http-403": "Thiết bị hoặc tài khoản đã bị từ chối quyền truy cập.",
    "http-500": "Máy chủ đang gặp sự cố. Vui lòng thử lại sau.",
    "http-502": "Không thể kết nối ổn định tới máy chủ. Vui lòng thử lại sau.",
    "http-503": "Dịch vụ tạm thời không khả dụng. Vui lòng thử lại sau.",
  };

  if (messages[normalized]) return messages[normalized];

  // Một số tầng có thể trả thêm nội dung quanh mã lỗi; chỉ hiển thị câu tiếng Việt.
  const knownCode = Object.keys(messages).find((code) =>
    normalized.includes(code),
  );
  if (knownCode) return messages[knownCode];

  const httpMatch = normalized.match(/http[-\s]?(\d{3})/);
  if (httpMatch) {
    const statusCode = Number(httpMatch[1]);
    if (statusCode === 409) return messages["http-409"];
    if (statusCode === 401) return messages["http-401"];
    if (statusCode === 403) return messages["http-403"];
    if (statusCode >= 500) return "Máy chủ đang gặp sự cố. Vui lòng thử lại sau.";
    return "Máy chủ từ chối yêu cầu. Vui lòng kiểm tra cấu hình hoặc liên hệ quản trị viên.";
  }

  return "Không thể hoàn tất thao tác. Vui lòng thử lại hoặc liên hệ quản trị viên.";
}

function getErrorText(error: unknown, fallback: string): string {
  const message =
    error instanceof Error
      ? error.message
      : typeof error === "string"
        ? error
        : "";

  if (!message) return fallback;

  const containsTechnicalCode =
    /(?:qr-expired|code-already-used|http[-\s]?\d{3}|config-stale|kiosk-revoked|signature-invalid|kiosk-unauthenticated|outbox-unavailable)/i.test(
      message,
    );

  // Giữ nguyên câu tiếng Việt đã được chuẩn bị ở tầng gọi; chỉ chuyển mã kỹ thuật.
  if (!containsTechnicalCode && /[\u00C0-\u024F]/.test(message)) {
    return message;
  }

  return getDenialMessage(message);
}

// ?kioskId= và ?cam= (DESIGN-SYSTEM.md §6.1). Đọc một lần lúc tải trang; ?kioskId= phải khớp VITE_KIOSK_ID.
// Placeholder của .env.example coi như chưa cấu hình mã trạm.
const BUILD_KIOSK_ID =
  import.meta.env.VITE_KIOSK_ID?.trim() === "YOUR_KIOSK_ID" ? undefined : import.meta.env.VITE_KIOSK_ID;
const KIOSK_PARAMS = parseKioskParams(window.location.search, BUILD_KIOSK_ID);

function getKioskParamsErrorText(reason: KioskParamsError): string {
  switch (reason) {
    case "kiosk-id-missing":
      return "Thiếu mã trạm: thêm ?kioskId= vào địa chỉ hoặc đặt VITE_KIOSK_ID khi build.";
    case "kiosk-id-invalid":
      return "Mã trạm trong ?kioskId= không hợp lệ (chỉ gồm chữ, số, - và _, tối đa 64 ký tự).";
    case "kiosk-id-mismatch":
      return `?kioskId= không khớp trạm của bản build (${BUILD_KIOSK_ID?.trim() ?? ""}). Mở đúng địa chỉ của trạm này.`;
  }
}

function getWakeLockText(state: WakeLockState): string | null {
  switch (state) {
    case "active":
      return "Màn hình luôn sáng";
    case "denied":
      return "Không giữ được màn hình sáng";
    case "unsupported":
      return "Trình duyệt không hỗ trợ giữ màn hình sáng";
    default:
      return null;
  }
}

export default function App() {
  const videoRef = useRef<HTMLVideoElement>(null);
  const stopCameraRef = useRef<(() => void) | null>(null);
  const scannerRef = useRef<ReturnType<typeof createScanner> | null>(null);
  const runtimeRef = useRef<ReturnType<typeof createKioskRuntime> | null>(
    null,
  );
  const scanningRef = useRef(false);
  const recentSuccessfulGrantsRef = useRef<Map<number, number>>(new Map());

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
  const [wakeLockState, setWakeLockState] = useState<WakeLockState>("idle");

  // Giữ màn hình sáng khi camera đang quét; nhả khóa khi tắt camera hoặc rời trang.
  useEffect(() => {
    if (!cameraRunning) return;
    let cancelled = false;
    const wakeLock = createScreenWakeLock();
    const unsubscribe = wakeLock.subscribe(setWakeLockState);
    void wakeLock.start().then((state) => {
      if (!cancelled) setWakeLockState(state);
    });
    return () => {
      cancelled = true;
      unsubscribe();
      void wakeLock.stop();
      setWakeLockState("idle");
    };
  }, [cameraRunning]);

  const stopCamera = useCallback(() => {
    stopCameraRef.current?.();
    stopCameraRef.current = null;
    // Không mở khóa lượt scan đang chạy: finally của lượt đó sẽ giải phóng cờ.
    setCameraRunning(false);
  }, []);

  const handleCode = useCallback((code: string): boolean => {
    // Từ chối mã mới khi đang xử lý; camera sẽ thử lại ở frame tiếp theo.
    if (scanningRef.current) return false;

    const scanner = scannerRef.current;

    if (!scanner) {
      setScanMessage({
        title: "Kiosk chưa sẵn sàng",
        detail: "Bộ phận xác minh QR chưa được khởi tạo. Vui lòng thử lại.",
        success: false,
      });
      return false;
    }

    // Chỉ dùng employeeId đã parse để bỏ qua double-scan sau GRANTED;
    // quyết định xác thực vẫn do scanner.verifyQr thực hiện như trước.
    const parsedEmployeeId = parseQrCode(code)?.payload.employeeId;
    const recentGrants = recentSuccessfulGrantsRef.current;
    const recentGrantAt =
      parsedEmployeeId === undefined
        ? undefined
        : recentGrants.get(parsedEmployeeId);
    if (
      parsedEmployeeId !== undefined &&
      shouldSuppressRecentGrant(parsedEmployeeId, recentGrants, Date.now()) &&
      recentGrantAt !== undefined
    ) {
      setScanMessage({
        title: "Bạn vừa chấm công",
        detail: `Bạn vừa chấm công lúc ${formatGrantTime(recentGrantAt)}.`,
        // Mã chưa được xác minh chữ ký ở nhánh này, nên không dùng khung xanh "thành công".
        success: false,
      });
      // Đánh dấu mã này đã được camera nhận để tránh lặp thông báo mỗi frame.
      return true;
    }

    // Chỉ nhận mã khi kiosk thực sự bắt đầu xử lý nó.
    scanningRef.current = true;

    setScanMessage({
      title: "Đang xác minh mã QR...",
      detail: "Vui lòng giữ nguyên mã QR trong giây lát.",
      success: false,
    });

    void (async () => {
      try {
        const result = await scanner(code);

        if (result.outcome === "granted") {
          if (result.gateOpened) {
            const grantedAt = Date.now();
            const grants = recentSuccessfulGrantsRef.current;
            // Giữ các GRANTED còn trong cửa sổ RECENT_GRANT_GUARD_MS cho từng nhân viên.
            for (const [employeeId, timestamp] of grants) {
              if (grantedAt - timestamp >= RECENT_GRANT_GUARD_MS || grantedAt < timestamp) {
                grants.delete(employeeId);
              }
            }
            grants.set(result.event.employeeId, grantedAt);
          }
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
          detail: getErrorText(
            err,
            "Đã xảy ra lỗi không xác định. Vui lòng thử lại.",
          ),
          success: false,
        });
      } finally {
        scanningRef.current = false;
      }
    })();

    // true nghĩa là camera đã nhận trách nhiệm xử lý mã này.
    return true;
  }, []);

  // Khởi tạo ConfigStore, Outbox, Scanner và KioskRuntime.
  useEffect(() => {
    let disposed = false;
    let db: Awaited<ReturnType<typeof openKioskDb>> | null = null;
    let unsubscribe: (() => void) | null = null;
    let runtime: ReturnType<typeof createKioskRuntime> | null = null;
    let initialization: Promise<void> | null = null;

    const initialize = async () => {
      try {
        const kioskKey = import.meta.env.VITE_KIOSK_KEY?.trim() ?? "";
        const gateId = import.meta.env.VITE_GATE_ID?.trim() ?? "";
        if (!KIOSK_PARAMS.ok) {
          throw new Error(getKioskParamsErrorText(KIOSK_PARAMS.reason));
        }
        const kioskId = KIOSK_PARAMS.kioskId;
        const directionValue =
          import.meta.env.VITE_DIRECTION?.trim() ?? "IN";

        if (
          !kioskKey ||
          !gateId ||
          kioskKey === "YOUR_KIOSK_KEY" ||
          gateId === "YOUR_GATE_ID"
        ) {
          throw new Error(
            "Thiếu cấu hình VITE_KIOSK_KEY hoặc VITE_GATE_ID trong .env.local.",
          );
        }

        if (directionValue !== "IN" && directionValue !== "OUT") {
          throw new Error("VITE_DIRECTION chỉ được phép là IN hoặc OUT.");
        }

        const direction = directionValue as Direction;

        db = await openKioskDb();
        if (disposed) {
          db.close();
          db = null;
          return;
        }

        const outbox = new Outbox(db);

        const config = await ConfigStore.load(db, {
          baseUrl: "",
          kioskKey,
        });
        if (disposed) {
          db.close();
          db = null;
          return;
        }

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

        const createdRuntime = createKioskRuntime({
          config,
          outbox,
          sync: () => syncOutbox(outbox, sender),
          heartbeat,
        });

        runtime = createdRuntime;
        runtimeRef.current = createdRuntime;

        const scanner = createScanner({
          gateId,
          direction,
          config,
          outbox,
          claim,
          turnstile,
          onEnqueued: () => {
            void createdRuntime.requestSync();
          },
        });

        scannerRef.current = scanner;

        unsubscribe = createdRuntime.subscribe((runtimeStatus: KioskStatus) => {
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
              getDenialMessage(
                `http-${runtimeStatus.syncError.httpStatus}`,
              ),
            );
          } else {
            setSyncError(null);
          }
        });

        if (disposed) {
          unsubscribe?.();
          createdRuntime.stop();
          if (runtimeRef.current === runtime) runtimeRef.current = null;
          scannerRef.current = null;
          db?.close();
          db = null;
          return;
        }

        await createdRuntime.start();

        if (disposed) {
          createdRuntime.stop();
          unsubscribe?.();
          if (runtimeRef.current === runtime) runtimeRef.current = null;
          scannerRef.current = null;
          db?.close();
          db = null;
          return;
        }

        const currentStatus = createdRuntime.status();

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
            getErrorText(err, "Không thể khởi tạo kiosk. Vui lòng thử lại."),
          );
          setStatus("Kiosk chưa thể khởi tạo.");
          setConfigUsable(false);
        }
      }
    };

    initialization = initialize();

    const handleOnline = () => {
      void runtimeRef.current?.nudge();
    };

    const handleOffline = () => {
      runtime?.reportReachable(false);
      setOnline(false);
    };

    window.addEventListener("online", handleOnline);
    window.addEventListener("offline", handleOffline);

    return () => {
      disposed = true;

      window.removeEventListener("online", handleOnline);
      window.removeEventListener("offline", handleOffline);

      unsubscribe?.();

      runtime?.stop();
      if (runtimeRef.current === runtime) runtimeRef.current = null;

      scannerRef.current = null;

      stopCameraRef.current?.();
      stopCameraRef.current = null;

      void initialization?.finally(() => {
        db?.close();
        db = null;
      });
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

        onCode: handleCode,

        facing: KIOSK_PARAMS.facing,

        onError: (err) => {
          setError(getErrorText(err, "Không thể đọc mã QR. Vui lòng thử lại."));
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
        getErrorText(err, "Không thể khởi động camera. Vui lòng kiểm tra quyền camera."),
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
        getErrorText(err, "Không thể đồng bộ dữ liệu. Vui lòng thử lại."),
      );
    }
  };

  const kioskId = KIOSK_PARAMS.ok ? KIOSK_PARAMS.kioskId : "?";
  const wakeLockText = cameraRunning ? getWakeLockText(wakeLockState) : null;

  return (
    <main className="min-h-screen bg-bg px-4 py-4 text-fg sm:px-6 lg:px-8">
      <div className="mx-auto flex min-h-[calc(100vh-2rem)] w-full max-w-7xl flex-col">
        <header className="flex flex-wrap items-center justify-between gap-3 border-b border-line pb-4">
          <div>
            <p className="text-xs font-semibold tracking-[0.18em] text-accent-ink">
              TMC · ATTENDANCE
            </p>
            <h1 className="mt-1 text-xl font-bold sm:text-2xl">Kiosk chấm công</h1>
          </div>

          <div className="flex flex-wrap items-center gap-2 text-xs">
            <span className="rounded-full border border-line bg-surface px-3 py-2 font-semibold">
              Trạm {kioskId}
            </span>
            <span className="flex items-center gap-2 rounded-full border border-line bg-surface px-3 py-2">
              {online ? (
                <Wifi className="h-4 w-4 text-ok" />
              ) : (
                <WifiOff className="h-4 w-4 text-warn" />
              )}
              {online ? "Trực tuyến" : "Mất Wi-Fi"}
            </span>
            <span className="rounded-full border border-line bg-surface px-3 py-2">
              {outboxCount} sự kiện chờ gửi
            </span>
            {wakeLockText && (
              <span
                className={`flex items-center gap-2 rounded-full border px-3 py-2 ${
                  wakeLockState === "active"
                    ? "border-line bg-surface"
                    : "border-warn/30 bg-warn-soft text-warn"
                }`}
              >
                <Sun className="h-4 w-4" aria-hidden="true" />
                {wakeLockText}
              </span>
            )}
          </div>
        </header>

        <section className="my-auto grid flex-1 grid-cols-1 gap-5 py-5 [@media(orientation:landscape)]:grid-cols-[minmax(0,1.1fr)_minmax(320px,0.9fr)] [@media(orientation:landscape)]:items-stretch">
          <div className="flex min-h-0 flex-col">
            <div className="mb-3 flex items-center justify-between gap-3">
              <div>
                <p className="text-sm font-semibold uppercase tracking-widest text-subtle">
                  Camera quét mã
                </p>
                <p className="mt-1 text-sm text-muted">
                  Đưa mã QR vào khung hình để chấm công
                </p>
              </div>
              <span className="shrink-0 rounded-full border border-line bg-surface px-3 py-1 text-xs">
                {cameraRunning ? "Camera đang bật" : "Camera đang tắt"}
              </span>
            </div>

            <div className="relative min-h-[230px] flex-1 overflow-hidden rounded-xl border border-line bg-black sm:min-h-[300px]">
              <video
                ref={videoRef}
                autoPlay
                muted
                playsInline
                className="absolute inset-0 h-full w-full object-cover"
              />
              {!cameraRunning && (
                <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center gap-3 text-white/80">
                  <Camera className="h-12 w-12" />
                  <p className="text-sm">Camera sẽ hiển thị tại đây</p>
                </div>
              )}
              <span className="pointer-events-none absolute right-3 top-3 z-10 rounded bg-black/70 px-2 py-1 text-xs text-white">
                {KIOSK_PARAMS.facing === "user" ? "Camera trước" : "Camera sau"}
              </span>
              <div className="pointer-events-none absolute inset-6 rounded-xl border-2 border-dashed border-white/70">
                <span className="absolute -top-3 left-1/2 -translate-x-1/2 rounded bg-black/70 px-3 py-1 text-xs text-white">
                  Đặt mã QR vào giữa khung
                </span>
              </div>
            </div>

            <div className="mt-4 flex flex-col gap-3 sm:flex-row">
              <button
                type="button"
                onClick={handleStartCamera}
                disabled={cameraRunning || loading || !initialized || !configUsable}
                className="flex flex-1 items-center justify-center gap-2 rounded-lg bg-accent-ink px-5 py-3 font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50"
              >
                {loading ? (
                  <Loader2 className="h-5 w-5 animate-spin" />
                ) : (
                  <Camera className="h-5 w-5" />
                )}
                {loading ? "Đang bật camera..." : "Bật camera"}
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
          </div>

          <aside className="flex min-h-0 flex-col rounded-xl border border-line bg-surface p-5 sm:p-6">
            <div className="flex items-center justify-between gap-3 border-b border-line pb-4">
              <div>
                <p className="text-sm font-semibold uppercase tracking-widest text-subtle">
                  Kết quả chấm công
                </p>
                <p className="mt-1 text-sm text-muted">{status}</p>
              </div>
              <ShieldCheck className="h-7 w-7 shrink-0 text-accent-ink" />
            </div>

            <div className="flex flex-1 flex-col justify-center py-5" aria-live="polite">
              {scanMessage ? (
                <div
                  className={`rounded-xl border p-5 ${
                    scanMessage.success
                      ? "border-ok/40 bg-ok/10"
                      : "border-warn/40 bg-warn-soft"
                  }`}
                >
                  <div className="flex items-start gap-3">
                    {scanMessage.success ? (
                      <CheckCircle2 className="mt-1 h-8 w-8 shrink-0 text-ok" />
                    ) : (
                      <CircleAlert className="mt-1 h-8 w-8 shrink-0 text-warn" />
                    )}
                    <div>
                      <h2 className="text-2xl font-bold leading-tight sm:text-3xl">
                        {scanMessage.title}
                      </h2>
                      <p className="mt-3 text-base leading-relaxed text-muted">
                        {scanMessage.detail}
                      </p>
                    </div>
                  </div>
                </div>
              ) : (
                <div className="py-8 text-center">
                  <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-full border border-line bg-bg">
                    <Camera className="h-8 w-8 text-subtle" />
                  </div>
                  <h2 className="mt-5 text-2xl font-bold sm:text-3xl">
                    Sẵn sàng quét QR
                  </h2>
                  <p className="mx-auto mt-2 max-w-sm text-sm leading-relaxed text-muted">
                    Kết quả xác minh và hướng dẫn tiếp theo sẽ hiển thị tại đây.
                  </p>
                </div>
              )}
            </div>

            {!initialized && (
              <p className="rounded-lg border border-line bg-bg p-3 text-sm text-muted">
                Đang khởi tạo kiosk và kiểm tra cấu hình.
              </p>
            )}

            {initialized && !configUsable && (
              <p className="rounded-lg border border-warn/30 bg-warn-soft p-3 text-sm text-warn">
                Kiosk chưa có cấu hình xác thực hợp lệ. Camera sẽ được bật khi cấu hình sẵn sàng.
              </p>
            )}

            {error && (
              <div className="mt-3 flex items-start gap-2 rounded-lg border border-warn/30 bg-warn-soft p-3 text-left text-sm text-warn">
                <CircleAlert className="mt-0.5 h-5 w-5 shrink-0" />
                <p>{error}</p>
              </div>
            )}

            {syncError && (
              <div className="mt-3 rounded-lg border border-warn/30 bg-warn-soft p-3">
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

            <div className="mt-auto grid gap-3 border-t border-line pt-4 sm:grid-cols-2">
              <div className="rounded-lg bg-bg p-3">
                <p className="text-xs text-muted">Xác minh QR</p>
                <p className="mt-1 font-semibold">Chữ ký · Thời hạn · Nhân viên</p>
              </div>
              <div className="rounded-lg bg-bg p-3">
                <p className="text-xs text-muted">Sự kiện chờ đồng bộ</p>
                <p className="mt-1 font-semibold">{outboxCount} sự kiện</p>
              </div>
            </div>
          </aside>
        </section>

        <footer className="border-t border-line pt-3 text-center text-xs text-subtle">
          TMC Attendance System · Kiosk PWA
        </footer>
      </div>
    </main>
  );

}
