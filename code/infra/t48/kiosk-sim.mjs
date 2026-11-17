#!/usr/bin/env node
// T48 (issue #50): giả lập một kiosk gửi sự kiện chấm công vào edge thật, để đo "0 mất, 0 trùng" khi đứt kết nối.
// Hành vi giống src/outbox của kiosk: mỗi lượt quét ghi vào outbox (ở đây là bộ nhớ của tiến trình) rồi mới
// "mở cổng"; định kỳ gửi lô ≤ 100 lên POST /api/kiosk/events:batch; chỉ xóa eventId có trong
// accepted ∪ duplicates ∪ rejected; lỗi mạng / 5xx thì giữ lô và thử lại.
// Không cần thư viện ngoài (Node ≥ 18). Hướng dẫn chạy và kết quả: docs/testing/t48-mat-ket-noi.md.
//
//   node code/infra/t48/kiosk-sim.mjs --base http://127.0.0.1:8080 --employee 300001 --count 120
//
// Tùy chọn:
//   --base URL            gốc của edge (mặc định http://127.0.0.1:8080)
//   --key KEY             X-Kiosk-Key (mặc định dev-kiosk-key-BD-K01, seed công khai trong db/dev)
//   --gate ID             cổng của kiosk (mặc định BD-G01)
//   --employee N          employeeId dùng cho cả lượt chạy, để đếm riêng ở DB (mặc định 300001)
//   --count N             số lượt quét (mặc định 120)
//   --interval-ms N       khoảng cách giữa hai lượt quét (mặc định 250)
//   --sync-ms N           chu kỳ đồng bộ (mặc định 1000)
//   --granted-ratio X     tỉ lệ GRANTED, còn lại DENIED qr-expired (mặc định 0.75)
//   --lose-ack-every N    cứ N lô thì bỏ response của một lô dù edge đã trả 200, như mất ack (mặc định 0 = tắt)
//   --vectors PATH        file khóa TEST ONLY để ký mã GRANTED (mặc định docs/api/test-vectors/qr-v1.json)
//   --drain-timeout-s N   chờ tối đa bao lâu để outbox về 0 sau lượt quét cuối (mặc định 300)
//   --out PATH            ghi tóm tắt + danh sách eventId ra file JSON

import { createPrivateKey, randomBytes, randomUUID, sign } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const args = Object.fromEntries(
  process.argv.slice(2).reduce((acc, a, i, all) => (a.startsWith('--') ? [...acc, [a.slice(2), all[i + 1]]] : acc), []),
);
const opt = {
  base: args.base ?? 'http://127.0.0.1:8080',
  key: args.key ?? 'dev-kiosk-key-BD-K01',
  gate: args.gate ?? 'BD-G01',
  employee: Number(args.employee ?? 300001),
  count: Number(args.count ?? 120),
  intervalMs: Number(args['interval-ms'] ?? 250),
  syncMs: Number(args['sync-ms'] ?? 1000),
  grantedRatio: Number(args['granted-ratio'] ?? 0.75),
  loseAckEvery: Number(args['lose-ack-every'] ?? 0),
  vectors: args.vectors ?? resolve(here, '../../../docs/api/test-vectors/qr-v1.json'),
  drainTimeoutS: Number(args['drain-timeout-s'] ?? 300),
  out: args.out,
};

// ---- mã QR v1 (docs/api/qr-format.md), ký bằng khóa TEST ONLY keyVersion 1 ----
const testKey = JSON.parse(readFileSync(opt.vectors, 'utf8')).keys.find((k) => k.status === 'ACTIVE');
const privateKey = createPrivateKey(testKey.privateKeyPkcs8Pem);
const b64url = (buf) => Buffer.from(buf).toString('base64url');

function scanOnce() {
  const step = Math.floor(Date.now() / 30_000);
  const nonce = randomBytes(8);
  const payload = Buffer.alloc(18);
  payload.writeUInt32BE(opt.employee, 0);
  payload.writeUInt32BE(step, 4);
  payload.writeUInt16BE(testKey.keyVersion, 8);
  nonce.copy(payload, 10);
  const head = `v1.${b64url(payload)}`;
  const code = `${head}.${b64url(sign(null, Buffer.from(head, 'ascii'), privateKey))}`;
  const granted = Math.random() < opt.grantedRatio;
  return {
    eventId: randomUUID(),
    gateId: opt.gate,
    employeeId: opt.employee,
    direction: 'IN',
    scannedAt: new Date().toISOString(),
    code,
    qrTimeStep: step,
    keyVersion: testKey.keyVersion,
    nonce: b64url(nonce),
    result: granted ? 'GRANTED' : 'DENIED',
    denyReason: granted ? null : 'qr-expired',
    recordedOffline: !online,
  };
}

