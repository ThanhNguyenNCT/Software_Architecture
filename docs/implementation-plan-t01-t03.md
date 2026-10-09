# Implementation plan: Chuẩn bị/T01 và T03

Ngày kiểm tra: 08/10/2026. Người thực hiện: Trần Đăng Khoa (TV2). Hạn kế hoạch nhóm: 09/10/2026.

Tài liệu này giữ nội dung kế hoạch ban đầu. Cập nhật triển khai 08/10/2026: đã tạo nhánh `report/tv2-t01-t03-usecase-template`, tổng hợp [phương án OQ-01–OQ-08](t01-decisions.md), xây [quy ước và hướng dẫn](tv2-conventions.md), mẫu LaTeX và UC-01. Yêu cầu mới của người dùng thay phần “chỉ ghi nhận/chờ chốt” bằng phương án đề xuất cụ thể để triển khai T03; không đồng nghĩa nhóm đã phê duyệt. Xem [bàn giao và kiểm tra](t01-t03-review.md) để biết kết quả và phần còn lại.

## 1. Kết quả kiểm tra bản cập nhật

Nguồn: `docs/TMC M1 – Kế hoạch nhóm.xlsx`, sheet `Giả định`, vùng A4:E13; sheet `Phân công`, vùng A5:F10; sheet `Mẫu & Quy ước`, dòng 11–18.

### Những gì đã thay đổi

- Sheet `Giả định` bổ sung cột D: **Điểm cần sửa hoặc bổ sung**. Đây là ghi nhận vấn đề cần giải quyết; cột B `Quyết định` và cột C `Lý do / ghi chú` vẫn giữ các phát biểu cũ.
- Chưa có nội dung chốt chuyển xác minh QR về edge, phạm vi chống dùng lại, giới hạn offline, nơi sinh mã và thời điểm ghi chấm công.
- Phân công đã đủ 6 người: TV1 Nguyễn Công Thành; TV2 Trần Đăng Khoa; TV3 Đặng Đình Thiên Quân; TV4 Nguyễn Gia Khiêm; TV5 Lê Đức Tâm; TV6 Nguyễn Chí Duy Khang.
- README và `report/sections/00-members.tex` chưa cập nhật vai trò theo tên. Checklist cá nhân cũ vẫn còn câu TV5 chưa có tên, cần sửa.

### Các mục cần quyết định thay vì chỉ ghi nhận

