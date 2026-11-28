import { useCallback, useEffect, useRef, useState, type KeyboardEvent } from 'react'
import {
  FAILURE_MAX_PERCENT,
  LATENCY_MAX_MS,
  anyKioskOffline,
  applyHeartbeat,
  formatClock,
  fromGateConfig,
  isHeartbeatStale,
  pushEventRow,
  toEventRow,
  toGateConfig,
  type EventRow,
  type GateConfig,
  type KioskMap,
} from './panelState.mjs'
import './panel.css'

// Route /panel (DESIGN-SYSTEM.md §6.3): bảng điều khiển cho người thuyết trình, mở trên laptop.
// Đọc dữ liệu thật: SSE /gates/stream và /gates/config của turnstile-mock, /actuator/health của backend.

const HEALTH_POLL_MS = 3000
const HEALTH_TIMEOUT_MS = 2500
const SSE_RETRY_MS = 3000
const DEFAULT_CONFIG: GateConfig = { latencyMs: 120, failureRate: 0 }
const SLIDER_KEYS = new Set(['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'PageUp', 'PageDown', 'Home', 'End'])
const SSE_EVENTS = ['gate-opened', 'gate-rejected', 'gate-unavailable', 'kiosk-heartbeat'] as const

type BackendState = 'unknown' | 'running' | 'unhealthy' | 'stopped'
type Message = { text: string; kind: 'info' | 'ok' | 'bad' } | null

function useNow(intervalMs: number) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), intervalMs)
    return () => window.clearInterval(id)
  }, [intervalMs])
  return now
}

function BackendCard() {
  const [state, setState] = useState<BackendState>('unknown')

  useEffect(() => {
    let cancelled = false
    async function check() {
      try {
        const res = await fetch('/actuator/health', {
          cache: 'no-store',
          signal: AbortSignal.timeout(HEALTH_TIMEOUT_MS),
        })
        // 503 = backend chạy nhưng health DOWN (ví dụ mất DB); 502/504 từ proxy = container đã dừng.
        if (!cancelled) setState(res.ok ? 'running' : res.status === 503 ? 'unhealthy' : 'stopped')
      } catch {
        if (!cancelled) setState('stopped')
      }
    }
    void check()
    const id = window.setInterval(() => void check(), HEALTH_POLL_MS)
    return () => {
      cancelled = true
      window.clearInterval(id)
    }
  }, [])

  const running = state === 'running' || state === 'unhealthy'
  const tone = state === 'unknown' ? 'muted' : state === 'running' ? 'ok' : state === 'unhealthy' ? 'warn' : 'bad'
  const label =
    state === 'unknown' ? 'Đang kiểm tra…' : state === 'running' ? 'Đang chạy' : state === 'unhealthy' ? 'Đang chạy, health DOWN' : 'Đã dừng'
  return (
    <section className="pn-card" aria-labelledby="pn-backend">
      <h2 id="pn-backend" className="pn-card-title">Máy chủ backend</h2>
      <p className="pn-status" data-tone={tone}>
        <span className="pn-dot" aria-hidden="true" />
        {label}
      </p>
      <code className="pn-code">{running ? 'docker compose stop backend' : 'docker compose start backend'}</code>
      <p className="pn-help">
        Tắt thật bằng lệnh này khi demo. Trạng thái lấy từ <code>/actuator/health</code> mỗi 3 giây.
      </p>
    </section>
  )
}

