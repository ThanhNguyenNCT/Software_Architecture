import { expect, type Page } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { request } from 'node:https';
import { compose, INFRA_DIR, KIOSK_KEY, PORTAL_URL, psql, SHOTS_DIR, waitUntil } from './env';

/** CA của mkcert (code/infra/certs/rootCA.pem, gitignored) để tin cert proxy mà không tắt kiểm TLS. */
const MKCERT_CA = readFileSync(join(INFRA_DIR, 'certs', 'rootCA.pem'));

/** Chụp màn hình có tên để dùng làm hình trong báo cáo: screenshots/<tên>.png. */
export async function shot(page: Page, name: string, fullPage = false): Promise<void> {
  await page.screenshot({ path: join(SHOTS_DIR, `${name}.png`), fullPage });
}

function httpsGet(path: string, headers: Record<string, string> = {}): Promise<{ status: number; body: string }> {
  return new Promise((resolve, reject) => {
    const req = request(PORTAL_URL + path, { method: 'GET', headers, ca: MKCERT_CA, timeout: 5_000 }, (res) => {
      let body = '';
      res.on('data', (c) => (body += c));
      res.on('end', () => resolve({ status: res.statusCode ?? 0, body }));
    });
    req.on('error', reject);
    req.on('timeout', () => req.destroy(new Error('timeout')));
    req.end();
  });
}

/** /actuator/health qua proxy trả UP. */
export async function waitBackendUp(timeoutMs = 120_000): Promise<void> {
  await waitUntil(async () => {
    const r = await httpsGet('/actuator/health');
    return r.status === 200 && r.body.includes('"UP"');
  }, timeoutMs, 'backend /actuator/health UP', 2_000);
}

export function stopBackend(): void {
  compose('stop', 'backend');
}

export function startBackend(): void {
  compose('start', 'backend');
}

/** Danh sách thu hồi edge đang giữ, đọc bằng API key của kiosk (GET /api/kiosk/revocations). */
export async function edgeRevokedEmployeeIds(): Promise<number[]> {
  const r = await httpsGet('/api/kiosk/revocations', { 'X-Kiosk-Key': KIOSK_KEY });
  if (r.status !== 200) throw new Error(`revocations ${r.status}`);
  return (JSON.parse(r.body) as { revokedEmployeeIds: number[] }).revokedEmployeeIds;
}

export interface CoreEventRow {
  eventId: string;
  employeeId: number;
  qrTimeStep: number;
  result: string;
  denyReason: string;
  recordedOffline: boolean;
  kioskId: string;
}

/** Các dòng core.attendance_event của một nhân viên (mới nhất trước). */
export function coreEvents(employeeId: number, sinceIso?: string): CoreEventRow[] {
  const where = `employee_id = ${Number(employeeId)}` + (sinceIso ? ` AND scanned_at >= '${sinceIso.replace(/'/g, '')}'` : '');
  return psql(
    `SELECT event_id, employee_id, qr_time_step, result, coalesce(deny_reason,''), recorded_offline, coalesce(kiosk_id,'') ` +
      `FROM core.attendance_event WHERE ${where} ORDER BY scanned_at DESC`,
  ).map((line) => {
    const [eventId, emp, step, result, denyReason, offline, kioskId] = line.split('|');
    return { eventId, employeeId: Number(emp), qrTimeStep: Number(step), result, denyReason, recordedOffline: offline === 't', kioskId };
  });
}

/** Đợi tới khi core có dòng thỏa `match` (relay outbox edge mỗi 2 s + consumer core). */
export async function waitCoreEvent(
  employeeId: number,
  match: (r: CoreEventRow) => boolean,
  label: string,
  timeoutMs = 30_000,
): Promise<CoreEventRow> {
  return (await waitUntil(() => coreEvents(employeeId).find(match), timeoutMs, label)) as CoreEventRow;
}

/**
 * Kiểm mềm: core có dòng DENIED tương ứng. Edge có thể bỏ hoặc đánh dấu `rejected` sự kiện có chữ ký
 * không xác minh được (t49-bao-mat-qr.md C10), nên thiếu dòng chỉ ghi lỗi mềm, không dừng kịch bản.
 */
export async function softCoreDenied(employeeId: number, denyReason: string, extra: (r: CoreEventRow) => boolean = () => true): Promise<void> {
  const soft = expect.configure({ soft: true });
  await soft
    .poll(() => coreEvents(employeeId).some((e) => e.result === 'DENIED' && e.denyReason === denyReason && extra(e)), {
      timeout: 30_000,
      intervals: [1_000],
      message: `core.attendance_event có DENIED ${denyReason} của nhân viên ${employeeId}`,
    })
    .toBe(true);
}
