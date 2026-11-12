// Bước 6: POST /api/kiosk/scan-claims, kèm quy tắc fail-open (qr-format.md "Quy tắc fail-open").
// Chỉ coi là offline khi: hết 800 ms, lỗi kết nối, hoặc 502/503/504. Mọi phản hồi khác 201 là từ chối.

import { parseProblemSlug, type ProblemSlug } from '../outbox';

export const CLAIM_TIMEOUT_MS = 800;

export type ClaimOutcome =
  | { kind: 'claimed' }
  | { kind: 'offline'; reason: string }
  /** Edge từ chối lượt quét. `problem` = null khi status/type không thuộc danh sách slug (ví dụ 500). */
  | { kind: 'denied'; status: number; problem: ProblemSlug | null }
  /** 403 kiosk-revoked: ngừng quét. */
  | { kind: 'kiosk-revoked' };

export interface ClaimRequest {
  eventId: string;
  code: string;
  gateId: string;
}

export type ScanClaimer = (req: ClaimRequest) => Promise<ClaimOutcome>;

export interface HttpClaimerOptions {
  baseUrl: string;
  kioskKey: string;
  timeoutMs?: number;
  fetch?: typeof fetch;
}

export function createHttpScanClaimer(opts: HttpClaimerOptions): ScanClaimer {
  const doFetch = opts.fetch ?? globalThis.fetch.bind(globalThis);
  const timeoutMs = opts.timeoutMs ?? CLAIM_TIMEOUT_MS;

  return async (req) => {
    let res: Response;
    try {
      // Timeout 800 ms tính cho tới khi có header phản hồi.
      res = await doFetch(`${opts.baseUrl}/api/kiosk/scan-claims`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Kiosk-Key': opts.kioskKey },
        body: JSON.stringify(req),
        signal: AbortSignal.timeout(timeoutMs),
      });
    } catch (err) {
      const name = (err as Error).name;
      return { kind: 'offline', reason: name === 'TimeoutError' ? 'timeout' : `network: ${name}` };
    }

    if (res.status === 201) return { kind: 'claimed' };
    if (res.status === 502 || res.status === 503 || res.status === 504) {
      return { kind: 'offline', reason: `http ${res.status}` };
    }

    // Phân biệt hai loại 403 theo `type`, không theo status. Body hỏng thì không có slug.
    const problem = parseProblemSlug(await res.json().then((p: { type?: unknown }) => p?.type, () => undefined));
    if (problem === 'kiosk-revoked') return { kind: 'kiosk-revoked' };
    return { kind: 'denied', status: res.status, problem };
  };
}
