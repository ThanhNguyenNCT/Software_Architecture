import { useEffect, useState } from "react";

function formatClock(date: Date): string {
  return date.toLocaleTimeString("vi-VN", {
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  });
}

// Đồng hồ HH:mm:ss trên thanh trên cùng (DESIGN-SYSTEM.md §6.1). Tách riêng để
// nhịp 1 giây chỉ vẽ lại phần tử này, không vẽ lại cả App.
export function KioskClock() {
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  return (
    <time
      dateTime={now.toISOString()}
      aria-hidden="true"
      className="font-mono text-lg font-bold tabular-nums text-kiosk-fg"
    >
      {formatClock(now)}
    </time>
  );
}