function GateConfigCard() {
  const [latencyMs, setLatencyMs] = useState(DEFAULT_CONFIG.latencyMs)
  const [failurePercent, setFailurePercent] = useState(0)
  const [applied, setApplied] = useState<GateConfig | null>(null)
  const [message, setMessage] = useState<Message>(null)
  const pending = useRef(false)
  const appliedRef = useRef<GateConfig | null>(null)
  const wanted = useRef<GateConfig | null>(null)

  useEffect(() => {
    let cancelled = false
    fetch('/gates/config', { cache: 'no-store' })
      .then((res) => {
        if (!res.ok) throw new Error(`HTTP ${res.status}`)
        return res.json() as Promise<GateConfig>
      })
      .then((cfg) => {
        if (cancelled) return
        const v = fromGateConfig(cfg)
        setLatencyMs(v.latencyMs)
        setFailurePercent(v.failurePercent)
        appliedRef.current = cfg
        setApplied(cfg)
      })
      .catch(() => {
        if (!cancelled) setMessage({ text: 'Không đọc được cấu hình của turnstile-mock.', kind: 'bad' })
      })
    return () => {
      cancelled = true
    }
  }, [])

  // Chỉ một PUT chạy cùng lúc; yêu cầu đến trong lúc chờ được giữ lại và gửi sau, không bị bỏ.
  const commit = useCallback(async (cfg: GateConfig) => {
    wanted.current = cfg
    if (pending.current) return
    pending.current = true
    try {
      while (wanted.current) {
        const next = wanted.current
        wanted.current = null
        const cur = appliedRef.current
        if (cur && cur.latencyMs === next.latencyMs && cur.failureRate === next.failureRate) continue
        setMessage({ text: 'Đang áp dụng…', kind: 'info' })
        try {
          const res = await fetch('/gates/config', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(next),
          })
          if (res.status === 204) {
            appliedRef.current = next
            setApplied(next)
            setMessage({ text: 'Đã áp dụng.', kind: 'ok' })
          } else {
            const problem = (await res.json().catch(() => null)) as { detail?: string } | null
            setMessage({ text: `Lỗi ${res.status}: ${problem?.detail ?? 'không rõ'}`, kind: 'bad' })
          }
        } catch {
          setMessage({ text: 'Không gọi được turnstile-mock.', kind: 'bad' })
        }
      }
    } finally {
      pending.current = false
    }
  }, [])

  // Gửi PUT khi thả slider (chuột, cảm ứng) hoặc khi đổi giá trị bằng phím mũi tên/Page/Home/End,
  // không gửi mỗi lần kéo. Giá trị không đổi so với mock thì commit() bỏ qua.
  const commitCurrent = () => void commit(toGateConfig(latencyMs, failurePercent))
  const commitOnKey = (e: KeyboardEvent) => {
    if (SLIDER_KEYS.has(e.key)) commitCurrent()
  }

  return (
    <section className="pn-card" aria-labelledby="pn-gate">
      <h2 id="pn-gate" className="pn-card-title">turnstile-mock</h2>
      <label className="pn-slider">
        <span className="pn-slider-head">
          <span>Độ trễ mở cổng</span>
          <output className="pn-mono">{latencyMs} ms</output>
        </span>
        <input
          type="range"
          min={0}
          max={LATENCY_MAX_MS}
          step={50}
          value={latencyMs}
          onChange={(e) => setLatencyMs(Number(e.target.value))}
          onPointerUp={commitCurrent}
          onKeyUp={commitOnKey}
        />
      </label>
      <label className="pn-slider">
        <span className="pn-slider-head">
          <span>Tỉ lệ lỗi</span>
          <output className="pn-mono">{failurePercent}%</output>
        </span>
        <input
          type="range"
          min={0}
          max={FAILURE_MAX_PERCENT}
          step={1}
          value={failurePercent}
          onChange={(e) => setFailurePercent(Number(e.target.value))}
          onPointerUp={commitCurrent}
          onKeyUp={commitOnKey}
        />
      </label>
      <div className="pn-row">
        <button
          type="button"
          className="pn-btn"
          onClick={() => {
            setLatencyMs(DEFAULT_CONFIG.latencyMs)
            setFailurePercent(0)
            void commit(DEFAULT_CONFIG)
          }}
        >
          Về mặc định
        </button>
        {applied && (
          <span className="pn-help">
            Mock đang dùng: {applied.latencyMs} ms, lỗi {Math.round(applied.failureRate * 100)}%
          </span>
        )}
      </div>
      <p className="pn-message" role="status" aria-live="polite" data-kind={message?.kind ?? 'info'}>
        {message?.text ?? ''}
      </p>
    </section>
  )
}

function KeyCard() {
  return (
    <section className="pn-card" aria-labelledby="pn-key">
      <h2 id="pn-key" className="pn-card-title">Khóa ký Ed25519</h2>
      <p className="pn-help">
        M2 chưa có API quản trị để thu hồi khóa ký, nên panel không có nút thu hồi. Kiosk từ chối mã ký bằng khóa
        <code> REVOKED</code> với lý do <code>key-unknown</code>; kịch bản thu hồi khóa trình bày ở Mục 13 của báo cáo.
      </p>
    </section>
  )
}

function AttackCard() {
  return (
    <section className="pn-card" aria-labelledby="pn-attack">
      <h2 id="pn-attack" className="pn-card-title">Thử tấn công</h2>
      <p className="pn-strong">Phát lại mã cũ</p>
      <p className="pn-help">
        Đưa ảnh chụp màn hình QR của lượt trước vào K1. Kết quả mong đợi: <code>Từ chối: mã đã dùng</code> khi LAN còn,
        hoặc <code>Từ chối: mã hết hạn</code> khi mã đã quá 30 giây ± 1 bước.
      </p>
    </section>
  )
}

function OutboxCard({ kiosks, now }: { kiosks: KioskMap; now: number }) {
  const ids = Object.keys(kiosks).sort()
  return (
    <section className="pn-card" aria-labelledby="pn-outbox">
      <h2 id="pn-outbox" className="pn-card-title">Outbox từng kiosk</h2>
      {ids.length === 0 ? (
        <p className="pn-help">Chưa nhận heartbeat nào. Kiosk gửi heartbeat mỗi 5 giây.</p>
      ) : (
        <div className="pn-outbox">
          {ids.map((id) => {
            const k = kiosks[id]
            const stale = isHeartbeatStale(k, now)
            return (
              <div key={id} className="pn-outbox-item">
                <span className="pn-big" data-tone={stale ? 'warn' : k.outboxSize ? 'warn' : 'ok'}>
                  {stale || k.outboxSize === null ? '?' : k.outboxSize}
                </span>
                {stale ? (
                  <span className="pn-help" data-tone="warn">{id} mất heartbeat, số outbox chưa rõ</span>
                ) : (
                  <>
                    <span className="pn-strong">
                      {id} chờ gửi{k.online ? '' : ' · offline'}
                    </span>
                    <span className="pn-help">
                      {k.lastSyncAt ? `Đồng bộ lần cuối ${formatClock(k.lastSyncAt)}` : 'Chưa có lô nào được gửi'}
                    </span>
                  </>
                )}
              </div>
            )
          })}
        </div>
      )}
    </section>
  )
}

