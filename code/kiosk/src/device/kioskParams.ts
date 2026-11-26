// Tham số URL của kiosk (DESIGN-SYSTEM.md §6.1):
// - ?kioskId=BD-K01  chọn mã trạm, ghi đè giá trị mặc định lúc build (VITE_KIOSK_ID).
// - ?cam=front       dùng camera trước; mặc định camera sau.
// Mã trạm theo schema KioskId trong docs/api/openapi.yaml.

export const KIOSK_ID_PATTERN = /^[A-Za-z0-9_-]{1,64}$/;

/** Giá trị facingMode cho getUserMedia. */
export type CameraFacing = 'environment' | 'user';

export type KioskParams =
  | { ok: true; kioskId: string; facing: CameraFacing }
  | { ok: false; reason: 'kiosk-id-missing' | 'kiosk-id-invalid'; facing: CameraFacing };

export function isValidKioskId(value: string): boolean {
  return KIOSK_ID_PATTERN.test(value);
}

/**
 * Đọc tham số từ `location.search`.
 * `?kioskId=` có mặt thì phải hợp lệ (không lặng lẽ quay về mặc định, tránh ghi sự kiện sai trạm);
 * không có thì dùng `defaultKioskId`.
 */
export function parseKioskParams(search: string, defaultKioskId?: string | null): KioskParams {
  const params = new URLSearchParams(search);
  const facing: CameraFacing = params.get('cam')?.trim().toLowerCase() === 'front' ? 'user' : 'environment';

  const fromUrl = params.get('kioskId');
  const kioskId = (fromUrl ?? defaultKioskId ?? '').trim();
  if (!kioskId) return { ok: false, reason: 'kiosk-id-missing', facing };
  if (!isValidKioskId(kioskId)) return { ok: false, reason: 'kiosk-id-invalid', facing };
  return { ok: true, kioskId, facing };
}
