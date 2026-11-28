import { expect, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { contextOptions, DEMO_PASSWORD, EMPLOYEES, PORTAL_URL, type EmployeeKey } from './env';

/** Mã QR web-portal đang hiện: body của GET /api/qr/current (schema QrCode) + SVG đã chuẩn hóa để vẽ lên canvas. */
export interface ShownQr {
  code: string;
  timeStep: number;
  keyVersion: number;
  expiresAt: string;
  /** SVG của QRCodeSVG trong `.qr-display`, gắn width/height 600 để vẽ được bằng <img>. */
  svg: string;
}

export interface PortalSession {
  context: BrowserContext;
  page: Page;
  employee: (typeof EMPLOYEES)[EmployeeKey];
  /**
   * Mã đang hiện trên màn hình (chờ tới khi SVG hiển thị đúng timeStep của response gần nhất).
   * `minStep`: chờ tới khi web-portal đã đổi sang bước ≥ minStep (các trang không đổi mã cùng một lúc).
   */
  currentQr(minStep?: number): Promise<ShownQr>;
  /** Đợi web-portal tự đổi sang mã của bước 30 s kế tiếp rồi trả mã đó. */
  nextQr(timeoutMs?: number): Promise<ShownQr>;
  close(): Promise<void>;
}

/** Điền form đăng nhập (App.tsx: #employee-code, #employee-password, button.login-submit). */
export async function fillLogin(page: Page, code: string, password: string): Promise<void> {
  await page.goto(PORTAL_URL + '/');
  await expect(page.locator('#login-title')).toHaveText('Đăng nhập');
  await page.locator('#employee-code').fill(code);
  await page.locator('#employee-password').fill(password);
  await page.locator('form.login-form button.login-submit[type="submit"]').click();
}

export async function openPortal(browser: Browser, key: EmployeeKey): Promise<PortalSession> {
  const employee = EMPLOYEES[key];
  const context = await browser.newContext(contextOptions(`portal-${key}`, 420, 900));
  const page = await context.newPage();

  let latest: Omit<ShownQr, 'svg'> | null = null;
  page.on('response', async (res) => {
    if (!res.url().endsWith('/api/qr/current') || res.status() !== 200) return;
    try {
      const body = (await res.json()) as Omit<ShownQr, 'svg'>;
      latest = { code: body.code, timeStep: body.timeStep, keyVersion: body.keyVersion, expiresAt: body.expiresAt };
    } catch {
      /* body đã bị hủy khi trang điều hướng */
    }
  });

  await fillLogin(page, employee.code, DEMO_PASSWORD);
  await expect(page.locator('#login-title')).toHaveText('Mã QR chấm công', { timeout: 15_000 });
  await expect(page.locator('.employee-details span')).toHaveText(employee.code);
  await expect(page.locator('.qr-display svg')).toBeVisible({ timeout: 15_000 });

  const readShown = async (minStep = 0): Promise<ShownQr> => {
    // `.qr-metadata` ghi "Time step: N"; chờ tới khi khớp response gần nhất để SVG đúng là mã đó.
    await expect
      .poll(async () => {
        const text = await page.locator('.qr-metadata').innerText();
        const m = /Time step:\s*(\d+)/.exec(text);
        return latest !== null && m !== null && Number(m[1]) === latest.timeStep && latest.timeStep >= minStep;
      }, { timeout: 45_000 })
      .toBe(true);
    const svg = await page.locator('.qr-display svg').first().evaluate((el) => {
      const clone = el.cloneNode(true) as SVGSVGElement;
      clone.removeAttribute('style');
      clone.setAttribute('width', '600');
      clone.setAttribute('height', '600');
      clone.setAttribute('xmlns', 'http://www.w3.org/2000/svg');
      return new XMLSerializer().serializeToString(clone);
    });
    return { ...(latest as unknown as Omit<ShownQr, 'svg'>), svg };
  };

  return {
    context,
    page,
    employee,
    currentQr: (minStep?: number) => readShown(minStep),
    async nextQr(timeoutMs = 45_000) {
      const before = (await readShown()).timeStep;
      await expect
        .poll(async () => {
          const m = /Time step:\s*(\d+)/.exec(await page.locator('.qr-metadata').innerText());
          return m ? Number(m[1]) : before;
        }, { timeout: timeoutMs, intervals: [500] })
        .toBeGreaterThan(before);
      return readShown(before + 1);
    },
    async close() {
      await context.close();
    },
  };
}

/** Gọi API bằng session của trang (cookie + CSRF như web-portal: GET /api/me lấy XSRF-TOKEN). */
export async function apiPostWithCsrf(page: Page, path: string): Promise<number> {
  return page.evaluate(async (p) => {
    const readCsrf = () => document.cookie.split('; ').find((c) => c.startsWith('XSRF-TOKEN='))?.substring(11) ?? '';
    if (!readCsrf()) await fetch('/api/me', { credentials: 'include', cache: 'no-store' });
    const res = await fetch(p, { method: 'POST', credentials: 'include', headers: { 'X-XSRF-TOKEN': readCsrf() } });
    return res.status;
  }, path);
}
