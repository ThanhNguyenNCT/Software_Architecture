// Tham số URL của kiosk (DESIGN-SYSTEM.md §6.1):
// - ?kioskId=BD-K01  mã trạm hiển thị, gửi heartbeat và lệnh mở cổng.
// - ?cam=front       dùng camera trước; mặc định camera sau.
//
// Không dùng để đổi trạm: server suy ra kioskId từ X-Kiosk-Key (docs/api/openapi.yaml),
// mà key (VITE_KIOSK_KEY) và cổng (VITE_GATE_ID) cố định lúc build. Vì vậy ?kioskId=
// phải khớp trạm của bản build (VITE_KIOSK_ID); khác thì báo lỗi để sự kiện ở edge/core
// và màn hình, heartbeat, turnstile không lệch trạm.
// Mã trạm theo schema KioskId trong docs/api/openapi.yaml.

export const KIOSK_ID_PATTERN = /^[A-Za-z0-9_-]{1,64}$/;

/** Giá trị facingMode cho getUserMedia. */
export type CameraFacing = 'environment' | 'user';

export type KioskParamsError = 'kiosk-id-missing' | 'kiosk-id-invalid' | 'kiosk-id-mismatch';

export type KioskParams =
  | { ok: true; kioskId: string; facing: CameraFacing }
  | { ok: false; reason: KioskParamsError; facing: CameraFacing };

export function isValidKioskId(value: string): boolean {
  return KIOSK_ID_PATTERN.test(value);
}

/**
 * Đọc tham số từ `location.search`. `buildKioskId` là VITE_KIOSK_ID (trạm của VITE_KIOSK_KEY).
 * - Không có `?kioskId=` → dùng `buildKioskId`; cả hai đều thiếu → `kiosk-id-missing`.
 * - Có `?kioskId=` (kể cả rỗng) thì phải hợp lệ → nếu không `kiosk-id-invalid`;
 *   không lặng lẽ quay về giá trị build.
 * - Có cả hai mà khác nhau → `kiosk-id-mismatch`.
 */
export function parseKioskParams(search: string, buildKioskId?: string | null): KioskParams {
  const params = new URLSearchParams(search);
  const facing: CameraFacing = params.get('cam')?.trim().toLowerCase() === 'front' ? 'user' : 'environment';

  const fromBuild = buildKioskId?.trim() || null;
  const raw = params.get('kioskId');
  if (raw === null) {
    if (!fromBuild) return { ok: false, reason: 'kiosk-id-missing', facing };
    if (!isValidKioskId(fromBuild)) return { ok: false, reason: 'kiosk-id-invalid', facing };
    return { ok: true, kioskId: fromBuild, facing };
  }

  const fromUrl = raw.trim();
  if (!isValidKioskId(fromUrl)) return { ok: false, reason: 'kiosk-id-invalid', facing };
  if (fromBuild && fromUrl !== fromBuild) return { ok: false, reason: 'kiosk-id-mismatch', facing };
  return { ok: true, kioskId: fromUrl, facing };
}
