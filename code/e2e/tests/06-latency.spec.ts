import { expect, test } from '@playwright/test';
import { writeFileSync } from 'node:fs';
import { cpus, totalmem, release } from 'node:os';
import { join } from 'node:path';
import { ARTIFACTS, type EmployeeKey } from '../lib/env';
import { blankFor, openKiosk, TITLE, type ScanResult } from '../lib/kiosk';
import { openPortal, type PortalSession } from '../lib/portal';
import { shot } from '../lib/stack';

// QA-01 (#112): thời gian từ khi kiosk tiếp nhận dữ liệu QR tới khi hiện kết quả, ngưỡng 2 s.
// Đo trên Chromium headless của laptop chạy cả stack (KHÔNG phải điện thoại). Mỗi nhân viên chỉ được cho qua
// 1 lần mỗi bước 30 s (nonce dùng một lần), nên xoay vòng 4 nhân viên seed để có ≥ 30 mẫu trong ~4–5 phút.
const TARGET_SAMPLES = Number(process.env.E2E_LATENCY_SAMPLES ?? 30);
const THRESHOLD_MS = 2_000;

function percentile(sorted: number[], p: number): number {
  if (sorted.length === 0) return NaN;
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1));
  return sorted[idx];
}

function summarize(values: number[]) {
  const s = [...values].sort((a, b) => a - b);
  const round = (n: number) => Math.round(n * 10) / 10;
  return { n: s.length, p50: round(percentile(s, 50)), p95: round(percentile(s, 95)), max: round(s[s.length - 1] ?? NaN), min: round(s[0] ?? NaN) };
}

test('QA-01 đo thời gian một lượt quét ở kiosk (≥ 30 mẫu, p50/p95/max)', async ({ browser }) => {
  test.setTimeout(15 * 60_000);
  const kiosk = await openKiosk(browser);
  const keys: EmployeeKey[] = ['E001', 'E002', 'E003', 'A001'];
  const portals: PortalSession[] = [];
  for (const k of keys) portals.push(await openPortal(browser, k));
  await kiosk.startCamera();

  const samples: (ScanResult & { employee: string; timeStep: number })[] = [];
  let round = 0;
  while (samples.length < TARGET_SAMPLES) {
    // Đầu mỗi vòng: đợi bước 30 s mới để cả 4 nhân viên đều có mã chưa dùng.
    const step = (await portals[0].nextQr()).timeStep;
    for (let i = 0; i < portals.length && samples.length < TARGET_SAMPLES; i++) {
      const qr = await portals[i].currentQr(step);
      const r = await kiosk.scan(qr.svg);
      expect(r.title, `vòng ${round}, ${keys[i]}`).toBe(TITLE.granted);
      samples.push({ ...r, employee: keys[i], timeStep: qr.timeStep });
      // Bỏ mã khỏi khung hình giữa hai người, như người sau bước tới.
      await blankFor(kiosk, 700);
    }
    round++;
  }
  await shot(kiosk.page, 'qa01-01-kiosk-sau-khi-do');

  const frame = summarize(samples.map((s) => s.frameToResultMs));
  const accepted = samples.filter((s) => s.acceptToResultMs !== null).map((s) => s.acceptToResultMs as number);
  const verify = summarize(accepted);
  const meta = {
    measuredAt: new Date().toISOString(),
    environment: {
      browser: `Chromium headless ${browser.version()}`,
      host: `${cpus()[0]?.model ?? '?'} × ${cpus().length}, RAM ${Math.round(totalmem() / 2 ** 30)} GB, Linux ${release()}`,
      network: 'localhost (trình duyệt và docker compose trên cùng laptop, qua proxy nginx HTTPS)',
      turnstileLatencyMs: 'TURNSTILE_DEFAULT_LATENCY_MS trong code/infra/.env (mặc định 120)',
    },
    thresholdMs: THRESHOLD_MS,
    frameToResult: frame,
    acceptToResult: verify,
    samples,
  };
  writeFileSync(join(ARTIFACTS, 'qa01-latency.json'), JSON.stringify(meta, null, 2));
  writeFileSync(
    join(ARTIFACTS, 'qa01-latency.md'),
    [
      `# QA-01: thời gian một lượt quét ở kiosk (${meta.measuredAt})`,
      '',
      `- Số mẫu: ${frame.n} lượt cho qua (4 nhân viên seed xoay vòng), ngưỡng ${THRESHOLD_MS} ms`,
      `- Trình duyệt: ${meta.environment.browser}; máy: ${meta.environment.host}`,
      `- Mạng: ${meta.environment.network}`,
      `- Cổng mô phỏng: ${meta.environment.turnstileLatencyMs}`,
      '',
      '| Khoảng đo | n | p50 (ms) | p95 (ms) | max (ms) |',
      '|---|---|---|---|---|',
      `| Frame camera có mã → hiện kết quả (gồm jsQR đọc frame) | ${frame.n} | ${frame.p50} | ${frame.p95} | ${frame.max} |`,
      `| Kiosk nhận mã ("Đang xác minh") → hiện kết quả (xác minh Ed25519, scan-claims, outbox, mở cổng) | ${verify.n} | ${verify.p50} | ${verify.p95} | ${verify.max} |`,
      '',
      'Giới hạn: đo trên laptop bằng camera giả (canvas), không phải điện thoại thật qua Wi-Fi; chưa có tải nền.',
      '',
    ].join('\n'),
  );

  expect(frame.n).toBeGreaterThanOrEqual(TARGET_SAMPLES);
  expect.soft(frame.p95, 'p95 frame → kết quả ≤ 2 s').toBeLessThanOrEqual(THRESHOLD_MS);

  for (const p of portals) await p.close();
  await kiosk.close();
});
