
import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type FormEvent,
} from 'react'
import { QRCodeSVG } from 'qrcode.react'
import {
  ApiError,
  getCurrentQr,
  getMe,
  login,
  logout,
  type EmployeeProfile,
  type QrCodeData,
} from './api/auth'
import './App.css'

const CURRENT_YEAR = new Date().getFullYear()

function EyeIcon({ visible }: { visible: boolean }) {
  return visible ? (
    <svg viewBox="0 0 24 24" width="20" height="20" fill="none"
      stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"
      strokeLinejoin="round" aria-hidden="true">
      <path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z" />
      <circle cx="12" cy="12" r="3" />
    </svg>
  ) : (
    <svg viewBox="0 0 24 24" width="20" height="20" fill="none"
      stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"
      strokeLinejoin="round" aria-hidden="true">
      <path d="m3 3 18 18" />
      <path d="M10.6 10.6a2 2 0 0 0 2.8 2.8" />
      <path d="M9.9 5.2A10.8 10.8 0 0 1 12 5c6.4 0 10 7 10 7a16 16 0 0 1-3.1 3.8" />
      <path d="M6.2 6.2C3.5 8 2 12 2 12s3.6 7 10 7c1.3 0 2.5-.3 3.5-.8" />
    </svg>
  )
}

function formatCountdown(milliseconds: number): string {
  const seconds = Math.max(0, Math.ceil(milliseconds / 1000))
  return `00:${String(seconds).padStart(2, '0')}`
}