| Mã vấn đề đề xuất | Cần chốt | Đề xuất để nhóm xem xét | Phối hợp | Ảnh hưởng tới T03 |
|---|---|---|---|---|
| OQ-01 | Ai sinh QR, thiết bị có tự sinh khi mất mạng không? | Mô tả rõ backend/edge cấp mã hay thiết bị tự sinh; không mặc định app/web giữ secret | TV2, TV3, TV5 | Không giữ luồng offline tự sinh QR của mẫu cũ như một sự thật đã chốt |
| OQ-02 | Ai xác minh và lưu trạng thái mã đã dùng, dùng một lần trong phạm vi nào? | Cân nhắc edge chung trong LAN; nếu giữ kiosk tự xác minh phải nêu giới hạn liên kiosk/liên nhà máy | TV3, TV5, TV6 | Mẫu phải có liên kết tới giả định và trạng thái quyết định |
| OQ-03 | Offline nghĩa là mất WAN hay mất LAN/edge/Turnstile? | Phân biệt từng lỗi, chỉ tiếp tục tự động trong điều kiện xác định được quyền và lưu được dữ liệu | TV2, TV3, TV5, TV6 | Ngoại lệ ghi điều kiện cụ thể, không dùng một nhánh “mất mạng vẫn chạy” cho mọi trường hợp |
| OQ-04 | Khi nào tính là sự kiện chấm công thành công? | Phân biệt QR hợp lệ, lệnh mở cổng thành công và xác nhận người đi qua theo API có sẵn | TV2, TV5, TV6 | Hậu điều kiện không được khẳng định một kết quả chưa quan sát được |
| OQ-05 | QR tạm hết hạn và dùng một lần thế nào? | Ghi rõ 24 giờ/tới cuối ngày; quyền cấp/thu hồi; dùng cho một lượt hay cả ngày | TV2, TV3 | Ghi câu hỏi mở, không đưa vào UC mẫu nếu chưa thống nhất |
| OQ-06 | Hạ tầng chính xác và đồng bộ quyền/cấu hình | Viết rõ tổng cộng 2 edge + 1 trung tâm; phân biệt sự kiện gửi lên với cấu hình/quyền cập nhật xuống | TV5, TV6 | Dẫn chiếu thiết kế, không nhúng topology vào mẫu UC |
| OQ-07 | Kỳ xuất HR và điều kiện nhận đủ dữ liệu | Chốt tháng trước, múi giờ, dữ liệu về muộn, xác nhận, chống trùng và cảnh báo | TV2, TV5 | Dùng quy tắc chung để viết UC sau, không mở rộng T03 sang đặc tả gửi HR |
| OQ-08 | Vai trò RabbitMQ, phạm vi mock và căn cứ pháp lý | Chủ phần cập nhật quyết định cuối; TV3 xác minh pháp lý, TV5/TV6 chốt kỹ thuật | TV3, TV5, TV6 | Không chặn việc xây mẫu; chưa coi các ghi chú là ADR đã chấp nhận |

Các điểm trên không ngăn xây dựng và kiểm tra mẫu UC. Chúng ngăn việc tự đánh dấu các giả định tương ứng đã được giải quyết hoặc biến UC minh họa thành đặc tả nghiệp vụ đã duyệt.

## 2. Mẫu tham khảo và quyết định thiết kế tài liệu

Đã đọc các file trong `D:/TranDangKhoa/HK261-Năm 4/Đồ án chuyên ngành/Report/sections/uc/`:

- `UC-PF-01.tex`: bảng ba cột, luồng chính theo bước, ngoại lệ ghi bước tiếp tục/kết thúc.
- `UC-IB-03.tex`: luồng tương tác với actor phụ và xử lý lỗi tại từng bước.
- `UC-PI-05.tex`: bảng dài, nhiều nhánh quyền hạn và cập nhật đồng thời.

Áp dụng bố cục và cách đánh số, không sao chép nghiệp vụ thanh toán/bán hàng, tên actor, ID, ngày duyệt hoặc các quan hệ include/extend của dự án cũ.

Mẫu BTL hiện có là `\usecase` 8 đối số, dùng `table[H]` chứa `tabularx`: cả bảng không ngắt qua trang, các bước đang gộp trong một ô. Mẫu tham khảo dùng `xltabular`, có thể ngắt bảng theo hàng. Một hàng quá cao vẫn cần chia thành nhiều hàng.

Hướng triển khai chọn cho kế hoạch:

1. Thêm môi trường `usecasespec` và các lệnh hỗ trợ có tiền tố `uc` trong `report/config/macros.tex`.
2. Dùng `xltabular` ba cột: trường nội dung / số bước / mô tả, không bọc trong float `table`.
3. Giữ nguyên chữ ký macro `\usecase` cũ để không phá tương thích; chuyển mẫu UC-01 hiện tại sang mẫu mới. Cập nhật hướng dẫn để UC viết mới dùng `usecasespec`.
4. Khai báo gói `xltabular` trong `report/main.tex`, kiểm tra tương thích với các gói bảng đang có. Đây là thay đổi dùng chung cần trình bày rõ trong PR.
5. Mỗi UC nằm trong file riêng ở `report/sections/uc/`, được `\input` từ mục 2.

