import { describe, expect, it } from 'vitest';
import { parseKioskParams } from './kioskParams';

describe('parseKioskParams', () => {
  it('lấy kioskId từ URL, mặc định camera sau', () => {
    expect(parseKioskParams('?kioskId=BD-K01')).toEqual({ ok: true, kioskId: 'BD-K01', facing: 'environment' });
  });

  it('?kioskId= khớp trạm của bản build → dùng được', () => {
    expect(parseKioskParams('?kioskId=BD-K01', 'BD-K01')).toMatchObject({ ok: true, kioskId: 'BD-K01' });
  });

  it('?kioskId= khác trạm của bản build → kiosk-id-mismatch (server suy ra trạm từ X-Kiosk-Key)', () => {
    expect(parseKioskParams('?kioskId=BD-K02', 'BD-K01')).toEqual({
      ok: false,
      reason: 'kiosk-id-mismatch',
      facing: 'environment',
    });
  });

  it('không có ?kioskId= thì dùng trạm của bản build', () => {
    expect(parseKioskParams('', 'BD-K01')).toMatchObject({ ok: true, kioskId: 'BD-K01' });
    expect(parseKioskParams('?cam=front', ' BD-K01 ')).toMatchObject({ ok: true, kioskId: 'BD-K01' });
  });

  it('thiếu cả URL và mặc định → kiosk-id-missing', () => {
    expect(parseKioskParams('')).toEqual({ ok: false, reason: 'kiosk-id-missing', facing: 'environment' });
    expect(parseKioskParams('', '  ')).toMatchObject({ ok: false, reason: 'kiosk-id-missing' });
  });

  it('?kioskId= có mặt nhưng rỗng → kiosk-id-invalid, không quay về giá trị build', () => {
    expect(parseKioskParams('?kioskId=', 'BD-K01')).toMatchObject({ ok: false, reason: 'kiosk-id-invalid' });
    expect(parseKioskParams('?kioskId=%20', null)).toMatchObject({ ok: false, reason: 'kiosk-id-invalid' });
  });

  it('giá trị build sai định dạng → kiosk-id-invalid', () => {
    expect(parseKioskParams('', 'BD K01')).toMatchObject({ ok: false, reason: 'kiosk-id-invalid' });
  });

  it('?kioskId= sai định dạng → kiosk-id-invalid, không quay về mặc định', () => {
    for (const bad of ['BD K01', 'BD/K01', '<script>', 'x'.repeat(65)]) {
      const search = `?kioskId=${encodeURIComponent(bad)}`;
      expect(parseKioskParams(search, 'BD-K01')).toMatchObject({ ok: false, reason: 'kiosk-id-invalid' });
    }
  });

  it('chấp nhận đủ 64 ký tự [A-Za-z0-9_-]', () => {
    expect(parseKioskParams(`?kioskId=${'a_-9'.repeat(16)}`)).toMatchObject({ ok: true });
  });

  it('?cam=front chọn camera trước (không phân biệt hoa thường), giá trị khác giữ camera sau', () => {
    expect(parseKioskParams('?kioskId=BD-K01&cam=front').facing).toBe('user');
    expect(parseKioskParams('?kioskId=BD-K01&cam=FRONT').facing).toBe('user');
    expect(parseKioskParams('?kioskId=BD-K01&cam=back').facing).toBe('environment');
    expect(parseKioskParams('?kioskId=BD-K01&cam=').facing).toBe('environment');
  });

  it('facing vẫn có khi kioskId lỗi (UI vẫn mở được camera để báo lỗi)', () => {
    expect(parseKioskParams('?cam=front').facing).toBe('user');
  });
});
