import { expect, test } from '@playwright/test';
import { EMPLOYEES } from '../lib/env';
import { openGate } from '../lib/gate';
import { openKiosk, TITLE } from '../lib/kiosk';
import { openPortal } from '../lib/portal';
import { forgeSignature, qrSvg } from '../lib/qr';
import { shot, softCoreDenied } from '../lib/stack';

// Issue 2 "QR bị lộ" (T49, docs/testing/t49-bao-mat-qr.md): chạy lại trên giao diện thật các ca
// chữ ký giả, mã sai định dạng và mã chụp lại đã hết hạn. UC-20 nhánh từ chối.
test('T49 kiosk từ chối mã giả, mã sai định dạng và mã chụp lại đã hết hạn', async ({ browser }) => {
  const gate = await openGate(browser);
  const kiosk = await openKiosk(browser);
  const portal = await openPortal(browser, 'E002');
  const emp = EMPLOYEES.E002;
  await kiosk.startCamera();

  // Mã thật của E002 nhưng chưa quét: dùng làm "ảnh chụp" cho ca hết hạn ở cuối.
  const captured = await portal.nextQr();

  await test.step('chữ ký giả → "Mã QR không hợp lệ" (signature-invalid)', async () => {
    const since = Date.now();
    const r = await kiosk.scan(await qrSvg(forgeSignature(captured.code)));
    expect(r.title).toBe(TITLE.denied);
    expect(r.detail).toBe('Mã QR không hợp lệ. Vui lòng lấy mã mới trên ứng dụng.');
    const g = await gate.waitFor(['bad', 'ok', 'warn'], since);
    expect(g.state).toBe('bad');
    expect(g.text).toContain('mã không hợp lệ');
    await shot(kiosk.page, 't49-01-kiosk-chu-ky-gia');
    await shot(gate.page, 't49-02-cong-tu-choi-chu-ky-gia');
    await softCoreDenied(emp.id, 'signature-invalid');
  });

  await test.step('chuỗi không phải mã v1 → "không đúng định dạng" (qr-malformed)', async () => {
    const r = await kiosk.scan(await qrSvg('https://example.com/khong-phai-ma-cham-cong'));
    expect(r.title).toBe(TITLE.denied);
    expect(r.detail).toBe('Mã QR không đúng định dạng hoặc không hợp lệ.');
    await shot(kiosk.page, 't49-03-kiosk-sai-dinh-dang');
  });

  await test.step('mã thật chụp lại sau khi quá ±1 bước → "Mã QR đã hết hạn" (qr-expired)', async () => {
    // Đợi web-portal sang bước captured+2: lúc đó |timeStep − nowStep| = 2 > SKEW_STEPS (verifyQr.ts).
    await portal.nextQr();
    await portal.nextQr();
    const since = Date.now();
    const r = await kiosk.scan(captured.svg);
    expect(r.title).toBe(TITLE.denied);
    expect(r.detail).toBe('Mã QR đã hết hạn. Vui lòng mở ứng dụng để lấy mã QR mới.');
    const g = await gate.waitFor(['bad'], since);
    expect(g.text).toContain('mã hết hạn');
    await shot(kiosk.page, 't49-04-kiosk-ma-het-han');
    await softCoreDenied(emp.id, 'qr-expired', (e) => e.qrTimeStep === captured.timeStep);
  });

  await portal.close();
  await kiosk.close();
  await gate.close();
});