API dự kiến: `\begin{usecasespec}{UC-01}{Tên}`; `\ucfield{Trường}{Nội dung}`; `\ucflow{Luồng chính}`; `\ucstep{1}{Nội dung}`; `\ucbranch{E1 tại bước 3}{Điều kiện, phản hồi và điểm kết thúc/quay lại}`. Đây là thiết kế API của kế hoạch, chưa phải macro đã tồn tại.

## 3. Quy ước đề xuất để thống nhất trong T01

- Giữ ID tuần tự theo repo: `FR-01`, `UC-01`, `US-01`; không đổi sang UC theo tiền tố miền chỉ vì mẫu tham khảo dùng cách đó.
- Các mã ở cùng dòng truy vết không bắt buộc cùng số. Khi loại bỏ một ID đã dùng, ghi ngừng sử dụng, không tái cấp cho nội dung khác.
- Dùng `ACT-01` đến `ACT-06` cho 6 actor trong đề; `EXT-01`, `EXT-02` cho hai hệ thống ngoài. Chỉ là mã tham chiếu, không tạo thêm vai trò RBAC.
- Tên chuẩn: Employee, Production Supervisor, HR Staff, Security Guard, System Administrator, Executive Management; HR/Payroll System; Turnstile Control System. Ghi kèm tên tiếng Việt trong bảng thuật ngữ.
- Không coi kiosk, database hoặc RabbitMQ là actor ngoài của hệ thống khi chúng nằm trong ranh giới đang mô hình hóa.
- Các ID NFR phải lấy từ TV3; chưa có mã thì ghi “Chờ TV3 cấp mã”, không tạo tham chiếu giả tới ID chưa tồn tại.
- `uc:UC-01` cho mục UC và `tab:UC-01` cho bảng; đúng một nơi định nghĩa mỗi label.
- Trạng thái tài liệu: Nháp / Chờ review / Đã thống nhất. Ngày duyệt để trống tới khi có xác nhận thực tế.
- Nhánh dự kiến: `report/tv2-t01-t03-usecase-template`, theo quy ước nhánh trong README. Không push thẳng main.

Các quy ước trên cần được ghi thành một tài liệu chung để người review có thể chấp nhận hoặc góp ý. Lập kế hoạch không thay thế việc nhóm thống nhất.

## 4. Nội dung mẫu UC mới

| Trường | Quy tắc điền |
|---|---|
| ID và tên | Tên là động từ + mục tiêu nghiệp vụ |
| Mục tiêu/mô tả | Kết quả actor muốn đạt, không mô tả thuật toán |
| Actor chính/phụ | Hiện trực tiếp trong bảng, không chỉ ở comment metadata |
| Trigger | Sự kiện bắt đầu, tách khỏi tiền điều kiện |
| Tiền điều kiện | Trạng thái phải có trước khi UC bắt đầu |
| Dependencies | UC liên quan hoặc tiền đề; phân biệt thứ tự trước/sau với include/extend |
| Luồng chính | Mỗi bước một hàng, rõ actor hay hệ thống thực hiện |
| Luồng thay thế | A1, A2… ghi nhánh tại bước nào và tiếp tục/kết thúc ở đâu |
| Ngoại lệ | E1, E2… gồm điều kiện lỗi, phản hồi, trạng thái giữ lại và điểm kết thúc/quay lại |
| Hậu điều kiện thành công | Kết quả/dữ liệu có thể kiểm chứng |
| Hậu điều kiện thất bại | Bảo đảm tối thiểu khi lỗi; không mặc định mọi thứ luôn rollback |
| FR, quy tắc và NFR liên quan | Tham chiếu đúng mã có thật, ghi nguồn đề/nhóm bổ sung |
| Điểm chưa chốt | ID câu hỏi mở, ảnh hưởng và người phối hợp, nếu có |

Không coi mọi ngoại lệ là quan hệ UML extend. Không sao chép HTTP status, tên bảng hoặc công thức HMAC vào luồng nghiệp vụ khi không cần cho mục tiêu UC.

