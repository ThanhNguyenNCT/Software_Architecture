import { expect, test } from '@playwright/test';
import { EMPLOYEES, KIOSK_ID } from '../lib/env';
import { openGate } from '../lib/gate';
import { blankFor, openKiosk, TITLE } from '../lib/kiosk';
import { openPortal } from '../lib/portal';
import { coreEvents, shot, softCoreDenied, waitCoreEvent } from '../lib/stack';

// UC-20 Quét QR tại kiosk → mở cổng; UC-23 sự kiện về core. Ca A3–A7 trong #46.
test('UC-20 quét mã hợp lệ: cổng mở, core ghi GRANTED; quét lại bị chặn', async ({ browser }) => {
  const gate = await openGate(browser);
  const kiosk = await openKiosk(browser);
  const portal = await openPortal(browser, 'E001');
  const emp = EMPLOYEES.E001;

  await test.step('kiosk sẵn sàng, bật camera (A3)', async () => {
    await kiosk.startCamera();
    await expect(kiosk.page.getByText('Camera sau', { exact: true })).toBeVisible();
    await expect(kiosk.page.getByText(`Trạm ${KIOSK_ID}`, { exact: true })).toBeVisible();
    await shot(kiosk.page, 'uc20-01-kiosk-san-sang');
  });

  // Lấy mã ở đầu một bước 30 s để cả chuỗi quét lại bên dưới còn trong hạn của mã.
  const qr = await portal.nextQr();
  await shot(portal.page, 'uc20-02-portal-ma-dang-quet', true);

  let grantedAt = 0;
  await test.step('quét hợp lệ → "Chấm công thành công", cổng mở (A4)', async () => {
    const since = Date.now();
    const r = await kiosk.scan(qr.svg);
    grantedAt = Date.now();
    expect(r.title).toBe(TITLE.granted);
    expect(r.detail).toBe(`Nhân viên ${emp.id} · Vào`);
    const opened = await gate.waitFor(['ok', 'warn', 'bad'], since);
    expect(opened.state).toBe('ok');
    await shot(gate.page, 'uc20-03-cong-mo');
    await shot(kiosk.page, 'uc20-04-kiosk-cham-cong-thanh-cong');
  });

  // Hai bước quét lại phải chạy ngay sau lượt cho qua vì cửa sổ RECENT_GRANT_GUARD_MS chỉ 10 s.
  await test.step('đưa lại mã trong 10 s → "Bạn vừa chấm công" (A7)', async () => {
    await blankFor(kiosk, 5_500);
    expect(Date.now() - grantedAt).toBeLessThan(10_000);
    const r = await kiosk.scan(qr.svg);
    expect(r.title).toBe(TITLE.recent);
    expect(r.detail).toContain('Bạn vừa chấm công lúc');
    await shot(kiosk.page, 'uc20-05-kiosk-vua-cham-cong');
  });

  await test.step('đưa lại cùng mã sau 10 s → từ chối "mã đã dùng" (BR-03)', async () => {
    await blankFor(kiosk, 6_000);
    expect(Date.now() - grantedAt).toBeGreaterThan(10_000);
    const since = Date.now();
    const r = await kiosk.scan(qr.svg);
    expect(r.title).toBe(TITLE.denied);
    expect(r.detail).toBe('Mã QR này đã được sử dụng. Vui lòng lấy mã QR mới.');
    const rejected = await gate.waitFor(['bad'], since);
    expect(rejected.text).toContain('mã đã dùng');
    await shot(kiosk.page, 'uc20-06-kiosk-ma-da-dung');
    await shot(gate.page, 'uc20-07-cong-tu-choi');
    await softCoreDenied(emp.id, 'code-already-used', (e) => e.qrTimeStep === qr.timeStep);
  });

  await test.step('sự kiện về core: đúng 1 dòng GRANTED, online, outbox về 0 (A4, A6)', async () => {
    const row = await waitCoreEvent(emp.id, (e) => e.qrTimeStep === qr.timeStep && e.result === 'GRANTED', 'core GRANTED');
    expect(row.recordedOffline).toBe(false);
    expect(row.kioskId).toBe(KIOSK_ID);
    await expect.poll(() => kiosk.outboxCount(), { timeout: 30_000 }).toBe(0);
    // A5/A6: mã nằm trước camera suốt lúc chờ và được đưa lại 2 lần, nhưng mỗi qr_time_step chỉ có 1 GRANTED.
    const granted = coreEvents(emp.id).filter((e) => e.qrTimeStep === qr.timeStep && e.result === 'GRANTED');
    expect(granted).toHaveLength(1);
  });


  await portal.close();
  await kiosk.close();
  await gate.close();
});

// UC-10 / UC-13: kiosk được gán trạm lúc build (VITE_KIOSK_ID); ?kioskId= phải khớp. Ca D3–D6 trong #46.
test.describe('UC-10/UC-13 tham số trạm của kiosk', () => {
  test('?kioskId= khác trạm của bản build: báo lỗi, không bật camera (D5)', async ({ browser }) => {
    const kiosk = await openKiosk(browser, { query: '?kioskId=BD-K02' });
    await expect(kiosk.page.getByText(`?kioskId= không khớp trạm của bản build (${KIOSK_ID})`, { exact: false })).toBeVisible();
    await expect(kiosk.page.getByRole('button', { name: 'Bật camera' })).toBeDisabled();
    await shot(kiosk.page, 'uc10-01-kiosk-sai-tram');
    await kiosk.close();
  });

  test('?kioskId= sai định dạng: báo mã trạm không hợp lệ (D6)', async ({ browser }) => {
    const kiosk = await openKiosk(browser, { query: `?kioskId=${encodeURIComponent('abc!@#')}` });
    await expect(kiosk.page.getByText('Mã trạm trong ?kioskId= không hợp lệ', { exact: false })).toBeVisible();
    await expect(kiosk.page.getByRole('button', { name: 'Bật camera' })).toBeDisabled();
    await shot(kiosk.page, 'uc10-02-kiosk-ma-tram-khong-hop-le');
    await kiosk.close();
  });

  test('?cam=front chọn camera trước (D3)', async ({ browser }) => {
    const kiosk = await openKiosk(browser, { query: `?kioskId=${KIOSK_ID}&cam=front` });
    await expect(kiosk.page.getByText('Camera trước', { exact: true })).toBeVisible();
    await kiosk.startCamera();
    await shot(kiosk.page, 'uc10-03-kiosk-camera-truoc');
    await kiosk.close();
  });
});
