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
  const failures: { employee: string; round: number; error?: string; title?: string }[] = [];
  const MAX_ATTEMPTS = TARGET_SAMPLES * 3;
  let round = 0;
  let attempts = 0;
  const frame = () => summarize(samples.map((s) => s.frameToResultMs));
  try {
    while (samples.length < TARGET_SAMPLES && attempts < MAX_ATTEMPTS) {
      // Đầu mỗi vòng: đợi bước 30 s mới để cả 4 nhân viên đều có mã chưa dùng.
      const step = (await portals[0].nextQr()).timeStep;
      for (let i = 0; i < portals.length && samples.length < TARGET_SAMPLES; i++) {
        attempts++;
        try {
          const qr = await portals[i].currentQr(step);
          const r = await kiosk.scan(qr.svg);
          if (r.title === TITLE.granted) samples.push({ ...r, employee: keys[i], timeStep: qr.timeStep });
          else failures.push({ employee: keys[i], round, title: r.title });
          // Bỏ mã khỏi khung hình giữa hai người, như người sau bước tới.
          await blankFor(kiosk, 700);
        } catch (e) {
          failures.push({ employee: keys[i], round, error: String(e).slice(0, 300) });
        }
      }
      round++;
    }
    await shot(kiosk.page, 'qa01-01-kiosk-sau-khi-do').catch(() => {});
  } finally {
    const fr = frame();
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
      primaryInterval: 'acceptToResult',
      acceptToResult: verify,
      frameToResult: fr,
      attempts,
      failedSamples: failures.length,
      failures,
      samples,
    };
    writeFileSync(join(ARTIFACTS, 'qa01-latency.json'), JSON.stringify(meta, null, 2));
    writeFileSync(
      join(ARTIFACTS, 'qa01-latency.md'),
      [
        `# QA-01: thời gian một lượt quét ở kiosk (${meta.measuredAt})`,
        '',
        `- Số mẫu cho qua: ${fr.n}/${TARGET_SAMPLES}; lượt thất bại: ${failures.length}/${attempts} (4 nhân viên seed xoay vòng), ngưỡng ${THRESHOLD_MS} ms`,
        `- Trình duyệt: ${meta.environment.browser}; máy: ${meta.environment.host}`,
        `- Mạng: ${meta.environment.network}`,
        `- Cổng mô phỏng: ${meta.environment.turnstileLatencyMs} (mock cổng trễ cố định 120 ms nằm trong khoảng đo)`,
        '',
        '| Khoảng đo | n | p50 (ms) | p95 (ms) | max (ms) |',
        '|---|---|---|---|---|',
        `| CHÍNH: kiosk nhận mã ("Đang xác minh") → hiện kết quả (xác minh Ed25519, scan-claims, outbox, mở cổng) | ${verify.n} | ${verify.p50} | ${verify.p95} | ${verify.max} |`,
        `| Bổ sung: frame camera có mã → hiện kết quả (gồm jsQR đọc frame) | ${fr.n} | ${fr.p50} | ${fr.p95} | ${fr.max} |`,
        '',
        'Phạm vi: độ trễ của MỘT kiosk, quét tuần tự, không có tải đồng thời; vế tải 800 giao dịch / 30 phút / nhà máy (1.600 ở đỉnh) của QA-01 chưa được thực hiện.',
        'Giới hạn: đo trên laptop bằng camera giả (canvas), không phải điện thoại thật qua Wi-Fi; 5 trình duyệt đang quay video cùng lúc làm tăng tải CPU.',
        '',
      ].join('\n'),
    );
  }

  const fr = frame();
  expect(fr.n, 'số mẫu cho qua').toBeGreaterThanOrEqual(TARGET_SAMPLES);
  expect(failures, 'lượt quét thất bại').toHaveLength(0);
  const acc = summarize(samples.filter((s) => s.acceptToResultMs !== null).map((s) => s.acceptToResultMs as number));
  expect.soft(acc.p95, 'p95 kiosk nhận mã → kết quả ≤ 2 s').toBeLessThanOrEqual(THRESHOLD_MS);

  for (const p of portals) await p.close();
  await kiosk.close();
});
