// IndexedDB của kiosk (thư viện `idb`, tech-stack.md 2.9). Một DB, ba store:
// - outbox:      sự kiện chờ gửi, theo thứ tự ghi (seq tự tăng), eventId duy nhất.
// - nonces:      cache nonce cục bộ (qr-format.md "Quy tắc fail-open"), khóa employeeId:timeStep:nonce.
// - rejectedLog: sự kiện edge trả rejected[]; giữ để tra cứu, không bao giờ gửi lại.

import { openDB, type DBSchema, type IDBPDatabase } from 'idb';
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

export interface KioskDbSchema extends DBSchema {
  outbox: { key: number; value: OutboxRecord; indexes: { eventId: string } };
  nonces: { key: string; value: NonceRecord; indexes: { timeStep: number } };
  rejectedLog: { key: number; value: RejectedLogRecord };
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
    },
  });
}

export type { RejectedEvent };
