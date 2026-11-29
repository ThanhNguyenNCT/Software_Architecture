import { expect, test } from '@playwright/test';
import { EMPLOYEES, KIOSK_ID, psql, waitUntil } from '../lib/env';
import { openGate } from '../lib/gate';
import { openKiosk, TITLE } from '../lib/kiosk';
import { apiPostWithCsrf, openPortal } from '../lib/portal';
import { edgeRevokedEmployeeIds, shot, waitCoreEvent } from '../lib/stack';

// File này PHẢI chạy cuối: ca thứ hai thu hồi kiosk BD-K01 (stack cần `docker compose down -v` để dùng lại,
// scripts/run-demo.sh làm việc đó ở đầu mỗi lần chạy).

// UC-04 thu hồi nhân viên (T49 C9, W1). Bản demo không có API admin thu hồi nhân viên (chỉ mô tả trong
// báo cáo), nên đổi core.employee.status bằng SQL; core gửi ảnh chụp cấu hình xuống edge theo chu kỳ
// (compose.e2e.yml đặt 5 s cho kịch bản này).
test('UC-04 nhân viên bị thu hồi: không lấy được mã mới, kiosk từ chối mã cũ, vẫn quét người khác', async ({ browser }) => {
  const gate = await openGate(browser);
  const kiosk = await openKiosk(browser);
  const victim = await openPortal(browser, 'E003');
  const other = await openPortal(browser, 'E001');
  await kiosk.startCamera();
  const emp = EMPLOYEES.E003;

  try {
    const leaked = await victim.nextQr();

    await test.step('core thu hồi E003; edge nhận danh sách thu hồi', async () => {
      psql(`UPDATE core.employee SET status = 'REVOKED' WHERE id = ${emp.id}`);
      await waitUntil(async () => (await edgeRevokedEmployeeIds()).includes(emp.id), 30_000, 'edge có E003 trong revokedEmployeeIds');
    });

    await test.step('mã E003 lấy trước khi thu hồi bị kiosk từ chối (employee-revoked)', async () => {
      const since = Date.now();
      const r = await kiosk.scan(leaked.svg);
      expect(r.title).toBe(TITLE.denied);
      expect(r.detail).toBe('Tài khoản nhân viên đã bị thu hồi quyền chấm công. Vui lòng liên hệ quản trị viên.');
      const g = await gate.waitFor(['bad', 'ok', 'warn'], since);
      expect(g.state).toBe('bad');
      expect(g.text).toContain('nhân viên bị khóa');
      await shot(kiosk.page, 'uc04-01-kiosk-nhan-vien-bi-thu-hoi');
    });

    await test.step('web-portal của E003 không lấy được mã mới (W1)', async () => {
      // Portal tự đăng xuất khi gặp employee-revoked; chỉ bấm nếu nút còn hiện.
      await victim.page.getByRole('button', { name: /Làm mới mã QR|Thử lại/ }).click({ timeout: 3_000 }).catch(() => {});
      await expect.soft(victim.page.getByText(/Tài khoản đã bị khóa/).first()).toBeVisible({ timeout: 15_000 });
      await shot(victim.page, 'uc04-02-portal-tai-khoan-bi-khoa', true);
    });

    await test.step('kiosk vẫn quét được nhân viên khác (C9)', async () => {
      const q = await other.nextQr();
      const r = await kiosk.scan(q.svg);
      expect(r.title).toBe(TITLE.granted);
      await waitCoreEvent(EMPLOYEES.E001.id, (e) => e.qrTimeStep === q.timeStep && e.result === 'GRANTED', 'core GRANTED E001 sau thu hồi E003');
      await shot(kiosk.page, 'uc04-03-kiosk-van-quet-nguoi-khac');
    });
  } finally {
    psql(`UPDATE core.employee SET status = 'ACTIVE' WHERE id = ${emp.id}`);
    await victim.close();
    await other.close();
    await kiosk.close();
    await gate.close();
  }
});

// UC-10 thu hồi kiosk (T49 C8): admin gọi POST /api/admin/kiosks/{id}/revoke; edge trả 403 kiosk-revoked
// cho mọi /api/kiosk/**; kiosk ngừng quét và giữ trạng thái đó qua tải lại trang.
test('UC-10 admin thu hồi kiosk: kiosk ngừng quét, giữ trạng thái qua tải lại, core ghi audit', async ({ browser }) => {
  const gate = await openGate(browser);
  const kiosk = await openKiosk(browser);
  const admin = await openPortal(browser, 'A001');
  const employee = await openPortal(browser, 'E002');
  await kiosk.startCamera();

  await test.step('admin A001 thu hồi BD-K01 → 204, audit KIOSK_REVOKE', async () => {
    const status = await apiPostWithCsrf(admin.page, `/api/admin/kiosks/${KIOSK_ID}/revoke`);
    expect(status).toBe(204);
    const audit = psql(`SELECT actor, action, target FROM core.audit_log WHERE action = 'KIOSK_REVOKE' AND target = '${KIOSK_ID}'`);
    expect(audit.length).toBeGreaterThan(0);
    expect.soft(audit[0], 'actor của audit là A001').toContain('A001');
  });

  await test.step('lượt quét kế tiếp bị edge chặn: kiosk báo bị thu hồi và tắt camera', async () => {
    // Edge nhận ảnh chụp kiosk bị thu hồi qua RabbitMQ (ngay khi thu hồi, hoặc lần gửi lại 5 s).
    await kiosk.page.waitForTimeout(6_000);
    const q = await employee.nextQr();
    const since = Date.now();
    const r = await kiosk.scan(q.svg);
    expect(r.title).toBe(TITLE.unavailable);
    expect(r.detail).toBe('Thiết bị kiosk đã bị thu hồi quyền hoạt động. Vui lòng liên hệ quản trị viên.');
    await expect.soft(kiosk.page.getByText('Thiết bị kiosk đã bị thu hồi.', { exact: true })).toBeVisible();
    await expect.soft(kiosk.page.getByText('Camera đang tắt', { exact: true })).toBeVisible();
    const g = await gate.waitFor(['bad', 'ok', 'warn'], since);
    expect(g.state).toBe('bad');
    await shot(kiosk.page, 'uc10-04-kiosk-bi-thu-hoi');
  });

  await test.step('tải lại trang: vẫn bị thu hồi, không bật được camera', async () => {
    await kiosk.page.reload();
    await expect(kiosk.page.getByText('Thiết bị kiosk đã bị thu hồi.', { exact: true })).toBeVisible({ timeout: 30_000 });
    await expect(kiosk.page.getByRole('button', { name: 'Bật camera' })).toBeDisabled();
    await shot(kiosk.page, 'uc10-05-kiosk-thu-hoi-sau-tai-lai');
  });

  await admin.close();
  await employee.close();
  await kiosk.close();
  await gate.close();
});