function EventTable({ rows }: { rows: EventRow[] }) {
  return (
    <section className="pn-card pn-wide" aria-labelledby="pn-events">
      <h2 id="pn-events" className="pn-card-title">Sự kiện gần nhất</h2>
      <div className="pn-table-wrap">
        <table className="pn-table">
          <thead>
            <tr>
              <th scope="col">Giờ</th>
              <th scope="col">eventId</th>
              <th scope="col">Cổng</th>
              <th scope="col">Nhân viên</th>
              <th scope="col">Kết quả</th>
              <th scope="col">Đã đồng bộ</th>
            </tr>
          </thead>
          <tbody>
            {rows.length === 0 ? (
              <tr>
                <td colSpan={6} className="pn-empty">Chưa có sự kiện. Chạy kịch bản 1 để bắt đầu.</td>
              </tr>
            ) : (
              rows.map((r) => (
                <tr key={r.key}>
                  <td className="pn-mono">{formatClock(r.at)}</td>
                  <td className="pn-mono" title={r.eventId ?? undefined}>{r.eventId ? r.eventId.slice(0, 8) : '–'}</td>
                  <td className="pn-mono">{r.gateId}</td>
                  <td className="pn-mono">{r.employeeId ?? '–'}</td>
                  <td><span className="pn-badge" data-tone={r.tone}>{r.result}</span></td>
                  <td><span className="pn-badge" data-tone={r.syncedTone}>{r.synced}</span></td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
      <p className="pn-help">Cột Đã đồng bộ suy từ heartbeat gần nhất của kiosk lúc cổng mở.</p>
    </section>
  )
}

export default function Panel() {
  const now = useNow(1000)
  const [kiosks, setKiosks] = useState<KioskMap>({})
  const [rows, setRows] = useState<EventRow[]>([])
  const [sse, setSse] = useState<'connecting' | 'open' | 'error'>('connecting')
  const kiosksRef = useRef<KioskMap>({})

  useEffect(() => {
    document.title = 'TMC · Bảng điều khiển demo'
    const handle = (name: (typeof SSE_EVENTS)[number], e: MessageEvent<string>) => {
      let data: unknown
      try {
        data = JSON.parse(e.data)
      } catch {
        return
      }
      if (name === 'kiosk-heartbeat') {
        kiosksRef.current = applyHeartbeat(kiosksRef.current, data, Date.now())
        setKiosks(kiosksRef.current)
        return
      }
      const offline = anyKioskOffline(kiosksRef.current, Date.now())
      setRows((prev) => pushEventRow(prev, toEventRow(name, data, offline)))
    }

    // EventSource tự nối lại khi rớt mạng, nhưng đóng hẳn nếu lần nối lại nhận lỗi HTTP (mock dừng → proxy trả 502).
    // Khi đó tự tạo EventSource mới sau SSE_RETRY_MS, giống trang cổng của turnstile-mock.
    let source: EventSource | null = null
    let retry: number | undefined
    let disposed = false
    const connect = () => {
      const es = new EventSource('/gates/stream')
      source = es
      es.onopen = () => setSse('open')
      es.onerror = () => {
        setSse('error')
        if (es.readyState === EventSource.CLOSED && !disposed) {
          es.close()
          retry = window.setTimeout(connect, SSE_RETRY_MS)
        }
      }
      SSE_EVENTS.forEach((name) => es.addEventListener(name, (e) => handle(name, e as MessageEvent<string>)))
    }
    connect()
    return () => {
      disposed = true
      window.clearTimeout(retry)
      source?.close()
    }
  }, [])

  return (
    <main className="pn-shell">
      <header className="pn-header">
        <div>
          <p className="pn-kicker">TMC · M2 demo</p>
          <h1 className="pn-title">Bảng điều khiển</h1>
        </div>
        <span className="pn-badge" data-tone={sse === 'open' ? 'ok' : 'warn'} role="status">
          {sse === 'open' ? 'SSE đã kết nối' : sse === 'error' ? 'Mất SSE, đang kết nối lại' : 'Đang kết nối SSE…'}
        </span>
      </header>
      <div className="pn-grid">
        <BackendCard />
        <GateConfigCard />
        <OutboxCard kiosks={kiosks} now={now} />
        <KeyCard />
        <AttackCard />
        <EventTable rows={rows} />
      </div>
    </main>
  )
}
