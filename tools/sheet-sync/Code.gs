/**
 * Nhận cập nhật từ GitHub Actions (.github/scripts/sheet-sync.sh) và ghi vào tab "M2 Tasks".
 * Dán file này vào Extensions → Apps Script của sheet kế hoạch. Cài đặt: tools/sheet-sync/README.md
 *
 * Payload: {token, updates: [{id:"T42", status?:"Xong", owner?:"TV3", note?:"PR #80", onlyIfStatus?:"Chưa bắt đầu"}]}
 * Chỉ ghi các cột: E (Người làm), K (Trạng thái), M (Ghi chú — chỉ thêm, không xóa).
 */
const SHEET = 'M2 Tasks';
const HEADER_ROW = 4;
const COL = { id: 1, owner: 5, status: 11, note: 13 };
const STATUSES = ['Chưa bắt đầu', 'Đang làm', 'Chờ review', 'Xong'];
const OWNERS = ['TV1', 'TV2', 'TV3', 'TV4', 'TV5', 'TV6', 'Cả nhóm', 'Chờ chốt'];

function doPost(e) {
  let body;
  try { body = JSON.parse(e.postData.contents); } catch (err) { return json_({ ok: false, error: 'JSON không hợp lệ' }); }
  const token = PropertiesService.getScriptProperties().getProperty('SYNC_TOKEN');
  if (!token || body.token !== token) return json_({ ok: false, error: 'Sai token' });

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const sh = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(SHEET);
    if (!sh) return json_({ ok: false, error: 'Không có tab ' + SHEET });
    const last = sh.getLastRow();
    const ids = sh.getRange(HEADER_ROW + 1, COL.id, Math.max(last - HEADER_ROW, 1), 1).getValues().map(r => String(r[0]).trim());
    const result = [];
    (body.updates || []).forEach(u => {
      const i = ids.indexOf(u.id);
      if (i < 0) { result.push({ id: u.id, skipped: 'không có trong sheet' }); return; }
      const row = HEADER_ROW + 1 + i;
      const changed = {};
      if (u.status && STATUSES.indexOf(u.status) >= 0) {
        const cur = sh.getRange(row, COL.status).getValue();
        const allowed = !u.onlyIfStatus || cur === u.onlyIfStatus;
        if (allowed && cur !== u.status) { sh.getRange(row, COL.status).setValue(u.status); changed.status = cur + ' → ' + u.status; }
      }
      if (u.owner && OWNERS.indexOf(u.owner) >= 0) {
        const cur = sh.getRange(row, COL.owner).getValue();
        if (cur !== u.owner) { sh.getRange(row, COL.owner).setValue(u.owner); changed.owner = cur + ' → ' + u.owner; }
      }
      if (u.note) {
        const cell = sh.getRange(row, COL.note);
        const cur = String(cell.getValue() || '');
        if (cur.indexOf(u.note) < 0) { cell.setValue(cur ? cur + '; ' + u.note : u.note); changed.note = u.note; }
      }
      result.push({ id: u.id, changed: changed });
    });
    return json_({ ok: true, result: result });
  } finally {
    lock.releaseLock();
  }
}

function doGet() { return json_({ ok: true, info: 'sheet-sync đang chạy' }); }

function json_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
