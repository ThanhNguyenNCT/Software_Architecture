# Bàn giao T01/T03 - Chờ review

Ngày kiểm tra: 08/10/2026. Nhánh: `report/tv2-t01-t03-usecase-template`.

## Kết quả

Giả định kiosk tự kiểm tra QR và app tự sinh mã offline trước đây chưa giải quyết việc dùng lại mã giữa các kiosk hoặc độ trễ thu hồi quyền. [Tài liệu quyết định](t01-decisions.md) đã chọn phương án cụ thể cho cả OQ-01–OQ-08, nêu căn cứ từ đề, phần nhóm bổ sung, giới hạn và nội dung cần đồng bộ. UC-01 minh họa theo phương án cấp mã phía hệ thống, không tạo chấm công chỉ vì hiển thị QR.

Mẫu `usecasespec` dùng bảng ba cột nhiều trang, caption/label duy nhất và tiêu đề nối tiếp. Mỗi bước/nhánh là một hàng; có trigger, actor chính/phụ, dependencies, hậu điều kiện thành công/thất bại và truy vết nguồn. Macro `\usecase` 8 đối số được giữ tương thích. Thêm package `xltabular` vào `report/main.tex`; giãn dòng đơn chỉ áp dụng bên trong mẫu mới.

| Đầu ra | Vị trí |
|---|---|
| Phương án đề xuất và nội dung đồng bộ workbook/README | [t01-decisions.md](t01-decisions.md) |
| Quy ước, actor, hướng dẫn tạo UC | [tv2-conventions.md](tv2-conventions.md) |
| Macro dùng chung | `report/config/macros.tex` |
| Template sao chép | `report/templates/usecase-template.tex` |
| UC-01 minh họa | `report/sections/uc/UC-01.tex` |
| Điểm input UC | `report/sections/02-functional-requirements.tex` |
| Checklist theo bằng chứng | [tasks-tran-dang-khoa.md](tasks-tran-dang-khoa.md) |
| PDF review local, không commit | `report/build/main.pdf` |

## Kiểm tra đã thực hiện

- Build toàn báo cáo bằng `latexmk`: thành công, exit code 0; PDF 26 trang (bìa và 25 trang đánh số). Không có undefined reference hoặc label trùng của UC sau các vòng build.
- Kiểm tra ảnh render UC-01 ở trang PDF 9–11 (số trang in 8–10): chữ tiếng Việt, nội dung, caption, xuống dòng, header lặp lại, footer, nhánh và hậu điều kiện đều đọc được, không tràn cột.
- Fixture riêng: một UC ngắn, một bảng dùng macro cũ, một UC dài 50 bước và 12 ngoại lệ; build thành công, 9 trang, kiểm tra ảnh cả 9 trang. Bảng dài trải qua 7 trang với header lặp, đủ bước 1–50, nhánh E1–E12 và hàng cuối; tham chiếu mục/bảng giải quyết được. Không có Overfull/Underfull trong fixture.
- Template và UC thử không được input vào báo cáo chính. UC-01 chỉ có một nguồn; có đúng một label mục và một label bảng trong AUX. `git diff --check` đạt.
- Fixture và ảnh kiểm tra ở `tmp/t01-t03/`, không đưa vào danh sách file commit của thay đổi này. Workbook kế hoạch nhóm được đưa vào Git cùng tài liệu T01/T03 để người review truy được nguồn; nội dung `tmp/` vẫn được bỏ qua.

### Cảnh báo và giới hạn còn lại

