// Làm mới keyset (GET /api/kiosk/keys, ETag) và danh sách thu hồi (GET /api/kiosk/revocations).
// - Gọi ít nhất mỗi 5 phút khi online (REFRESH_INTERVAL_MS).
// - Lần làm mới thành công gần nhất cũ hơn maxConfigAge (mặc định 24 h) → từ chối mọi lượt quét.
// - Cấu hình lưu trong IndexedDB để tải lại trang khi offline vẫn quét được.

import type { ConfigRecord, KioskDb } from '../outbox';
import { parseProblemSlug } from '../outbox';
import type { KeySet, Revocations } from '../qr';

export const REFRESH_INTERVAL_MS = 5 * 60_000;
export const DEFAULT_MAX_CONFIG_AGE_MS = 24 * 60 * 60_000;

const EMPTY: ConfigRecord = {
  id: 'current',
  keySet: null,
  keysEtag: null,
  revocations: null,
  refreshedAt: null,
  kioskRevoked: false,
};

export type RefreshResult = 'refreshed' | 'failed' | 'kiosk-revoked';

export interface ConfigStoreOptions {
  baseUrl: string;
  kioskKey: string;
  maxConfigAgeMs?: number;
  timeoutMs?: number;
  fetch?: typeof fetch;
  now?: () => number;
}

export type UsableConfig =
  | { usable: true; keySet: KeySet; revocations: Revocations }
  | { usable: false; reason: 'kiosk-revoked' | 'config-stale' };

export class ConfigStore {
  private current: ConfigRecord = EMPTY;
  private readonly doFetch: typeof fetch;
  private readonly now: () => number;
  private readonly maxAge: number;

  private constructor(
    private readonly db: KioskDb,
    private readonly opts: ConfigStoreOptions,
  ) {
    this.doFetch = opts.fetch ?? globalThis.fetch.bind(globalThis);
    this.now = opts.now ?? Date.now;
    this.maxAge = opts.maxConfigAgeMs ?? DEFAULT_MAX_CONFIG_AGE_MS;
  }

  /** Đọc cấu hình đã lưu (nếu có). Không gọi mạng. */
  static async load(db: KioskDb, opts: ConfigStoreOptions): Promise<ConfigStore> {
    const store = new ConfigStore(db, opts);
    store.current = (await db.get('config', 'current')) ?? EMPTY;
    return store;
  }

  get snapshot(): Readonly<ConfigRecord> {
    return this.current;
  }

  /** Cấu hình dùng được để quét, hoặc lý do từ chối. Gọi ở đầu mỗi lượt quét. */
  usable(): UsableConfig {
    const c = this.current;
    if (c.kioskRevoked) return { usable: false, reason: 'kiosk-revoked' };
    if (!c.keySet || !c.revocations || c.refreshedAt === null || this.now() - c.refreshedAt > this.maxAge) {
      return { usable: false, reason: 'config-stale' };
    }
    return { usable: true, keySet: c.keySet, revocations: c.revocations };
  }

  /** Đánh dấu kiosk bị thu hồi (từ scan-claims hoặc events:batch). */
  async markKioskRevoked(): Promise<void> {
    await this.save({ ...this.current, kioskRevoked: true });
  }

  /** Thành công khi cả keyset (200 hoặc 304) và danh sách thu hồi (200) đều lấy được. */
  async refresh(): Promise<RefreshResult> {
    const headers: Record<string, string> = { 'X-Kiosk-Key': this.opts.kioskKey };
    if (this.current.keysEtag && this.current.keySet) headers['If-None-Match'] = this.current.keysEtag;

    const keysRes = await this.get('/api/kiosk/keys', headers);
    const revRes = await this.get('/api/kiosk/revocations', { 'X-Kiosk-Key': this.opts.kioskKey });

    for (const res of [keysRes, revRes]) {
      if (res?.status === 403) {
        const slug = parseProblemSlug(await res.clone().json().then((p: { type?: unknown }) => p?.type, () => undefined));
        if (slug === 'kiosk-revoked') {
          await this.markKioskRevoked();
          return 'kiosk-revoked';
        }
      }
    }

    let keySet = this.current.keySet;
    let keysEtag = this.current.keysEtag;
    if (keysRes?.status === 200) {
      const body = await keysRes.json().catch(() => null);
      if (!isKeySet(body)) return 'failed';
      keySet = body;
      keysEtag = keysRes.headers.get('ETag');
    } else if (keysRes?.status !== 304 || !keySet) {
      return 'failed';
    }

    const revocations = revRes?.status === 200 ? await revRes.json().catch(() => null) : null;
    if (!isRevocations(revocations)) {
      // Keyset mới vẫn lưu (xoay key không phải chờ lần sau), nhưng KHÔNG cập nhật refreshedAt:
      // danh sách thu hồi chưa mới thì tuổi cấu hình vẫn tính từ lần làm mới đủ cả hai.
      if (keySet !== this.current.keySet) await this.save({ ...this.current, keySet, keysEtag });
      return 'failed';
    }

    // Làm mới thành công thì bỏ cờ thu hồi: chỉ xảy ra khi admin cấp lại key cho kiosk.
    await this.save({ id: 'current', keySet, keysEtag, revocations, refreshedAt: this.now(), kioskRevoked: false });
    return 'refreshed';
  }

  private async get(path: string, headers: Record<string, string>): Promise<Response | null> {
    try {
      return await this.doFetch(`${this.opts.baseUrl}${path}`, {
        headers,
        signal: AbortSignal.timeout(this.opts.timeoutMs ?? 5_000),
      });
    } catch {
      return null;
    }
  }

  private async save(next: ConfigRecord): Promise<void> {
    await this.db.put('config', next);
    this.current = next;
  }
}

function isKeySet(v: unknown): v is KeySet {
  return !!v && Array.isArray((v as KeySet).keys);
}

function isRevocations(v: unknown): v is Revocations {
  const r = v as Revocations;
  return !!r && Array.isArray(r.revokedEmployeeIds) && Array.isArray(r.revokedKeyVersions);
}
