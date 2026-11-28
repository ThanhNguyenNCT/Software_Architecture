import { expect, test } from '@playwright/test';
import { contextOptions, DEMO_PASSWORD, EMPLOYEES, PORTAL_URL } from '../lib/env';
import { fillLogin } from '../lib/portal';
import { shot } from '../lib/stack';

// UC-05 Đăng nhập web-portal (AuthController, session + CSRF). Trường hợp sai không được lộ mã nhân viên
// có tồn tại hay không (ca A2 trong #46): sai mật khẩu, mã không tồn tại, nhân viên đã thu hồi đều cùng một câu.
test.describe('UC-05 Đăng nhập web-portal', () => {
  test('đăng nhập đúng hiện màn hình mã QR, đăng xuất về form', async ({ browser }) => {
    const context = await browser.newContext(contextOptions('uc05-login', 420, 900));
    const page = await context.newPage();

    await page.goto(PORTAL_URL + '/');
    await expect(page.locator('#login-title')).toHaveText('Đăng nhập');
    await page.locator('#employee-code').fill(EMPLOYEES.E001.code);
    await page.locator('#employee-password').fill(DEMO_PASSWORD);
    await shot(page, 'uc05-01-form-dang-nhap');
    await page.locator('form.login-form button.login-submit[type="submit"]').click();

    await expect(page.locator('#login-title')).toHaveText('Mã QR chấm công');
    await expect(page.locator('.employee-details strong')).toHaveText(EMPLOYEES.E001.name);
    await expect(page.locator('.employee-details span')).toHaveText(EMPLOYEES.E001.code);
    await expect(page.locator('.qr-display svg')).toBeVisible();
    await shot(page, 'uc05-02-dang-nhap-thanh-cong');

    await page.getByRole('button', { name: 'Đăng xuất' }).click();
    await expect(page.locator('#login-title')).toHaveText('Đăng nhập');
    await context.close();
  });

  const SAME_MESSAGE = 'Sai mã nhân viên hoặc mật khẩu.';
  const cases = [
    { name: 'sai mật khẩu', code: EMPLOYEES.E001.code, password: 'sai-mat-khau', shotName: 'uc05-03-sai-mat-khau' },
    { name: 'mã nhân viên không tồn tại', code: 'NV999999', password: DEMO_PASSWORD, shotName: 'uc05-04-ma-khong-ton-tai' },
    // E900 trong seed có status REVOKED và không có app_user (t49-bao-mat-qr.md W1): 401 unauthenticated.
    { name: 'nhân viên đã thu hồi (E900)', code: 'E900', password: DEMO_PASSWORD, shotName: 'uc05-05-nhan-vien-thu-hoi' },
  ];

  for (const c of cases) {
    test(`từ chối khi ${c.name}, cùng một thông báo`, async ({ browser }) => {
      const context = await browser.newContext(contextOptions('uc05-login-fail', 420, 900));
      const page = await context.newPage();
      await fillLogin(page, c.code, c.password);
      await expect(page.locator('form.login-form [role="alert"]')).toHaveText(SAME_MESSAGE);
      await expect(page.locator('#login-title')).toHaveText('Đăng nhập');
      await shot(page, c.shotName);
      await context.close();
    });
  }
});
