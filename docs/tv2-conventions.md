# Quy ước T01/T03 và hướng dẫn đặc tả use case

Ngày 08/10/2026. Trạng thái: Chờ review. TV2 chuẩn bị; TV5 Lê Đức Tâm review mẫu, TV1 review quy ước chung, TV3 review quyền/NFR. Ngày duyệt: chưa có.

## Nguồn và quyết định

[Plan triển khai](implementation-plan-t01-t03.md) xác định phạm vi T01/T03. [Phương án OQ-01–OQ-08](t01-decisions.md) là cơ sở đề xuất áp dụng trong UC minh họa; đã có lựa chọn cụ thể, chưa có phê duyệt nhóm. README/workbook có các giả định cũ; nội dung đồng bộ được chuẩn bị tại mục 5 của tài liệu quyết định.

## ID, actor và truy vết

- FR mô tả điều hệ thống phải làm; UC mô tả tương tác để actor đạt mục tiêu; user story mô tả nhu cầu và acceptance criteria kiểm chứng được. Không coi từng bước gọi API là một UC.
- Dùng `FR-01`, `UC-01`, `US-01` tăng tuần tự; các ID cùng một dòng mapping không cần cùng số. ID đã ngừng dùng không cấp lại. T03 chỉ giữ UC-01 đã có, chưa cấp danh mục FR/US mới thuộc T08.
- NFR lấy mã do TV3 cấp; chưa có thì ghi “Chờ TV3 cấp mã”, kèm yêu cầu và nguồn, không tạo mã tham chiếu giả.
- `uc:UC-01` là label mục; `tab:UC-01` là label bảng. Mỗi label có đúng một định nghĩa. Môi trường tự tạo hai label này, người viết không tạo lại.

| ID | Tên chuẩn | Tiếng Việt |
|---|---|---|
| ACT-01 | Employee | Nhân viên |
| ACT-02 | Production Supervisor | Giám sát sản xuất |
| ACT-03 | HR Staff | Nhân sự |
| ACT-04 | Security Guard | Bảo vệ |
| ACT-05 | System Administrator | Quản trị hệ thống |
| ACT-06 | Executive Management | Ban điều hành |
| EXT-01 | HR/Payroll System | Hệ thống nhân sự/tính lương hiện hữu |
| EXT-02 | Turnstile Control System | Hệ thống điều khiển cổng xoay hiện hữu |

Các mã là tham chiếu tài liệu, không tạo thêm vai trò RBAC. Kiosk, DB, broker nằm trong ranh giới hệ thống không phải actor ngoài. Actor phụ chỉ ghi khi có tương tác thực sự trong UC đó.

## Tạo một UC

1. Sao chép `report/templates/usecase-template.tex` thành `report/sections/uc/UC-XX.tex`; chọn ID chưa dùng, tên động từ + mục tiêu.
2. Điền các trường, đổi trạng thái và bỏ mọi placeholder. Trạng thái hợp lệ: Nháp / Chờ review / Đã thống nhất; không điền ngày duyệt trước xác nhận thực tế.
3. Tại nhóm chức năng phù hợp trong `report/sections/02-functional-requirements.tex`, thêm `\input{sections/uc/UC-XX}`. Không input trực tiếp file template.
4. Build `latexmk` từ `report/`, xem bảng và trang nối tiếp trong `report/build/main.pdf`. File build không commit.

API mới trong `report/config/macros.tex`:

```tex
\begin{usecasespec}{UC-XX}{Tên use case}
\ucfield{Actor chính}{Employee (ACT-01)}
\ucflow{Luồng chính}
\ucstep{1}{Nhân viên yêu cầu thực hiện thao tác.}
\ucstep{2}{Hệ thống kiểm tra điều kiện.}
\ucflow{Ngoại lệ}
\ucbranch{E1 tại bước 2}{Điều kiện không đạt: hệ thống thông báo lý do,
  không thay đổi dữ liệu; kết thúc thất bại.}
\end{usecasespec}
```

Đây là trích đoạn minh họa API, không thay cho các trường đầy đủ trong template. `\usecase` 8 đối số vẫn được giữ để tương thích; đặc tả mới dùng `usecasespec`.

## Quy tắc nội dung và bảng dài

- Có mục tiêu, actor chính/phụ, trigger, tiền điều kiện, dependencies, luồng chính, thay thế, ngoại lệ, hai hậu điều kiện, FR/quy tắc/NFR, quyết định và trạng thái.
- Trigger là hành động khởi đầu; tiền điều kiện là trạng thái trước hành động. Dependencies không mặc nhiên là UML include/extend.
- Một bước một hàng `\ucstep`; ghi rõ actor hoặc hệ thống làm gì. `\ucbranch{A1 tại bước 3}{...}` hoặc `E1` nêu điều kiện, phản hồi, dữ liệu giữ lại và bước quay lại/kết thúc. Không dùng nhánh không có bước đích.
- Hậu điều kiện thành công là kết quả quan sát/kiểm chứng được. Hiển thị QR không đồng nghĩa đã chấm công. Hậu điều kiện thất bại nêu trạng thái thực còn lại; không mặc định rollback được lệnh cổng ngoài hệ thống.
- Bảng dùng `xltabular`, tự lặp header khi qua trang; không đặt trong `table`, `minipage` hoặc `resizebox`. Không dùng `multirow` bao toàn bộ luồng. Mỗi hàng phải ngắn hơn một trang: chia bước dài/nhánh dài thành nhiều hàng và ghi “tiếp” khi cần. Không nhét cả luồng vào một ô.
- `\ucfield`, `\ucbranch` gộp hai cột đầu; cột mô tả tự xuống dòng. Với đường dẫn/mã dài dùng `\path{...}` hoặc mô tả ngắn để tránh tràn.
- Luồng UC diễn đạt nghiệp vụ; thuật toán, topology, HTTP status và tên bảng thuộc thiết kế/ADR. Liên kết tới OQ phù hợp thay vì sao chép thiết kế vào từng bước.

## Trạng thái đầu vào

| Nội dung | Trạng thái | Cách dùng |
|---|---|---|
| OQ-01–OQ-08 | Có phương án, chờ review | Dùng làm cơ sở đề xuất, liên kết `t01-decisions.md` |
| API Turnstile/HR thật | Chưa có hợp đồng | Không khẳng định ACK là đi qua/nhận đủ |
| Mã NFR và pháp lý | Chờ TV3 xác minh | Nêu yêu cầu gốc, không giả ID/văn bản |
| Danh mục FR/US đầy đủ | T08 trở đi | UC-01 dẫn nhóm FR trong đề, chưa gán mã FR |
| Review mẫu T03 | Chờ TV5 | Không ghi T03 đã được nhóm nghiệm thu |
