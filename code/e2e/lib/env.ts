import { execFileSync } from 'node:child_process';
import { mkdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

export const E2E_DIR = resolve(__dirname, '..');
export const INFRA_DIR = resolve(E2E_DIR, '../infra');

/** Thư mục kết quả của lần chạy; scripts/run-demo.sh đặt E2E_ARTIFACTS=artifacts/<timestamp>. */
export const ARTIFACTS = resolve(process.env.E2E_ARTIFACTS ?? join(E2E_DIR, 'artifacts', 'local'));
export const SHOTS_DIR = join(ARTIFACTS, 'screenshots');
mkdirSync(SHOTS_DIR, { recursive: true });

function readDotEnv(): Record<string, string> {
  const out: Record<string, string> = {};
  try {
    for (const line of readFileSync(join(INFRA_DIR, '.env'), 'utf8').split('\n')) {
      const m = /^\s*([A-Z0-9_]+)\s*=\s*(.*)\s*$/.exec(line);
      if (m) out[m[1]] = m[2];
    }
  } catch {
    /* chưa có .env: dùng mặc định của .env.example */
  }
  return out;
}

const dotenv = readDotEnv();
const portalPort = dotenv.PORTAL_HTTPS_PORT ?? '443';
const kioskPort = dotenv.KIOSK_HTTPS_PORT ?? '8443';

export const PORTAL_URL = process.env.E2E_PORTAL_URL ?? `https://localhost${portalPort === '443' ? '' : `:${portalPort}`}`;
export const KIOSK_URL = process.env.E2E_KIOSK_URL ?? `https://localhost:${kioskPort}`;
/** Trang cổng mô phỏng của turnstile-mock (chỉ mở trên localhost của laptop). */
export const GATE_URL = process.env.E2E_GATE_URL ?? 'http://localhost:8081';

export const PG_USER = dotenv.POSTGRES_USER ?? 'tmc';
export const PG_DB = dotenv.POSTGRES_DB ?? 'tmc_attendance';

/** Giá trị demo công khai (code/infra/.env.example, db/dev/R__dev_seed.sql). */
export const KIOSK_KEY = dotenv.KIOSK_KEY ?? 'dev-kiosk-key-BD-K01';
export const KIOSK_ID = dotenv.KIOSK_ID ?? 'BD-K01';
export const GATE_ID = dotenv.KIOSK_GATE_ID ?? 'BD-G01';
export const DEMO_PASSWORD = 'dev-password';

/** Tài khoản seed (R__dev_seed.sql). A001 có cả ADMIN và EMPLOYEE. E900 bị REVOKED và không có app_user. */
export const EMPLOYEES = {
  E001: { code: 'E001', id: 100001, name: 'Nguyễn Văn An' },
  E002: { code: 'E002', id: 100004, name: 'Phạm Thị Dung' },
  E003: { code: 'E003', id: 100005, name: 'Hoàng Văn Em' },
  A001: { code: 'A001', id: 100003, name: 'Lê Văn Cường' },
} as const;
export type EmployeeKey = keyof typeof EMPLOYEES;

const COMPOSE_ARGS = ['compose', '-f', join(INFRA_DIR, 'docker-compose.yml'), '-f', join(E2E_DIR, 'compose.e2e.yml')];

export function compose(...args: string[]): string {
  return execFileSync('docker', [...COMPOSE_ARGS, ...args], {
    cwd: INFRA_DIR,
    encoding: 'utf8',
    stdio: ['pipe', 'pipe', 'pipe'],
  });
}

/** Chạy SQL trên PostgreSQL demo, trả các dòng (cột ngăn bởi '|'). */
export function psql(sql: string): string[] {
  const out = execFileSync(
    'docker',
    [...COMPOSE_ARGS, 'exec', '-T', 'postgres', 'psql', '-U', PG_USER, '-d', PG_DB, '-At', '-v', 'ON_ERROR_STOP=1', '-c', sql],
    { cwd: INFRA_DIR, encoding: 'utf8' },
  );
  return out.split('\n').filter((l) => l.length > 0);
}

export async function sleep(ms: number): Promise<void> {
  await new Promise((r) => setTimeout(r, ms));
}

/** Đợi tới khi fn() trả truthy hoặc hết timeout. */
export async function waitUntil<T>(fn: () => T | Promise<T>, timeoutMs: number, label: string, everyMs = 1000): Promise<T> {
  const deadline = Date.now() + timeoutMs;
  let last: unknown;
  for (;;) {
    try {
      const v = await fn();
      if (v) return v;
    } catch (e) {
      last = e;
    }
    if (Date.now() > deadline) throw new Error(`Hết thời gian chờ: ${label}${last ? ` (${String(last)})` : ''}`);
    await sleep(everyMs);
  }
}

/**
 * Tùy chọn cho các context tự mở (web-portal, kiosk, cổng): context tự mở không được `use.video` của
 * config ghi hình, nên bật recordVideo ở đây. Video nằm ở artifacts/<lần chạy>/videos/<tên>-*.webm.
 */
export function contextOptions(name: string, width: number, height: number) {
  return {
    viewport: { width, height },
    ignoreHTTPSErrors: true,
    locale: 'vi-VN',
    timezoneId: 'Asia/Ho_Chi_Minh',
    recordVideo: { dir: join(ARTIFACTS, 'videos', name), size: { width, height } },
  };
}
