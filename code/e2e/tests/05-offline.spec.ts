import { expect, test } from '@playwright/test';
import { EMPLOYEES, type EmployeeKey } from '../lib/env';
import { openGate } from '../lib/gate';
import { openKiosk, TITLE } from '../lib/kiosk';
import { openPortal, type PortalSession, type ShownQr } from '../lib/portal';
import { coreEvents, shot, startBackend, stopBackend, waitBackendUp, waitCoreEvent } from '../lib/stack';

// Issue 1 "mất kết nối" (T48, docs/testing/t48-mat-ket-noi.md mục 5): UC-22 ghi outbox trước khi mở cổng,
// UC-23 đồng bộ lại khi có mạng. Ca B1–B6 trong #46.
test('T48 mất kết nối: dừng backend vẫn mở cổng, outbox giữ qua tải lại, có mạng lại thì về 0', async ({ browser }) => {
  test.setTimeout(10 * 60_000);
  const gate = await openGate(browser);
  const kiosk = await openKiosk(browser);
  const keys: EmployeeKey[] = ['E001', 'E002', 'E003'];
  const portals: PortalSession[] = [];
  for (const k of keys) portals.push(await openPortal(browser, k));
  await kiosk.startCamera();

  // Lấy mã ở đầu một bước 30 s (hạn tới hết bước kế tiếp nhờ ±1 bước) TRƯỚC khi dừng backend:
  // khi backend tắt, web-portal không lấy được mã mới.
  const shown: ShownQr[] = [];
  shown.push(await portals[0].nextQr());
  for (const p of portals.slice(1)) shown.push(await p.currentQr(shown[0].timeStep));
  for (const q of shown) expect(q.timeStep).toBe(shown[0].timeStep);

  await test.step('dừng backend (docker compose stop backend) — B1', async () => {
    stopBackend();
  });

  const gateStates: string[] = [];
  await test.step('quét 3 mã khi backend tắt: kiosk cho qua, cổng mở, outbox tăng — B2, B4', async () => {
    for (let i = 0; i < shown.length; i++) {
      const since = Date.now();
      const r = await kiosk.scan(shown[i].svg, 20_000);
      expect(r.title).toBe(TITLE.granted);
      expect(r.detail).toBe(`Nhân viên ${EMPLOYEES[keys[i]].id} · Vào`);
      const g = await gate.waitFor(['ok', 'warn', 'bad'], since);
      gateStates.push(g.state);
      if (g.state === 'warn') await shot(gate.page, 't48-01-cong-offline-da-ghi-outbox');
    }
    expect(gateStates.every((s) => s === 'ok' || s === 'warn')).toBe(true);
    // Heartbeat 5 s một lần mang cờ online của kiosk; tới lượt cuối cổng phải đã biết kiosk offline.
    expect.soft(gateStates[gateStates.length - 1], 'cổng hiện "Offline: đã ghi outbox" ở lượt cuối').toBe('warn');
    await expect.soft(kiosk.page.locator('header').getByText('Mất Wi-Fi', { exact: true })).toBeVisible({ timeout: 20_000 });
    await expect.poll(() => kiosk.outboxCount()).toBe(3);
    await shot(kiosk.page, 't48-02-kiosk-offline-3-su-kien-cho');
  });

  await test.step('tải lại trang kiosk khi vẫn offline: số chờ gửi giữ nguyên — B3', async () => {
    await kiosk.page.reload();
    await expect(kiosk.page.getByRole('heading', { name: 'Kiosk chấm công' })).toBeVisible();
    await expect.poll(() => kiosk.outboxCount(), { timeout: 15_000 }).toBe(3);
    await shot(kiosk.page, 't48-03-kiosk-tai-lai-van-con-3');
  });

  await test.step('bật lại backend: kiosk tự đồng bộ, outbox về 0 — B5', async () => {
    startBackend();
    await waitBackendUp();
    await expect.poll(() => kiosk.outboxCount(), { timeout: 120_000, intervals: [2_000] }).toBe(0);
    await shot(kiosk.page, 't48-04-kiosk-dong-bo-xong');
  });

  await test.step('core: mỗi lượt đúng 1 dòng GRANTED, recorded_offline = true (0 mất, 0 trùng)', async () => {
    for (let i = 0; i < shown.length; i++) {
      const id = EMPLOYEES[keys[i]].id;
      await waitCoreEvent(id, (e) => e.qrTimeStep === shown[i].timeStep && e.result === 'GRANTED', `core GRANTED ${keys[i]}`, 60_000);
      const rows = coreEvents(id).filter((e) => e.qrTimeStep === shown[i].timeStep && e.result === 'GRANTED');
      expect(rows).toHaveLength(1);
      expect(rows[0].recordedOffline).toBe(true);
    }
  });

  await test.step('mất mạng hẳn ở kiosk (tắt Wi-Fi): vẫn ghi outbox nhưng cổng không mở; có mạng lại thì gửi — B6', async () => {
    await kiosk.startCamera(); // tải lại trang ở B3 đã tắt camera
    // Phiên HTTP nằm trong bộ nhớ backend: sau khi dừng/bật lại backend mọi portal cũ bị đăng xuất, nên mở portal mới.
    const fresh = await openPortal(browser, 'E001');
    const q = await fresh.nextQr();
    await fresh.close();
    await kiosk.context.setOffline(true);
    const since = Date.now();
    const r = await kiosk.scan(q.svg, 20_000);
    // scanner.ts: claim offline → ghi outbox → turnstile.open lỗi mạng → gateOpened = false.
    expect(r.title).toBe(TITLE.grantedNoGate);
    expect(r.detail).toBe('Không nhận được xác nhận mở cổng. Sự kiện vẫn được lưu.');
    await kiosk.page.waitForTimeout(3_000);
    expect((await gate.statesSince(since)).filter((e) => e.state === 'ok' || e.state === 'warn')).toHaveLength(0);
    await expect.poll(() => kiosk.outboxCount()).toBe(1);
    await shot(kiosk.page, 't48-05-kiosk-mat-wifi-cong-khong-mo');

    await kiosk.context.setOffline(false);
    await expect.poll(() => kiosk.outboxCount(), { timeout: 60_000, intervals: [2_000] }).toBe(0);
    const row = await waitCoreEvent(EMPLOYEES.E001.id, (e) => e.qrTimeStep === q.timeStep && e.result === 'GRANTED', 'core GRANTED B6');
    expect(row.recordedOffline).toBe(true);
    await shot(kiosk.page, 't48-06-kiosk-co-mang-lai');
  });

  for (const p of portals) await p.close();
  await kiosk.close();
  await gate.close();
});

test.afterAll(async () => {
  // Nếu kịch bản dừng giữa chừng khi backend đang tắt, bật lại để các file sau chạy được.
  startBackend();
  await waitBackendUp();
});
