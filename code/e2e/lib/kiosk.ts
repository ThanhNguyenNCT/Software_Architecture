import { expect, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { contextOptions, KIOSK_ID, KIOSK_URL } from './env';

/**
 * Camera giả cho kiosk: thay navigator.mediaDevices.getUserMedia bằng canvas.captureStream().
 * Canvas nền trắng 1280×720, vẽ SVG mã QR mà web-portal đang hiện ở giữa (600×600). Kiosk vẫn đi đúng
 * đường thật: qrCamera.ts đọc frame bằng jsQR → scanner (xác minh Ed25519, claim, outbox, cổng).
 *
 * Đồng thời ghi thời điểm (performance.now) để đo QA-01:
 * - fedAt: frame đầu tiên có mã mới được vẽ lên camera giả;
 * - mỗi lần tiêu đề kết quả (h2 trong vùng aria-live) đổi chữ → results[{t, title, detail}].
 */
export const FAKE_CAMERA_INIT = `(() => {
  const W = 1280, H = 720, S = 600;
  const canvas = document.createElement('canvas');
  canvas.width = W; canvas.height = H;
  const ctx = canvas.getContext('2d');
  let img = null, pending = false;
  const st = { fedAt: null, results: [], frames: 0 };
  window.__e2e = st;
  function paint() {
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, W, H);
    if (img) {
      ctx.drawImage(img, (W - S) / 2, (H - S) / 2, S, S);
      if (pending) { st.fedAt = performance.now(); pending = false; }
    }
    st.frames++;
    requestAnimationFrame(paint);
  }
  requestAnimationFrame(paint);
  window.__e2eShowQr = (svg) => new Promise((resolve, reject) => {
    const i = new Image();
    i.onload = () => { st.results = []; img = i; pending = true; resolve(true); };
    i.onerror = () => reject(new Error('không vẽ được SVG'));
    i.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg);
  });
  window.__e2eBlank = () => { img = null; };
  const md = navigator.mediaDevices || {};
  md.getUserMedia = async () => canvas.captureStream(30);
  md.enumerateDevices = async () => [{ kind: 'videoinput', deviceId: 'e2e-fake', label: 'E2E fake camera', groupId: 'e2e' }];
  let lastTitle = null;
  const record = () => {
    const box = document.querySelector('[aria-live="polite"]');
    const h2 = box && box.querySelector('h2');
    const title = h2 ? h2.textContent.trim() : null;
    if (title && title !== lastTitle) {
      lastTitle = title;
      const p = box.querySelector('p');
      st.results.push({ t: performance.now(), title, detail: p ? p.textContent.trim() : '' });
    }
  };
  new MutationObserver(record).observe(document, { subtree: true, childList: true, characterData: true });
})();`;

/** Tiêu đề kết quả trong App.tsx (handleCode). */
export const TITLE = {
  verifying: 'Đang xác minh mã QR...',
  granted: 'Chấm công thành công',
  grantedNoGate: 'Đã ghi nhận chấm công',
  denied: 'Không thể xác nhận mã QR',
  unavailable: 'Kiosk chưa thể ghi nhận chấm công',
  recent: 'Bạn vừa chấm công',
} as const;

export interface ScanResult {
  title: string;
  detail: string;
  /** ms từ frame đầu tiên có mã tới khi kết quả cuối hiện (gồm cả jsQR đọc frame). */
  frameToResultMs: number;
  /** ms từ khi kiosk nhận mã ("Đang xác minh mã QR...") tới khi kết quả cuối hiện; null nếu không qua bước đó. */
  acceptToResultMs: number | null;
}

export interface KioskSession {
  context: BrowserContext;
  page: Page;
  /** Bấm "Bật camera" sau khi kiosk báo sẵn sàng. */
  startCamera(): Promise<void>;
  /** Đưa mã lên camera giả và chờ kết quả cuối (khác "Đang xác minh"). */
  scan(svg: string, timeoutMs?: number): Promise<ScanResult>;
  /** Bỏ mã khỏi khung hình (qrCamera.ts cần ≥ 5 s trống mới đọc lại cùng mã). */
  blank(): Promise<void>;
  /** Số trong nhãn "<n> sự kiện chờ gửi" ở header. */
  outboxCount(): Promise<number>;
  close(): Promise<void>;
}

export async function openKiosk(
  browser: Browser,
  opts: { query?: string; context?: BrowserContext } = {},
): Promise<KioskSession> {
  const context =
    opts.context ??
    (await browser.newContext(contextOptions('kiosk', 1280, 800)));
  await context.addInitScript(FAKE_CAMERA_INIT);
  const page = await context.newPage();
  await page.goto(`${KIOSK_URL}/${opts.query ?? `?kioskId=${KIOSK_ID}`}`);
  await expect(page.getByRole('heading', { name: 'Kiosk chấm công' })).toBeVisible();

  const session: KioskSession = {
    context,
    page,
    async startCamera() {
      await expect(page.getByText('Kiosk đã sẵn sàng.', { exact: true })).toBeVisible({ timeout: 30_000 });
      const btn = page.getByRole('button', { name: 'Bật camera' });
      await expect(btn).toBeEnabled({ timeout: 30_000 });
      await btn.click();
      await expect(page.getByText('Camera đang bật', { exact: true })).toBeVisible({ timeout: 15_000 });
    },
    async scan(svg, timeoutMs = 15_000) {
      await page.evaluate((s) => (window as unknown as { __e2eShowQr(s: string): Promise<boolean> }).__e2eShowQr(s), svg);
      const handle = await page.waitForFunction(
        (verifying) => {
          const st = (window as unknown as { __e2e: { fedAt: number | null; results: { t: number; title: string; detail: string }[] } }).__e2e;
          const final = st.results.find((r) => r.title !== verifying);
          if (!final || st.fedAt === null) return null;
          const accept = st.results.find((r) => r.title === verifying);
          return {
            title: final.title,
            detail: final.detail,
            frameToResultMs: final.t - st.fedAt,
            acceptToResultMs: accept ? final.t - accept.t : null,
          };
        },
        TITLE.verifying,
        { timeout: timeoutMs, polling: 50 },
      );
      return (await handle.jsonValue()) as ScanResult;
    },
    async blank() {
      await page.evaluate(() => (window as unknown as { __e2eBlank(): void }).__e2eBlank());
    },
    async outboxCount() {
      const text = await page.locator('header').getByText(/sự kiện chờ gửi$/).innerText();
      return Number(/(\d+)/.exec(text)?.[1] ?? NaN);
    },
    async close() {
      if (!opts.context) await context.close();
    },
  };
  return session;
}

/** Tách mã khỏi khung hình đủ lâu để qrCamera.ts cho đọc lại (QR_RESET_DELAY_MS = 5000). */
export async function blankFor(kiosk: KioskSession, ms = 6_000): Promise<void> {
  await kiosk.blank();
  await kiosk.page.waitForTimeout(ms);
}