## 5. Các bước triển khai và đầu ra

### Bước 1 — Chuẩn bị nhánh và ghi nhận dữ liệu nền

- Kiểm tra lại diff và file đang thay đổi trước khi triển khai. Tại thời điểm lập kế hoạch đang ở `main`; workbook, checklist và thư mục tmp là untracked, không được stage toàn bộ bằng `git add .`.
- Tạo nhánh riêng theo mục 3 khi bắt đầu triển khai.
- Tạo `docs/tv2-conventions.md`: mã, actor, label, quy tắc viết UC và bảng vấn đề mở/trạng thái.
- Cập nhật thông tin TV5 = Lê Đức Tâm trong checklist cá nhân; không tự đánh dấu đã review/chốt với Tâm.
- Chuẩn bị bảng tên/vai trò và nội dung cập nhật README, bảng thành viên để TV1 đồng bộ. Có thể chuẩn bị đề xuất trong tài liệu/PR, không tự nhận phần biên tập của TV1 đã hoàn thành.

Nghiệm thu: nguồn phân công có thể truy ra workbook, tên không còn suy đoán từ STT, quy ước và điểm mở tách biệt rõ.

### Bước 2 — Xây mẫu UC

- Thêm môi trường/lệnh bảng mới trong `report/config/macros.tex` theo mục 2.
- Thêm gói bảng cần thiết vào `report/main.tex`; giữ các macro cũ và phần còn lại của báo cáo hoạt động.
- Tạo `report/templates/usecase-template.tex` chứa mẫu sao chép để viết UC. File mẫu không được input vào báo cáo để tránh placeholder/label mẫu xuất hiện trong bản nộp.
- Thêm tiêu đề cột lặp lại khi bảng ngắt trang, caption và label duy nhất. Cho phép mỗi bước xuống dòng tự nhiên.

Nghiệm thu: mẫu thể hiện đủ trường mục 4, hỗ trợ bảng nhiều trang và không thay đổi định dạng ngoài phạm vi.

### Bước 3 — Chuyển UC-01 minh họa sang mẫu mới

- Tạo `report/sections/uc/UC-01.tex`, giữ tên “Hiển thị mã QR động” để tránh đổi ID không cần thiết.
- `report/sections/02-functional-requirements.tex` dùng `\input{sections/uc/UC-01}` thay lời gọi mẫu cũ.
- Ghi trạng thái Nháp/minh họa mẫu. Employee là actor chính; không mặc định actor phụ khi chưa có tương tác ngoài cần thiết.
- Trigger: nhân viên yêu cầu xem QR. Mô tả hệ thống kiểm tra điều kiện sử dụng và hiển thị QR/thông tin hiệu lực ở mức hành vi quan sát được.
- Tách nhánh phiên đăng nhập hết hạn, tài khoản không được phép và không thể cung cấp mã; quy định rõ kết thúc hoặc thao tác lại.
- Hậu điều kiện thành công: mã được hiển thị theo chính sách đã xác định, chưa có giao dịch chấm công chỉ vì hiển thị QR.
- Hậu điều kiện thất bại: không thông báo đã cấp/hiển thị mã sử dụng được khi thao tác thất bại.
- Loại câu khẳng định “app vẫn sinh mã từ secret đã lưu” khỏi luồng đã chốt; liên kết OQ-01 cho hành vi khi mất mạng. Không gán việc chống replay tại cổng cho UC chỉ hiển thị mã.
- Các chính sách QR chưa được thống nhất được đánh dấu điểm mở, không bịa lời giải hoặc ngày duyệt.

Nghiệm thu: UC minh họa chứng minh cách sử dụng mẫu, ngoại lệ tham chiếu đúng bước; không biến lựa chọn kỹ thuật chưa chốt thành yêu cầu đã duyệt.

### Bước 4 — Hướng dẫn sử dụng và đồng bộ checklist

