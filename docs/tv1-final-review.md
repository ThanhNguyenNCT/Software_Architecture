# TV1 — Soát tích hợp và xuất PDF M1

> Bản nộp đã build lại theo chốt của TV1: bỏ UC-32, không tích hợp SSO,
> chỉ in QR tạm tại điểm quét sau khai báo và xác minh trực tiếp.
> `report/main.pdf` hiện có 150 trang và 21 UC.

Ngày: 24/10/2026. Người phụ trách: Nguyễn Công Thành (TV1).
Nguồn đầu vào: `main` tại `5890452` (PR #35) và file kế hoạch nhóm do người dùng cung cấp.
Phạm vi cuối cùng: hoàn tất báo cáo và xuất PDF; người dùng tự nộp LMS.

## Trạng thái task của TV1

| Task | Kết quả |
|---|---|
| T02, T05, T06, T07, T19 | Đã có trong bản tích hợp; đã soát lại liên kết và thuật ngữ liên quan. |
| T30 | Đã ghép đủ mục 1–10, phụ lục, 21 đặc tả UC, 10 ADR và 12 sơ đồ. |
| T31 — phần TV1 | Đã review mục 7 và mục 8 của TV6, đối chiếu với bối cảnh, UC và kiến trúc logic. Nhận xét ghi bên dưới. |
| T32 — phần TV1 | Đã xử lý các lỗi biên tập và nhất quán nêu trong lần review này. |
| T33 | Đã cập nhật bảng thành viên, quyết định style, truy vết, mục lục và tham chiếu; tắt cờ TODO. |
| T34 — phần TV1 | Đã build PDF, kiểm tra tham chiếu, độ phủ UC/ADR, phép tính ma trận và dàn trang. |
| T35 | Người dùng tự thực hiện; không ghi nhận là đã nộp LMS. |

Tỷ lệ 100% của cả sáu thành viên và việc chấp nhận Service-based Architecture
được Nguyễn Công Thành xác nhận trong phiên làm việc. Đây là xác nhận cho
bảng thành viên; không dùng tỷ lệ này để suy ra đã nộp LMS hoặc giả lập
chữ ký review của các thành viên khác.

## Nhận xét review TV6 và cách xử lý

| Nhận xét | Đối chiếu / cách xử lý |
|---|---|
| ADR-01 và mục 5 còn ghi style ở trạng thái đề xuất. | Cập nhật thành lựa chọn đã chấp nhận theo xác nhận của TV1; giữ kiểm chứng chất lượng cho M2. |
| ADR-05 nói không ghi sự kiện khi cổng lỗi, trong khi ADR-04 và UC-20 E6 giữ sự kiện đã ghi. | Làm rõ: giữ bản ghi lỗi trong outbox để giám sát, không tính thành lượt chấm công thành công. |
| Phải phân biệt mất WAN, mất LAN/edge và lỗi cổng. | Mục 7 và ADR-03–ADR-07 đã tách các tình huống; luồng QR và lệnh cổng nằm tại kiosk/LAN. |
| Phải lưu bền trước khi xác nhận và chống trùng khi retry. | ADR-05/ADR-07 quy định outbox, giao dịch PostgreSQL, publisher confirm, consumer ack sau commit và `eventId`. |
| HR batch phải rõ kỳ, xác nhận, retry và hạn đối soát. | ADR-08 có kỳ tháng theo giờ Việt Nam, `batchId`, checksum, xác nhận, retry, cảnh báo và lô bổ sung. |
| Triển khai thật và demo phải được tách riêng. | Mục 7 có hai view và bảng so sánh; giữ giới hạn kết quả hiệu năng demo. |
| QR cục bộ không chặn được phát lại tức thời giữa hai kiosk độc lập. | Giữ đánh đổi đã ghi ở ADR-03; bảng truy vết nói rõ chỉ đối soát/cảnh báo sau khi nhận sự kiện. |
| Interface tích hợp HR trong mục 9 khác tên ở ADR-08. | Dùng `HrPayrollClient` tại ví dụ Dependency Inversion, liên kết với HR API adapter. |

## Biên tập bản tích hợp

- Sửa label mục ADR trong mục 10.2 và lỗi dùng `\href` thiếu đối số ở mục 4.
- Bảng truy vết dùng đúng tên component trong nguồn `06-component.drawio`,
  thay các tên container cũ; mỗi UC vẫn có một thành phần chính.
- Sửa diễn đạt của mục 9: payload QR chứa mã nhân viên vẫn cần được bảo vệ;
  HMAC không mã hóa payload.
- Điều chỉnh khoảng cột và cách ngắt dòng để bảng không tràn lề; giữ nội dung,
  cỡ chữ chính và các sơ đồ gốc.
- Đặt hai sơ đồ C4 L2/L3 rất rộng trên trang ngang riêng, giữ nguyên nguồn
  ảnh, số hình và label để có thể đọc tên thành phần rõ hơn.
- Đổi nhãn chờ phê duyệt style trong hai nguồn draw.io thành ADR-01 đã
  chấp nhận, rồi export lại PNG bằng draw.io; giữ nguyên bố cục và quan hệ.
- Thêm `report/build.ps1` để build trên Windows bằng pdfLaTeX/BibTeX khi không có Perl.

## Kiểm tra bản xuất

Lệnh: `./report/build.ps1 -OutputDirectory build/submission-verified-20261024`.

- Bản PDF cuối có 150 trang, gồm hai trang ngang cho sơ đồ C4 L2/L3.
- Ba lượt pdfLaTeX và một lượt BibTeX hoàn tất; không còn tham chiếu/citation
  chưa xác định, label trùng hoặc yêu cầu chạy lại để ổn định tham chiếu.
- Không còn overfull box; không có `??`, TODO hoặc hình giữ chỗ trong PDF.
- Đủ 21/21 UC trong bảng truy vết; đủ ADR-01–ADR-10; đủ 6 ô hoàn thành 100%.
- Tính độc lập ma trận: Layered 63; Modular Monolith 76; Service-based 80;
  Microservices 71; Event-driven 72; Space-based 71, khớp với báo cáo.
- MiKTeX hiện tại vẫn phát thông báo `ignored error: Infinite glue shrinkage`
  khi chia một số bảng dài. Lệnh biên dịch trả mã 0; không tắt hay che thông báo
  trong log. Bản xuất được kiểm tra bằng ảnh render, không chỉ dựa vào mã trả về.

Giữ phần dọn nội dung quy trình nhóm từ main: không đưa trạng thái hay câu hỏi
review nội bộ vào bản nộp. Không xác nhận thay các cặp review TV2↔TV5, TV3↔TV4. Các câu hỏi về
API thật, thời hạn lưu dữ liệu và kiểm chứng hiệu năng vẫn là đầu vào triển khai
M2 hoặc xác nhận với TMC, không phải kết quả kiểm thử đã thực hiện ở M1.

## Build sạch ngày 24/10/2026

- Sửa `build.ps1` để ưu tiên `TEXINPUTS` tại thư mục build, tránh lấy nhầm mục lục cũ cạnh `main.tex`; khôi phục biến môi trường sau khi chạy.
- Đã kiểm tra mục lục không còn UC-32; PDF không còn FR-4.3, ADJUSTMENT, luồng gửi QR tạm qua email hoặc câu hỏi review.
- 150 trang vật lý: bìa không đánh số, chân trang từ `Trang 1/149` đến `Trang 149/149` khớp.
- Thư mục build và bản PDF cũ dự phòng nằm trong `report/build/`, không commit. PDF đã kiểm tra được chép vào `report/main.pdf`.
