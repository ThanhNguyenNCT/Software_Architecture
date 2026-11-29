import type { LucideIcon } from "lucide-react";
import type { ReactNode } from "react";

export type ChipTone = "ok" | "warn" | "bad" | "neutral";

// Pill trạng thái trên thanh trên cùng: luôn có icon + chữ (R3), màu chỉ để nhấn.
const TONE_CLASS: Record<ChipTone, string> = {
  ok: "bg-kiosk-badge-ok/10 text-kiosk-badge-ok ring-kiosk-badge-ok/35",
  warn: "bg-kiosk-badge-warn/10 text-kiosk-badge-warn ring-kiosk-badge-warn/35",
  bad: "bg-kiosk-badge-bad/10 text-kiosk-badge-bad ring-kiosk-badge-bad/35",
  neutral: "bg-white/[0.04] text-(color:--kiosk-sub) ring-kiosk-line",
};

export function StatusChip({
  tone,
  icon: Icon,
  children,
}: {
  tone: ChipTone;
  icon?: LucideIcon;
  children: ReactNode;
}) {
  return (
    <span
      className={`inline-flex h-8 shrink-0 items-center gap-2 whitespace-nowrap rounded-full px-2.5 text-xs font-semibold sm:h-10 sm:px-3.5 sm:text-sm ring-1 ring-inset ${TONE_CLASS[tone]}`}
    >
      {Icon && <Icon className="size-4 shrink-0" strokeWidth={2} aria-hidden="true" />}
      {children}
    </span>
  );
}