- MiKTeX hiện dùng `longtable` 4.24 (2025-10-13), phát thông báo `ignored error: Infinite glue shrinkage found in box being split` khi ngắt bảng. Build vẫn exit 0, ảnh kiểm tra không bị lỗi. Đây là vấn đề đã được ghi nhận ở [LaTeX issue #1907](https://github.com/latex3/latex2e/issues/1907) và thông báo sửa trong [LaTeX News 43](https://www.latex-project.org/news/latex2e-news/ltnews43.pdf). Không sửa nội bộ thư viện hay cập nhật toàn bộ TeX distribution trong task này.
- Cảnh báo ngoài phần mới: thiếu hyphenation tiếng Việt của môi trường; Overfull khoảng 2,18pt ở bìa và 4,38pt ở mục NFR; enumitem negative labelwidth ở ADR; đích PDF `page.1` trùng do đánh số bìa/nội dung hiện hữu. Không có thay đổi `titlepage.tex`, `layout.tex`, NFR hay ADR trong đợt này.
- Fixture riêng có cảnh báo cấp bookmark vì nhảy từ section sang subsubsection để thử mẫu; báo cáo chính đặt UC dưới subsection nên không có cảnh báo này.
- Báo cáo vẫn chứa TODO/hình placeholder của các task khác. Đây là bản kiểm tra T03, chưa phải bản nộp M1 hoàn chỉnh.

### Lệnh tái lập trên PowerShell

Máy có Perl tại `C:\Program Files\Git\usr\bin` nhưng chưa có trong PATH mặc định. Trong terminal ở thư mục `report/`:

```powershell
$env:PATH = 'C:\Program Files\Git\usr\bin;' + $env:PATH
latexmk
```

Nếu còn giữ fixture local đã tạo:

```powershell
# Từ thư mục gốc repo
python tmp/t01-t03/make-fixtures.py
Set-Location report
$env:PATH = 'C:\Program Files\Git\usr\bin;' + $env:PATH
latexmk -quiet '-outdir=../tmp/t01-t03/build' '../tmp/t01-t03/fixtures.tex'
```

MiKTeX cần được phép ghi log/cache trong profile người dùng. Dấu nháy quanh tham số output tránh PowerShell tách sai đối số. Có thể kiểm tra lại bảng dài bằng cách sao chép template vào file thử ngoài báo cáo và thêm nhiều hàng `\ucstep`/`\ucbranch`.

## Nội dung sẵn sàng cho PR/review

**Tiêu đề đề xuất:** `docs(report): hoàn thiện mẫu UC và phương án T01/T03`.

**Mô tả:** Bảng UC cũ nằm trong float nên không ngắt trang, đồng thời ví dụ QR khẳng định app tự sinh mã offline khi chính sách chưa rõ. Thay UC minh họa bằng bảng `xltabular` nhiều trang, giữ API macro cũ, bổ sung template/hướng dẫn và phương án cho tám quyết định từ đề M1. UC-01 có các nhánh phiên hết hạn, mất quyền, không cấp được mã và lỗi hiển thị, cùng hậu điều kiện phân biệt với chấm công. Đã build báo cáo và kiểm tra trực quan bảng ngắn/dài, tương thích macro cũ; các cảnh báo môi trường/phần cũ được liệt kê ở trên.

**Review cần thực hiện:**

- TV5 Lê Đức Tâm: mẫu đủ trường, các nhánh có bước đích và hậu điều kiện đúng; luồng cấp QR/giới hạn API hợp lý.
- TV3: giới hạn quyền offline 30 phút, cửa sổ QR, QR tạm, mã NFR, căn cứ pháp lý.
- TV1: quy ước chung, tên/vai trò và cập nhật README/bảng thành viên từ nội dung đã chuẩn bị.
- TV6: topology và hành vi khi lỗi/đồng bộ; TV4 nhận đề xuất style để xem xét ở task của mình.

Phần LaTeX/UC-01 đã được commit và push trên nhánh `report/tv2-t01-t03-usecase-template`. Tài liệu T01/T03 và workbook được đưa vào Git ở commit bàn giao kế tiếp. Chưa mở PR hoặc gửi thông báo cho thành viên. T03 hoàn thành phần kỹ thuật, **Chờ review**; T01 có phương án cụ thể, chờ thống nhất nhóm. Không mở rộng sang T08–T28 hoặc code M2, đúng phạm vi plan.
