// IndexedDB của kiosk (thư viện `idb`, tech-stack.md 2.9). Một DB, bốn store:
// - outbox:      sự kiện chờ gửi, theo thứ tự ghi (seq tự tăng), eventId duy nhất.
// - nonces:      cache nonce cục bộ (qr-format.md "Quy tắc fail-open"), khóa employeeId:timeStep:nonce.
// - rejectedLog: sự kiện edge trả rejected[]; giữ để tra cứu, không bao giờ gửi lại.
// - config:      keyset + danh sách thu hồi đã đồng bộ (một bản ghi id = 'current').
// DB chưa phát hành nên các store vẫn nằm ở version 1; sau khi merge, đổi schema thì tăng DB_VERSION.

import { openDB, type DBSchema, type IDBPDatabase } from 'idb';
import type { KeySet, Revocations } from '../qr';
import type { AttendanceEvent, RejectedEvent } from './types';

export const DB_NAME = 'tmc-kiosk';
export const DB_VERSION = 1;

export interface OutboxRecord {
  seq?: number;
  eventId: string;
  event: AttendanceEvent;
  /** epoch ms lúc ghi outbox. */
  enqueuedAt: number;
}

export interface NonceRecord {
  key: string;
  timeStep: number;
}

export interface RejectedLogRecord {
  id?: number;
  event: AttendanceEvent;
  type: string;
  detail: string;
  rejectedAt: number;
}

/** Ảnh chụp cấu hình từ edge (keyset, thu hồi), giữ qua lần tải lại trang để quét được khi offline. */
export interface ConfigRecord {
  id: 'current';
  keySet: KeySet | null;
  keysEtag: string | null;
  revocations: Revocations | null;
  /** epoch ms của lần làm mới thành công gần nhất (cả keyset và thu hồi); null nếu chưa từng. */
  refreshedAt: number | null;
  /** Edge trả 403 kiosk-revoked: ngừng quét. */
  kioskRevoked: boolean;
}

export interface KioskDbSchema extends DBSchema {
  outbox: { key: number; value: OutboxRecord; indexes: { eventId: string } };
  nonces: { key: string; value: NonceRecord; indexes: { timeStep: number } };
  rejectedLog: { key: number; value: RejectedLogRecord };
  config: { key: string; value: ConfigRecord };
}

export type KioskDb = IDBPDatabase<KioskDbSchema>;

export function openKioskDb(name = DB_NAME): Promise<KioskDb> {
  return openDB<KioskDbSchema>(name, DB_VERSION, {
    upgrade(db) {
      const outbox = db.createObjectStore('outbox', { keyPath: 'seq', autoIncrement: true });
      outbox.createIndex('eventId', 'eventId', { unique: true });
      const nonces = db.createObjectStore('nonces', { keyPath: 'key' });
      nonces.createIndex('timeStep', 'timeStep');
      db.createObjectStore('rejectedLog', { keyPath: 'id', autoIncrement: true });
      db.createObjectStore('config', { keyPath: 'id' });
    },
  });
}

export type { RejectedEvent };
