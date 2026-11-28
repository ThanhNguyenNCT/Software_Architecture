import { defineConfig, devices } from '@playwright/test';
import { join } from 'node:path';
import { ARTIFACTS, PORTAL_URL } from './lib/env';

/**
 * Kịch bản demo end-to-end M2 trên stack docker compose đang chạy (scripts/run-demo.sh dựng stack).
 * Chạy tuần tự, 1 worker: các ca dùng chung một kiosk BD-K01, một database, và có ca dừng backend.
 * Thứ tự theo tên file: 06-revocation thu hồi kiosk BD-K01 nên phải chạy cuối.
 */
export default defineConfig({
  testDir: './tests',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 5 * 60_000,
  expect: { timeout: 15_000 },
  outputDir: join(ARTIFACTS, 'test-results'),
  reporter: [
    ['list'],
    ['html', { outputFolder: join(ARTIFACTS, 'report'), open: 'never' }],
    ['json', { outputFile: join(ARTIFACTS, 'results.json') }],
  ],
  use: {
    ...devices['Desktop Chrome'],
    baseURL: PORTAL_URL,
    actionTimeout: 15_000,
    headless: true,
    // Cert mkcert của proxy chỉ dùng trong LAN demo; trình duyệt test không nạp được root CA của mkcert.
    ignoreHTTPSErrors: true,
    video: 'on',
    screenshot: 'on',
    trace: 'retain-on-failure',
    locale: 'vi-VN',
    timezoneId: 'Asia/Ho_Chi_Minh',
  },
});