- Hoàn thiện `docs/tv2-conventions.md` với một ví dụ đánh số nhánh, cách điền hậu điều kiện và phân biệt FR/UC/user story.
- Bổ sung hướng dẫn vị trí mẫu, cách tạo file UC và cách input vào mục 2.
- Cập nhật `docs/tasks-tran-dang-khoa.md`: liên kết kế hoạch, người review và tình trạng từng đầu ra có bằng chứng.
- Chuẩn bị đề xuất cập nhật sheet `Mẫu & Quy ước` (trigger, hậu điều kiện thất bại) và sheet `Giả định` (nội dung quyết định sau review). Không tự đánh dấu workbook là đã được cả nhóm đồng ý.

Nghiệm thu: người khác dùng tài liệu để tạo UC mới mà không phải đoán vị trí file, mã, actor hoặc cách biểu diễn nhánh.

### Bước 5 — Kiểm tra báo cáo

- Dùng build nhiều file của repo với `latexmk` trong `report/`; đã tìm thấy `latexmk.exe` và `pdflatex.exe` trên máy, nhưng chưa xác nhận toàn bộ package/build hoạt động.
- Kiểm tra một UC ngắn và một bản thử nhiều bước/ngoại lệ dài để xác nhận ngắt trang. Bản thử để trong thư mục tạm, không input vào báo cáo cuối.
- Kiểm tra không có lỗi compile, label trùng hoặc reference mới bị thiếu; phân biệt các placeholder sẵn có ở phần chưa làm của nhóm.
- Mở PDF xem chữ tiếng Việt, độ rộng cột, dòng/caption, header trang tiếp theo, bước/ngoại lệ không tràn lề. Nếu thiếu package hoặc build bị chặn, báo rõ, không đánh dấu đã kiểm tra PDF.
- Kiểm tra source UC cũ không còn tồn tại song song gây trùng ID, template không bị đưa vào mục lục và tài liệu hướng dẫn khớp macro thực tế.

Nghiệm thu: mẫu UC ngắn và dài đọc được, không có lỗi mới do thay đổi; có bản PDF để người review đánh giá.

### Bước 6 — Review và hoàn tất

- Tạo diff/PR rõ phạm vi, liệt kê thay đổi macro dùng chung, mẫu, UC minh họa và kết quả build.
- Review chéo với TV5 Lê Đức Tâm; phần quyền/bảo mật cần ý kiến TV3, phần tên/vai trò và quy ước chung phối hợp TV1.
- Chỉ chuyển T03 thành Xong sau khi mẫu được thống nhất theo quy trình nhóm. Có thể hoàn thành kỹ thuật ở trạng thái Chờ review trước đó.
- T01 chỉ hoàn tất khi nhóm thực sự thống nhất giả định/quy ước; việc đã đọc workbook không chứng minh đã họp hoặc được mọi người đồng ý.

## 6. Thứ tự và ranh giới công việc

Thực hiện ngay được: tài liệu quy ước ở trạng thái đề xuất, khung UC, macro, ví dụ trung lập với kỹ thuật, kiểm tra compile/layout.

Cần kết quả thảo luận để chốt: sinh/xác minh QR, phạm vi dùng một lần/offline, quyền chưa được xác định, xác nhận chấm công, và việc nhóm chấp nhận mẫu.

Phạm vi đợt này không bao gồm danh mục FR/UC hoàn chỉnh, use case diagram, toàn bộ đặc tả 5 nhóm, toàn bộ user stories, code M2 hoặc tự thay đổi các quyết định kiến trúc của TV3/TV5/TV6. Các phần đó thuộc T08 trở đi.

Đầu ra cuối dự kiến: quy ước và danh sách điểm mở; mẫu UC tái sử dụng; một UC-01 minh họa; báo cáo build được; checklist cập nhật theo bằng chứng; nội dung sẵn sàng cho TV1/TV3/TV5 review.
