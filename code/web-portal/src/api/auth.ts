import type { components } from './schema'

const API_BASE = '/api'
const USE_MOCK_API = import.meta.env.VITE_USE_MOCK_API === 'true'

export type LoginRequest = components['schemas']['LoginRequest']
export type EmployeeProfile = components['schemas']['Me']
export type QrCodeData = components['schemas']['QrCode']

interface ProblemDetails {
  type?: string
  title?: string
  detail?: string
  status?: number
}

type ErrorContext = 'login' | 'session' | 'logout' | 'qr'

const MOCK_EMPLOYEE: EmployeeProfile = {
  employeeId: 100042,
  employeeCode: 'NV100042',
  fullName: 'Nguyễn Văn An',
  roles: ['EMPLOYEE'],
}

const MOCK_SESSION_KEY = 'tmc-mock-session'

export class ApiError extends Error {
  readonly type: string
  readonly status: number

  constructor(message: string, type: string, status: number) {
    super(message)
    this.name = 'ApiError'
    this.type = type
    this.status = status
  }
}

function readCsrfCookie(): string | null {
  const csrfCookie = document.cookie
    .split('; ')
    .find((cookie) => cookie.startsWith('XSRF-TOKEN='))

  if (!csrfCookie) return null
  return csrfCookie.substring('XSRF-TOKEN='.length)
}

async function readProblem(response: Response): Promise<ProblemDetails> {
  try {
    return (await response.json()) as ProblemDetails
  } catch {
    return {}
  }
}

function getErrorMessage(
  problem: ProblemDetails,
  status: number,
  context: ErrorContext,
): string {
  switch (problem.type) {
    case 'https://tmc.example/problems/unauthenticated':
      return context === 'login'
        ? 'Mã nhân viên hoặc mật khẩu không chính xác.'
        : 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.'
    case 'https://tmc.example/problems/employee-revoked':
      return 'Tài khoản nhân viên đã bị thu hồi quyền truy cập.'
    case 'https://tmc.example/problems/forbidden':
      return 'Yêu cầu bị từ chối. Vui lòng tải lại trang và thử lại.'
    case 'https://tmc.example/problems/validation-failed':
      return problem.detail || 'Thông tin gửi lên không hợp lệ.'
    default:
      if (status >= 500) {
        return 'Máy chủ đang gặp sự cố. Vui lòng thử lại sau.'
      }
      return problem.detail || (
        context === 'logout'
          ? 'Không thể đăng xuất. Vui lòng thử lại.'
          : context === 'qr'
            ? 'Không thể tải mã QR. Vui lòng thử lại.'
            : 'Không thể kết nối với máy chủ. Vui lòng thử lại.'
      )
  }
}

function createApiError(
  problem: ProblemDetails,
  status: number,
  context: ErrorContext,
): ApiError {
  return new ApiError(
    getErrorMessage(problem, status, context),
    problem.type || 'about:blank',
    status,
  )
}

function isMockLoggedIn(): boolean {
  return localStorage.getItem(MOCK_SESSION_KEY) === 'true'
}

async function initializeCsrf(): Promise<string> {
  await fetch(`${API_BASE}/me`, {
    method: 'GET',
    credentials: 'include',
    cache: 'no-store',
  })

  const csrfToken = readCsrfCookie()
  if (!csrfToken) {
    throw new Error(
      'Không lấy được CSRF token. Hãy kiểm tra backend và kết nối API.',
    )
  }
  return csrfToken
}

export async function login(request: LoginRequest): Promise<void> {
  if (USE_MOCK_API) {
    await new Promise((resolve) => window.setTimeout(resolve, 350))

    if (
      request.employeeCode !== 'NV100042' ||
      request.password !== 'TMC123456'
    ) {
      throw new ApiError(
        'Mã nhân viên hoặc mật khẩu không chính xác.',
        'https://tmc.example/problems/unauthenticated',
        401,
      )
    }

    localStorage.setItem(MOCK_SESSION_KEY, 'true')
    return
  }

  const csrfToken = await initializeCsrf()
  const response = await fetch(`${API_BASE}/auth/login`, {
    method: 'POST',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      'X-XSRF-TOKEN': csrfToken,
    },
    body: JSON.stringify(request),
  })

  if (response.status !== 204) {
    throw createApiError(await readProblem(response), response.status, 'login')
  }

  if (!readCsrfCookie()) {
    throw new Error(
      'Đăng nhập thành công nhưng không đọc được CSRF token mới. Hãy tải lại trang.',
    )
  }
}

export async function getMe(): Promise<EmployeeProfile> {
  if (USE_MOCK_API) {
    await new Promise((resolve) => window.setTimeout(resolve, 150))
    if (!isMockLoggedIn()) {
      throw new ApiError(
        'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.',
        'https://tmc.example/problems/unauthenticated',
        401,
      )
    }
    return MOCK_EMPLOYEE
  }

  const response = await fetch(`${API_BASE}/me`, {
    method: 'GET',
    credentials: 'include',
    cache: 'no-store',
  })

  if (!response.ok) {
    throw createApiError(await readProblem(response), response.status, 'session')
  }
  return (await response.json()) as EmployeeProfile
}

export async function getCurrentQr(): Promise<QrCodeData> {
  if (USE_MOCK_API) {
    await new Promise((resolve) => window.setTimeout(resolve, 200))
    if (!isMockLoggedIn()) {
      throw new ApiError(
        'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.',
        'https://tmc.example/problems/unauthenticated',
        401,
      )
    }

    const now = Date.now()
    const mockQr = {
      code: `TMC-MOCK-${crypto.randomUUID()}`,
      timeStep: Math.floor(now / 30_000),
      expiresAt: new Date(now + 30_000).toISOString(),
      keyVersion: 1,
      serverTime: new Date(now).toISOString(),
    }

    return mockQr
  }

  const response = await fetch(`${API_BASE}/qr/current`, {
    method: 'GET',
    credentials: 'include',
    cache: 'no-store',
    headers: { Accept: 'application/json' },
  })

  if (!response.ok) {
    throw createApiError(await readProblem(response), response.status, 'qr')
  }
  return (await response.json()) as QrCodeData
}

export async function logout(): Promise<void> {
  if (USE_MOCK_API) {
    localStorage.removeItem(MOCK_SESSION_KEY)
    return
  }

  let csrfToken = readCsrfCookie()
  if (!csrfToken) csrfToken = await initializeCsrf()

  const response = await fetch(`${API_BASE}/auth/logout`, {
    method: 'POST',
    credentials: 'include',
    headers: { 'X-XSRF-TOKEN': csrfToken },
  })

  if (response.status !== 204) {
    throw createApiError(await readProblem(response), response.status, 'logout')
  }
}