// ---- outbox + đồng bộ ----
const outbox = new Map(); // eventId -> event, giữ thứ tự ghi
const all = [];
const stats = { batchesSent: 0, eventsSent: 0, accepted: 0, duplicates: 0, rejected: 0, networkErrors: 0, http5xx: 0, lostAcks: 0, fatal: 0 };
const rejectedLog = [];
let online = true;
let syncing = false;

async function syncOnce() {
  if (syncing) return;
  syncing = true;
  try {
    while (outbox.size > 0) {
      const batch = [...outbox.values()].slice(0, 100);
      stats.batchesSent++;
      stats.eventsSent += batch.length;
      let res;
      try {
        res = await fetch(`${opt.base}/api/kiosk/events:batch`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', 'X-Kiosk-Key': opt.key },
          body: JSON.stringify({ events: batch }),
          signal: AbortSignal.timeout(10_000),
        });
      } catch {
        stats.networkErrors++;
        online = false;
        return;
      }
      if (res.status >= 500 || res.status === 408 || res.status === 429) {
        stats.http5xx++;
        online = false;
        return;
      }
      if (res.status !== 200) {
        stats.fatal++;
        console.error(`[sim] edge trả ${res.status} cho cả lô: ${await res.text()}`);
        return;
      }
      const result = await res.json();
      online = true;
      if (opt.loseAckEvery > 0 && stats.batchesSent % opt.loseAckEvery === 0) {
        stats.lostAcks++; // edge đã ghi, nhưng coi như response bị mất: không xóa gì, lần sau gửi lại
        return;
      }
      stats.accepted += result.accepted.length;
      stats.duplicates += result.duplicates.length;
      stats.rejected += result.rejected.length;
      rejectedLog.push(...result.rejected);
      const acked = [...result.accepted, ...result.duplicates, ...result.rejected.map((r) => r.eventId)];
      for (const id of acked) outbox.delete(id);
      if (acked.length === 0) return;
    }
  } finally {
    syncing = false;
  }
}

const t0 = Date.now();
const log = (msg) => console.log(`[${((Date.now() - t0) / 1000).toFixed(1).padStart(6)} s] ${msg}`);
let lastLine = '';
const tick = setInterval(() => {
  const line = `quét ${all.length}/${opt.count} · outbox ${outbox.size} · ${online ? 'online' : 'OFFLINE'}`;
  if (line !== lastLine) log(line);
  lastLine = line;
}, 1000);
const syncTimer = setInterval(() => void syncOnce(), opt.syncMs);

log(`bắt đầu: ${opt.count} lượt quét vào ${opt.base}, employeeId ${opt.employee}`);
for (let i = 0; i < opt.count; i++) {
  const e = scanOnce();
  outbox.set(e.eventId, e); // ghi outbox TRƯỚC khi "mở cổng"
  all.push(e);
  void syncOnce(); // như requestSync sau mỗi lượt quét
  await new Promise((r) => setTimeout(r, opt.intervalMs));
}
log('đã quét xong, chờ outbox về 0');
const deadline = Date.now() + opt.drainTimeoutS * 1000;
while (outbox.size > 0 && Date.now() < deadline) {
  await new Promise((r) => setTimeout(r, 500));
}
// Nếu mất ack ở lượt cuối thì có thể còn sót, đồng bộ thêm một lần cho chắc.
await syncOnce();
clearInterval(syncTimer);
clearInterval(tick);

const summary = {
  base: opt.base,
  employeeId: opt.employee,
  scans: all.length,
  granted: all.filter((e) => e.result === 'GRANTED').length,
  denied: all.filter((e) => e.result === 'DENIED').length,
  recordedOffline: all.filter((e) => e.recordedOffline).length,
  outboxLeft: outbox.size,
  ...stats,
  rejectedTypes: [...new Set(rejectedLog.map((r) => r.type))],
  seconds: Math.round((Date.now() - t0) / 1000),
};
log(`xong: ${JSON.stringify(summary)}`);
if (opt.out) writeFileSync(opt.out, JSON.stringify({ summary, eventIds: all.map((e) => e.eventId) }, null, 2));
process.exitCode = outbox.size === 0 && stats.fatal === 0 ? 0 : 1;
