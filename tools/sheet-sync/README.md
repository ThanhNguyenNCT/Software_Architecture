# Đồng bộ task GitHub → Google Sheet

Task M2 nằm ở hai nơi:

- **GitHub:** issue `T36`–`T69` và project [TMC M2 – Kế hoạch nhóm](https://github.com/users/ThanhNguyenNCT/projects/1). Đây là nơi làm việc hằng ngày.
- **Google Sheet:** tab `M2 Tasks` dùng để xem tổng quan, timeline và tiến độ từng người. Sheet **tự cập nhật** theo GitHub, không cần sửa tay.

## Cái gì cập nhật cái gì

| Trên GitHub | Tab `M2 Tasks` |
|---|---|
| Gắn label `tv1`…`tv6` vào issue | Cột **Người làm** = TVx |
| Assign issue cho ai đó | Trạng thái `Chưa bắt đầu` → `Đang làm` |
| Mở PR (draft) có `Closes #<issue>` | `Đang làm`, ghi chú `PR #n` |
| Mở PR thường hoặc chuyển PR draft sang ready | `Chờ review` |
| Merge PR, hoặc đóng issue (Close as completed) | `Xong` |
| Mở lại issue, hoặc đóng PR không merge | `Đang làm` |

Mỗi đêm 00:00 và khi bấm **Run workflow**, workflow đồng bộ lại toàn bộ: issue đã đóng → `Xong`, label → người làm.

Quy ước cho PR: PR làm xong task thì trong mô tả ghi `Closes #44`; chỉ `Closes` (hoặc đóng issue) mới chuyển dòng sang `Xong`. Mã task trong tiêu đề, ví dụ `feat(backend): T42 ký QR Ed25519`, chỉ gắn PR vào task: merge xong mà issue còn mở thì task về `Đang làm` (nếu đang `Chờ review`). PR làm một phần ghi `Refs #44` và không nhắc mã task khác trong tiêu đề, vì script bắt mọi `Txx` trong tiêu đề. Lần đồng bộ toàn bộ (tay hoặc 00:00 hằng ngày) đưa task có issue còn mở mà đang `Xong` về `Đang làm`.

Script chỉ ghi vào cột E (Người làm), K (Trạng thái) và M (Ghi chú, chỉ thêm vào, không xóa chữ có sẵn). Các tab M1 không bị đụng tới.

## Cài đặt (TV1 làm một lần)

1. Import `TMC_M2_KeHoach_Nhom.xlsx` vào sheet: **File → Import → Upload → Insert new sheet(s)**.
2. Trong sheet: **Extensions → Apps Script**. Dán nội dung [`Code.gs`](Code.gs) rồi lưu.
3. **Project Settings → Script properties → Add property**: `SYNC_TOKEN` = một chuỗi ngẫu nhiên dài. Có thể tạo bằng `openssl rand -hex 24`.
4. **Deploy → New deployment → Web app**, chọn *Execute as: Me*, *Who has access: Anyone*. Cho phép quyền truy cập rồi copy **Web app URL**.
5. Trên GitHub: **Settings → Secrets and variables → Actions → New repository secret**:
   - `SHEET_SYNC_URL` = Web app URL
   - `SHEET_SYNC_TOKEN` = chuỗi ở bước 3
6. Kiểm tra: **Actions → Đồng bộ task sang Google Sheet → Run workflow**. Log in ra `"ok":true` và cột Người làm trong sheet khớp với label.

Ở bước 4, *Anyone* nghĩa là ai có URL cũng gửi được request. Request thiếu `SYNC_TOKEN` thì bị từ chối, nên không ghi được gì vào sheet. Không dán URL hoặc token vào issue hay chat nhóm.

Mỗi lần sửa `Code.gs`: **Deploy → Manage deployments → Edit → Version: New version**, URL giữ nguyên.

## Chạy thử ở máy

```bash
GITHUB_EVENT_NAME=workflow_dispatch GITHUB_EVENT_PATH=/dev/null \
GITHUB_REPOSITORY=ThanhNguyenNCT/Software_Architecture DRY_RUN=1 \
bash .github/scripts/sheet-sync.sh
```

Lệnh trên chỉ in ra danh sách sẽ cập nhật, không gửi gì đi.
