import { expect, test } from '@playwright/test';
import { openPortal } from '../lib/portal';
import { shot } from '../lib/stack';

// UC-01 Nhận mã QR động: GET /api/qr/current ký Ed25519 theo bước 30 s (QrController). Ca A1 trong #46.
test('UC-01 web-portal hiện mã QR và tự đổi mã sau mỗi bước 30 s', async ({ browser }) => {
  const portal = await openPortal(browser, 'E001');
  const page = portal.page;

  const first = await portal.currentQr();
  expect(first.code).toMatch(/^v1\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/);
  await expect(page.locator('.qr-status')).toContainText('Mã QR đang hoạt động');
  await expect(page.locator('.qr-countdown strong')).toHaveText(/^00:\d{2}$/);
  await expect(page.locator('.qr-metadata')).toContainText(`Key version: ${first.keyVersion}`);
  await shot(page, 'uc01-01-ma-qr-buoc-dau', true);

  const next = await portal.nextQr();
  expect(next.timeStep).toBe(first.timeStep + 1);
  expect(next.code).not.toBe(first.code);
  expect(next.svg).not.toBe(first.svg);
  await expect(page.locator('.qr-status')).toContainText('Mã QR đang hoạt động');
  await shot(page, 'uc01-02-ma-qr-buoc-ke-tiep', true);

  await portal.close();
});
