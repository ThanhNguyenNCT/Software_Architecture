import { expect, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { contextOptions, GATE_ID, GATE_URL, KIOSK_ID } from './env';

/**
 * Trang cổng 3D của turnstile-mock (static/index.html + gate-page.js). Cổng nghe SSE /gates/stream:
 * gate-opened → data-state "ok" (hoặc "warn" nếu heartbeat gần nhất của kiosk báo offline),
 * gate-rejected → "bad", rồi tự về "idle" sau ~3 s. Vì trạng thái chỉ giữ vài giây, trang ghi lại mọi lần
 * đổi data-state vào window.__gateStates để test kiểm sau.
 */
const RECORDER = `(() => {
  window.__gateStates = [];
  const attach = () => {
    const root = document.querySelector('section.gb');
    if (!root) return setTimeout(attach, 50);
    const status = root.querySelector('[data-status-text]');
    new MutationObserver(() => {
      window.__gateStates.push({ t: Date.now(), state: root.getAttribute('data-state'), text: status ? status.textContent : '' });
    }).observe(root, { attributes: true, attributeFilter: ['data-state'] });
  };
  attach();
})();`;

export interface GateEntry {
  t: number;
  state: 'idle' | 'ok' | 'warn' | 'bad';
  text: string;
}

export interface GateSession {
  context: BrowserContext;
  page: Page;
  /** Các trạng thái khác "idle" từ thời điểm `since` (Date.now()). */
  statesSince(since: number): Promise<GateEntry[]>;
  /** Đợi tới khi cổng vào một trong các trạng thái `states` sau `since`. */
  waitFor(states: GateEntry['state'][], since: number, timeoutMs?: number): Promise<GateEntry>;
  close(): Promise<void>;
}

export async function openGate(browser: Browser): Promise<GateSession> {
  const context = await browser.newContext(contextOptions('gate', 900, 760));
  await context.addInitScript(RECORDER);
  const page = await context.newPage();
  await page.goto(`${GATE_URL}/?gate=${GATE_ID}&kiosk=${KIOSK_ID}`);
  await expect(page.locator('#gb-title')).toHaveText(`Cổng ${GATE_ID}`);

  const statesSince = async (since: number) =>
    (await page.evaluate(() => (window as unknown as { __gateStates: GateEntry[] }).__gateStates)).filter(
      (e) => e.t >= since && e.state !== 'idle',
    );

  return {
    context,
    page,
    statesSince,
    async waitFor(states, since, timeoutMs = 10_000) {
      let found: GateEntry | undefined;
      await expect
        .poll(async () => {
          found = (await statesSince(since)).find((e) => states.includes(e.state));
          return found !== undefined;
        }, { timeout: timeoutMs, intervals: [100] })
        .toBe(true);
      return found as GateEntry;
    },
    async close() {
      await context.close();
    },
  };
}
