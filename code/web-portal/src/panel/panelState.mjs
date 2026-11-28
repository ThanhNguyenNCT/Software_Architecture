// Logic thuần của route /panel (DESIGN-SYSTEM.md §6.3): gom sự kiện SSE của turnstile-mock thành
// bảng sự kiện và bảng outbox từng kiosk. Không đụng DOM để test bằng node --test.

export const EVENT_ROWS = 8
export const HEARTBEAT_STALE_MS = 15000 // 3 nhịp tim, mỗi nhịp 5 s
export const LATENCY_MAX_MS = 3000
export const FAILURE_MAX_PERCENT = 50

const REASON = {
  'qr-malformed': 'mã không đọc được',
  'qr-expired': 'mã hết hạn',
  'signature-invalid': 'mã không hợp lệ',
  'key-unknown': 'khóa ký không xác định',
  'code-already-used': 'mã đã dùng',
  'employee-revoked': 'nhân viên bị khóa',
  'kiosk-revoked': 'kiosk bị thu hồi',
  'kiosk-unauthenticated': 'kiosk chưa xác thực',
  'config-stale': 'cấu hình kiosk quá cũ',
  'outbox-unavailable': 'không ghi được outbox',
  timeout: 'hết thời gian chờ',
}

/** Slug lý do từ chối → chữ tiếng Việt, giống trang cổng của turnstile-mock. */
export function reasonText(slug) {
  if (typeof slug !== 'string' || slug === '') return 'không rõ'
  if (Object.hasOwn(REASON, slug)) return REASON[slug]
  const http = /^http-(\d+)$/.exec(slug)
  if (http) return `máy chủ lỗi (${http[1]})`
  return slug
}

/** Đổi ISO thành HH:mm:ss giờ máy; giá trị hỏng trả "–". */
export function formatClock(iso) {
  if (!iso) return '–'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return '–'
  return [d.getHours(), d.getMinutes(), d.getSeconds()].map((n) => String(n).padStart(2, '0')).join(':')
}

/**
 * Một sự kiện cổng (gate-opened / gate-rejected / gate-unavailable) → một dòng bảng.
 * Cổng mở khi kiosk đang offline (heartbeat cuối `online:false`) là "Vào ca, offline".
 * Trả null với tên sự kiện khác hoặc data không phải object.
 */
export function toEventRow(name, data, kioskOffline) {
  if (!data || typeof data !== 'object') return null
  const base = {
    key: `${name}:${data.eventId ?? ''}:${data.at ?? ''}`,
    at: data.at ?? null,
    eventId: typeof data.eventId === 'string' ? data.eventId : null,
    gateId: typeof data.gateId === 'string' ? data.gateId : '–',
    employeeId: data.employeeId ?? null,
  }
  if (name === 'gate-opened') {
    return kioskOffline
      ? { ...base, tone: 'warn', result: 'Vào ca, offline', synced: 'chờ gửi', syncedTone: 'warn' }
      : { ...base, tone: 'ok', result: 'Vào ca', synced: 'đã ack', syncedTone: 'ok' }
  }
  if (name === 'gate-rejected') {
    return { ...base, tone: 'bad', result: `Từ chối: ${reasonText(data.reason)}`, synced: 'không cần', syncedTone: 'muted' }
  }
  if (name === 'gate-unavailable') {
    return { ...base, tone: 'bad', result: 'Từ chối: cổng không phản hồi', synced: 'không cần', syncedTone: 'muted' }
  }
  return null
}

/** Thêm dòng mới lên đầu, bỏ trùng theo key, giữ tối đa EVENT_ROWS dòng. */
export function pushEventRow(rows, row) {
  if (!row) return rows
  return [row, ...rows.filter((r) => r.key !== row.key)].slice(0, EVENT_ROWS)
}

/** Ghi heartbeat của một kiosk vào map kioskId → { online, outboxSize, lastSyncAt, receivedAt }. */
export function applyHeartbeat(kiosks, data, receivedAt) {
  if (!data || typeof data.kioskId !== 'string') return kiosks
  return {
    ...kiosks,
    [data.kioskId]: {
      online: data.online === true,
      outboxSize: Number.isFinite(data.outboxSize) ? data.outboxSize : null,
      lastSyncAt: data.lastSyncAt ?? null,
      receivedAt,
    },
  }
}

/** Heartbeat cũ hơn 3 nhịp thì số outbox không còn đáng tin. */
export function isHeartbeatStale(kiosk, now) {
  return now - kiosk.receivedAt > HEARTBEAT_STALE_MS
}

/** Có kiosk nào đang báo offline không (để gắn nhãn "Vào ca, offline" cho cổng mở). */
export function anyKioskOffline(kiosks, now) {
  return Object.values(kiosks).some((k) => !k.online && !isHeartbeatStale(k, now))
}

/** Giá trị slider → body PUT /gates/config. Kẹp vào khoảng của panel (API cho phép rộng hơn). */
export function toGateConfig(latencyMs, failurePercent) {
  const latency = Math.min(LATENCY_MAX_MS, Math.max(0, Math.round(Number(latencyMs) || 0)))
  const percent = Math.min(FAILURE_MAX_PERCENT, Math.max(0, Math.round(Number(failurePercent) || 0)))
  return { latencyMs: latency, failureRate: percent / 100 }
}

/** Cấu hình từ mock → giá trị slider (kẹp vào khoảng của panel). */
export function fromGateConfig(config) {
  return {
    latencyMs: Math.min(LATENCY_MAX_MS, Math.max(0, Math.round(Number(config?.latencyMs) || 0))),
    failurePercent: Math.min(FAILURE_MAX_PERCENT, Math.max(0, Math.round((Number(config?.failureRate) || 0) * 100))),
  }
}