function App() {
  const [employeeCode, setEmployeeCode] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [message, setMessage] = useState('')
  const [messageType, setMessageType] = useState<'error' | 'success' | ''>('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  const [employee, setEmployee] = useState<EmployeeProfile | null>(null)
  const [qr, setQr] = useState<QrCodeData | null>(null)
  const [serverOffset, setServerOffset] = useState(0)
  const [remainingMs, setRemainingMs] = useState(0)
  const [isRefreshingQr, setIsRefreshingQr] = useState(false)
  const [qrError, setQrError] = useState('')
  const [isLoggingOut, setIsLoggingOut] = useState(false)

  const [receivedAt, setReceivedAt] = useState(0)
  const expiryRefreshAttempted = useRef(false)
  const qrRequestInFlight = useRef(false)

  function clearMessage() {
    setMessage('')
    setMessageType('')
  }

  const refreshQr = useCallback(async () => {
    if (qrRequestInFlight.current) return

    qrRequestInFlight.current = true
    setIsRefreshingQr(true)
    setQrError('')

    try {
      const requestStartedAt = Date.now()
      const result = await getCurrentQr()
      const responseReceivedAt = Date.now()

      const serverTime = Date.parse(result.serverTime)
      const expiresAt = Date.parse(result.expiresAt)

      if (
        !Number.isFinite(serverTime) ||
        !Number.isFinite(expiresAt) ||
        !result.code
      ) {
        throw new Error('Dữ liệu QR nhận được từ máy chủ không hợp lệ.')
      }

      // Ước lượng độ lệch đồng hồ dựa trên thời điểm gửi và nhận request.
      const midpoint = (requestStartedAt + responseReceivedAt) / 2
      const offset = serverTime - midpoint

      expiryRefreshAttempted.current = false
      setQr(result)
      setServerOffset(offset)
      setReceivedAt(responseReceivedAt)
      setRemainingMs(expiresAt - (responseReceivedAt + offset))
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        setQr(null)
        setEmployee(null)
        setMessage(error.message)
        setMessageType('error')
        return
      }

      if (error instanceof ApiError && error.type.endsWith('/employee-revoked')) {
        setQr(null)
        setEmployee(null)
        setMessage(error.message)
        setMessageType('error')
        return
      }

      setQrError(
        error instanceof Error
          ? error.message
          : 'Không thể tải mã QR. Vui lòng thử lại.',
      )
    } finally {
      qrRequestInFlight.current = false
      setIsRefreshingQr(false)
    }
  }, [])

  useEffect(() => {
    let cancelled = false

    async function restoreSession() {
      try {
        const profile = await getMe()

        if (cancelled) return

        setEmployee(profile)
        await refreshQr()
      } catch (error) {
        if (cancelled) return

        // 401 nghĩa là chưa đăng nhập hoặc phiên đã hết hạn: giữ màn hình login.
        if (error instanceof ApiError && error.status === 401) {
          return
        }

        if (
          error instanceof ApiError &&
          error.type.endsWith('/employee-revoked')
        ) {
          setMessage(error.message)
          setMessageType('error')
          return
        }

        setMessage(
          error instanceof Error
            ? error.message
            : 'Không thể kiểm tra phiên đăng nhập. Vui lòng thử lại.',
        )
        setMessageType('error')
      } finally {
        if (!cancelled) {
          setIsCheckingSession(false)
        }
      }
    }

    void restoreSession()

    return () => {
      cancelled = true
    }
  }, [refreshQr])

  useEffect(() => {
    if (!qr || !receivedAt) return

    const expiresAt = Date.parse(qr.expiresAt)

    const updateCountdown = () => {
      const remaining = expiresAt - (Date.now() + serverOffset)
      setRemainingMs(Math.max(0, remaining))
    }

    updateCountdown()

    const intervalId = window.setInterval(updateCountdown, 250)

    return () => window.clearInterval(intervalId)
  }, [qr, receivedAt, serverOffset])

  useEffect(() => {
    if (
      !qr ||
      remainingMs > 0 ||
      isRefreshingQr ||
      expiryRefreshAttempted.current
    ) {
      return
    }

    expiryRefreshAttempted.current = true

    const timeoutId = window.setTimeout(() => {
      void refreshQr()
    }, 0)

    return () => window.clearTimeout(timeoutId)
  }, [qr, remainingMs, isRefreshingQr, refreshQr])

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    clearMessage()

    if (!employeeCode.trim() || !password) {
      setMessage('Vui lòng nhập đầy đủ mã nhân viên và mật khẩu.')
      setMessageType('error')
      return
    }

    setIsSubmitting(true)

    try {
      await login({
        employeeCode: employeeCode.trim(),
        password,
      })

      const profile = await getMe()
      setEmployee(profile)
      setQr(null)
      setQrError('')

      setMessage('Đăng nhập thành công.')
      setMessageType('success')

      // Lấy QR đầu tiên sau khi đã xác nhận thông tin nhân viên.
      await refreshQr()
    } catch (error) {
      setEmployee(null)
      setQr(null)

      setMessage(
        error instanceof Error
          ? error.message
          : 'Đã xảy ra lỗi không xác định. Vui lòng thử lại.',
      )
      setMessageType('error')
    } finally {
      setIsSubmitting(false)
    }
  }

  async function handleLogout() {
    setIsLoggingOut(true)
    clearMessage()

    try {
      await logout()
      setEmployee(null)
      setQr(null)
      setQrError('')
      setPassword('')
      setEmployeeCode('')
      setRemainingMs(0)
    } catch (error) {
      setMessage(
        error instanceof Error
          ? error.message
          : 'Không thể đăng xuất. Vui lòng thử lại.',
      )
      setMessageType('error')
    } finally {
      setIsLoggingOut(false)
    }
  }

  function handleEmployeeCodeChange(value: string) {
    setEmployeeCode(value)
    clearMessage()
  }

  function handlePasswordChange(value: string) {
    setPassword(value)
    clearMessage()
  }

  const isQrExpired = Boolean(qr && remainingMs <= 0)

  return (
    <main className="app-shell">
      <div className="login-container">
        <header className="app-brand">
          <div className="app-brand-mark" aria-hidden="true">T</div>
          <div className="app-brand-copy">
            <span className="app-brand-name">TMC Chấm công</span>
            <span className="app-brand-caption">EMPLOYEE PORTAL</span>
          </div>
        </header>

        <section className="login-card" aria-labelledby="login-title">
          <div className="login-hero">
            <span className="login-eyebrow">CỔNG NHÂN VIÊN</span>
            <h1 id="login-title">
              {employee ? 'Mã QR chấm công' : 'Đăng nhập'}
            </h1>
            <p className="login-description">
              {employee
                ? 'Sử dụng mã QR này tại kiosk để chấm công.'
                : 'Đăng nhập để lấy mã QR chấm công và vào cổng.'}
            </p>
          </div>

          {!employee ? (
            <form className="login-form" onSubmit={handleSubmit} noValidate>
              <div className="form-field">
                <label htmlFor="employee-code">Mã nhân viên</label>
                <input
                  id="employee-code"
                  name="employeeCode"
                  type="text"
                  placeholder="Ví dụ: NV100042"
                  autoComplete="username"
                  autoCapitalize="characters"
                  spellCheck={false}
                  value={employeeCode}
                  onChange={(event) =>
                    handleEmployeeCodeChange(event.target.value)
                  }
                  required
                />
                <span className="field-help">
                  Nhập mã nhân viên được cấp bởi công ty.
                </span>
              </div>

              <div className="form-field">
                <label htmlFor="employee-password">Mật khẩu</label>
                <div className="password-control">
                  <input
                    id="employee-password"
                    name="password"
                    type={showPassword ? 'text' : 'password'}
                    placeholder="Nhập mật khẩu"
                    autoComplete="current-password"
                    value={password}
                    onChange={(event) =>
                      handlePasswordChange(event.target.value)
                    }
                    required
                  />
                  <button
                    className="password-toggle"
                    type="button"
                    onClick={() => setShowPassword((current) => !current)}
                    aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                    aria-pressed={showPassword}
                  >
                    <EyeIcon visible={showPassword} />
                  </button>
                </div>
                <span className="field-help">
                  Quên mật khẩu? Liên hệ phòng Nhân sự.
                </span>
              </div>

              {message && (
                <div
                  className={`form-message ${messageType === 'error' ? 'form-message-error' : ''}`}
                  role={messageType === 'error' ? 'alert' : 'status'}
                  aria-live="polite"
                >
                  <span className="message-indicator" aria-hidden="true" />
                  <span>{message}</span>
                </div>
              )}

              <button
                className="login-submit"
                type="submit"
                disabled={isSubmitting}
              >
                <span>{isSubmitting ? 'Đang đăng nhập...' : 'Đăng nhập'}</span>
                {!isSubmitting && (
                  <svg viewBox="0 0 24 24" width="18" height="18"
                    fill="none" stroke="currentColor" strokeWidth="2"
                    strokeLinecap="round" strokeLinejoin="round"
                    aria-hidden="true">
                    <path d="M5 12h14" />
                    <path d="m12 5 7 7-7 7" />
                  </svg>
                )}
              </button>
            </form>
          ) : (
            <div className="qr-screen">
              <div className="employee-summary">
                <div className="employee-avatar" aria-hidden="true">
                  {employee.fullName.trim().charAt(0).toUpperCase()}
                </div>
                <div className="employee-details">
                  <strong>{employee.fullName}</strong>
                  <span>{employee.employeeCode}</span>
                </div>
              </div>

              <div className={`qr-status ${isQrExpired ? 'qr-status-expired' : ''}`}>
                <span className="qr-status-dot" aria-hidden="true" />
                <span>
                  {isQrExpired
                    ? 'Mã QR đã hết hạn'
                    : qr
                      ? 'Mã QR đang hoạt động'
                      : 'Đang tải mã QR'}
                </span>
              </div>

              <div className={`qr-display ${isQrExpired ? 'qr-display-expired' : ''}`}>
                {qr ? (
                  <>
                    <QRCodeSVG
                      value={qr.code}
                      level="M"
                      marginSize={4}
                      bgColor="#ffffff"
                      fgColor="#111111"
                      title="Mã QR chấm công TMC"
                      style={{ width: '100%', height: 'auto' }}
                    />
                    {isQrExpired && (
                      <div className="qr-expired-overlay">
                        <span>MÃ ĐÃ HẾT HẠN</span>
                      </div>
                    )}
                  </>
                ) : (
                  <div className="qr-placeholder">
                    {isRefreshingQr ? 'Đang tải mã QR...' : 'Chưa có mã QR'}
                  </div>
                )}
              </div>

              <div className="qr-countdown">
                <span className="qr-countdown-label">
                  THỜI GIAN CÒN LẠI
                </span>
                <strong>{formatCountdown(remainingMs)}</strong>
              </div>

              <div className="qr-metadata">
                <span>Key version: {qr?.keyVersion ?? '—'}</span>
                <span>Time step: {qr?.timeStep ?? '—'}</span>
              </div>

              {qrError && (
                <div className="form-message form-message-error" role="alert">
                  <span className="message-indicator" aria-hidden="true" />
                  <span>{qrError}</span>
                </div>
              )}

              <button
                className="login-submit qr-retry-button"
                type="button"
                onClick={() => void refreshQr()}
                disabled={isRefreshingQr}
              >
                {isRefreshingQr ? 'Đang tải mã...' : 'Làm mới mã QR'}
              </button>

              <button
                className="logout-button"
                type="button"
                onClick={() => void handleLogout()}
                disabled={isLoggingOut}
              >
                {isLoggingOut ? 'Đang đăng xuất...' : 'Đăng xuất'}
              </button>
            </div>
          )}

          <footer className="login-footer">
            <span className="footer-status-dot" aria-hidden="true" />
            <span>HỆ THỐNG CHẤM CÔNG TMC</span>
          </footer>
        </section>

        <p className="app-copyright">
          © {CURRENT_YEAR} TMC Attendance System
        </p>
      </div>
    </main>
  )
}

export default App
