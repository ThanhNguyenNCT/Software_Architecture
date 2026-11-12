// Cổng xoay sau interface TurnstileGateway (DIP, báo cáo Mục 9): mock và cổng thật thay nhau được.
// Hợp đồng mock: docs/api/turnstile-mock.yaml.

export interface OpenGateRequest {
  gateId: string;
  eventId: string;
  employeeId: number;
  direction: 'IN' | 'OUT';
}

export interface RejectGateRequest {
  gateId: string;
  /** Không có khi mã sai định dạng (chưa có sự kiện). */
  eventId?: string;
  /** Slug problem, ví dụ `qr-expired`. */
  reason: string;
}

export interface TurnstileGateway {
  /** true nếu cổng đã mở. Không ném lỗi. */
  open(req: OpenGateRequest): Promise<boolean>;
  /** Báo từ chối để cổng/trang mô phỏng hiện đỏ. Không ném lỗi. */
  reject(req: RejectGateRequest): Promise<void>;
}

export interface HttpTurnstileOptions {
  /** '' khi đi qua proxy cùng origin (`/gates`), hoặc 'http://localhost:8081'. */
  baseUrl: string;
  timeoutMs?: number;
  /** Số lần gọi lại `open` khi lỗi. Mock idempotent theo eventId nên gọi lại an toàn. */
  openRetries?: number;
  fetch?: typeof fetch;
}

export function createHttpTurnstile(opts: HttpTurnstileOptions): TurnstileGateway {
  const doFetch = opts.fetch ?? globalThis.fetch.bind(globalThis);
  const timeoutMs = opts.timeoutMs ?? 1_000;
  const retries = opts.openRetries ?? 1;

  const post = async (path: string, body: unknown): Promise<Response | null> => {
    try {
      return await doFetch(`${opts.baseUrl}${path}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
        signal: AbortSignal.timeout(timeoutMs),
      });
    } catch {
      return null;
    }
  };

  return {
    async open({ gateId, ...body }) {
      for (let attempt = 0; attempt <= retries; attempt++) {
        const res = await post(`/gates/${encodeURIComponent(gateId)}/open`, body);
        if (res?.status === 200) return true;
        if (res?.status === 400) return false; // body sai: gọi lại cũng vậy
      }
      return false;
    },
    async reject({ gateId, ...body }) {
      await post(`/gates/${encodeURIComponent(gateId)}/reject`, body);
    },
  };
}
