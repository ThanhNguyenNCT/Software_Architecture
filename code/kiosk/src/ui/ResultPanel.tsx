import type { LucideIcon } from "lucide-react";
import {
  Ban,
  Check,
  History,
  ScanLine,
  ShieldCheck,
  TriangleAlert,
  X,
} from "lucide-react";

/**
 * Tông màu của thẻ kết quả (DESIGN-SYSTEM.md §6.1):
 * - granted: cổng đã mở; granted-offline: đã lưu sự kiện nhưng chưa có xác nhận mở cổng;
 * - verifying: đang xác minh; denied: từ chối hoặc lỗi; notice: nhắc "vừa chấm công"
 *   (chưa xác minh chữ ký nên không dùng nền xanh).
 */
export type ResultTone = "granted" | "granted-offline" | "verifying" | "denied" | "notice";

export type ScanMessage = {
  title: string;
  detail: string;
  tone: ResultTone;
};

type ToneStyle = {
  field: string;
  glyph: string;
  icon: LucideIcon;
  detail: string;
};

const TONES: Record<ResultTone, ToneStyle> = {
  granted: {
    field: "bg-kiosk-ok text-kiosk-on-ok",
    glyph: "bg-kiosk-on-ok text-kiosk-ok",
    icon: Check,
    detail: "text-kiosk-on-ok",
  },
  "granted-offline": {
    field: "bg-kiosk-warn text-kiosk-on-warn",
    glyph: "bg-kiosk-on-warn text-kiosk-warn",
    icon: TriangleAlert,
    detail: "text-kiosk-on-warn",
  },
  verifying: {
    field: "bg-kiosk-info text-kiosk-on-info",
    glyph: "bg-white/10 text-kiosk-on-info ring-1 ring-inset ring-white/20",
    icon: ShieldCheck,
    detail: "text-(color:--kiosk-sub)",
  },
  denied: {
    field: "bg-kiosk-bad text-kiosk-on-bad",
    glyph: "bg-kiosk-bad-glyph/15 text-kiosk-bad-glyph ring-1 ring-inset ring-kiosk-bad-glyph/40",
    icon: X,
    detail: "text-(color:--kiosk-sub)",
  },
  notice: {
    field: "bg-kiosk-panel text-kiosk-fg ring-1 ring-inset ring-kiosk-badge-warn/40",
    glyph: "bg-kiosk-badge-warn/15 text-kiosk-badge-warn ring-1 ring-inset ring-kiosk-badge-warn/40",
    icon: History,
    detail: "text-(color:--kiosk-sub)",
  },
};

function Glyph({ icon: Icon, className }: { icon: LucideIcon; className: string }) {
  return (
    <div className={`flex size-14 shrink-0 items-center justify-center rounded-full sm:size-20 ${className}`}>
      <Icon
        className="size-8 sm:size-11"
        strokeWidth={2.4}
        aria-hidden="true"
      />
    </div>
  );
}

function ResultBody({ title, detail, detailClass }: { title: string; detail: string; detailClass: string }) {
  return (
    <>
      <h2 className="mt-4 sm:mt-6 max-w-[18ch] text-balance font-display text-kiosk font-extrabold leading-[1.05] tracking-tight">
        {title}
      </h2>
      <p className={`mt-3 sm:mt-4 max-w-[34ch] text-pretty text-(length:--text-kiosk-sub) leading-snug ${detailClass}`}>{detail}</p>
    </>
  );
}

/** Thẻ kết quả: màu nền cả khối theo trạng thái, một glyph lớn, một câu chính, một câu tiếp theo. */
export function ResultPanel({ message }: { message: ScanMessage | null }) {
  if (!message) {
    return (
      <div className="kiosk-enter flex h-full flex-col items-start justify-center rounded-xl bg-kiosk-panel p-5 ring-1 ring-inset ring-kiosk-line sm:p-10">
        <Glyph icon={ScanLine} className="bg-primary/10 text-accent-ink ring-1 ring-inset ring-primary/40" />
        <ResultBody
          title="Sẵn sàng quét QR"
          detail="Kết quả xác minh và hướng dẫn tiếp theo sẽ hiển thị tại đây."
          detailClass="text-(color:--kiosk-sub)"
        />
      </div>
    );
  }

  const tone = TONES[message.tone];
  return (
    <div
      // Đổi key để chạy lại hiệu ứng trượt vào khi có kết quả mới; vùng live bên ngoài giữ nguyên.
      key={`${message.tone}|${message.title}|${message.detail}`}
      className={`kiosk-enter flex h-full flex-col items-start justify-center rounded-xl p-5 sm:p-10 ${tone.field}`}
    >
      <Glyph icon={tone.icon} className={tone.glyph} />
      <ResultBody title={message.title} detail={message.detail} detailClass={tone.detail} />
    </div>
  );
}

/** Trạng thái chặn (cấu hình hỏng, kiosk bị thu hồi, khởi tạo lỗi): nền đỏ + vạch cảnh báo mờ, role="alert". */
export function BlockedPanel({ title, detail }: { title: string; detail: string }) {
  return (
    <div
      role="alert"
      className="kiosk-enter relative flex h-full flex-col items-start justify-center overflow-hidden rounded-xl bg-kiosk-bad p-5 text-kiosk-on-bad sm:p-10"
    >
      <div className="kiosk-hazard-faint pointer-events-none absolute inset-0" aria-hidden="true" />
      <div className="pointer-events-none absolute inset-x-0 top-0 h-2 bg-(image:--hazard)" aria-hidden="true" />
      <div className="relative">
        <Glyph
          icon={Ban}
          className="bg-kiosk-bad-glyph/15 text-kiosk-bad-glyph ring-1 ring-inset ring-kiosk-bad-glyph/40"
        />
        <ResultBody title={title} detail={detail} detailClass="text-(color:--kiosk-sub)" />
      </div>
    </div>
  );
}
