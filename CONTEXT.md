# CONTEXT — đọc trước khi làm tiếp

File này để bất kỳ ai (thành viên mới vào, hoặc trợ lý AI ở phiên làm việc mới) nắm được dự án đang ở đâu mà không phải hỏi lại. README là tài liệu giới thiệu; file này là **trạng thái làm việc**. Cập nhật mục [Trạng thái hiện tại](#trạng-thái-hiện-tại) mỗi khi qua một mốc.

Cập nhật lần cuối: 24/10/2026 (TV1, hoàn thiện bản PDF M1 tại nhánh `codex/tv1-final-report`).

## Dự án trong 5 dòng

- Môn **Kiến trúc phần mềm** HK261, ĐH Bách Khoa TP.HCM — GVHD Lê Đình Thuận. Nhóm 6 người.
- Đề: hệ thống **chấm công & kiểm soát ra vào bằng QR** cho Công ty CP Sản xuất TMC (Bình Dương ~800 NV, Long An ~600 NV). Đề gốc: [`docs/requirements/SA_CC_hk261_Assignment_M1.pdf`](docs/requirements/SA_CC_hk261_Assignment_M1.pdf).
- **M1** = chỉ báo cáo (yêu cầu + kiến trúc). Nộp PDF lên LMS, hạn 12:00 AM CN 25/10/2026 → **nhóm nộp trước 22:00 T7 24/10**.
- **M2** = hiện thực + kiểm thử, đề chưa công bố. Khung code ở `code/`.
- Báo cáo viết bằng **LaTeX trong repo này** (`report/`), build bằng `latexmk`. Không dùng Google Docs / Word cho báo cáo.

## Nguồn sự thật — cái gì nằm ở đâu

| Cần biết | Xem ở |
|---|---|
| Task, người làm, hạn, trạng thái, timeline, checklist mốc | [Google Sheets — TMC M1 Kế hoạch nhóm](https://docs.google.com/spreadsheets/d/1ae-Mp0f8V1_gIDsziMolFrdX_mhFdn3cHwIvmvrW9Vc/edit) (tab Tasks, Timeline, Checklist) |
| Khung mục lục + số trang ước lượng mỗi mục | Sheet, tab **Mục lục BC** — đã ánh xạ 1-1 sang `report/sections/*.tex` (bảng dưới) |
| Giả định thiết kế đã chốt + điểm reviewer yêu cầu sửa | Sheet, tab **Giả định** (cột "Điểm cần sửa hoặc bổ sung") · tóm tắt ở README |
| Mẫu ADR, mẫu use case, quy ước viết | Sheet, tab **Mẫu & Quy ước** · macro trong `report/config/macros.tex` · mẫu UC ở `report/templates/usecase-template.tex` |
| Quy ước Git, build, viết báo cáo | [`README.md`](README.md) |
| Danh sách sơ đồ, tên file, label | [`report/diagrams/README.md`](report/diagrams/README.md) |

## Nhóm

| Mã | Họ tên | MSSV | Phụ trách | Review cho |
|---|---|---|---|---|
| TV1 | Nguyễn Công Thành | 2313119 | Bối cảnh, Design Principles, phụ lục, **ghép & biên tập**, nộp LMS | TV6 |
| TV2 | Trần Đăng Khoa | 2211648 | Functional Requirements, truy vết UC ↔ component | TV5 |
| TV3 | Đặng Đình Thiên Quân | 2312818 | NFR, Architecture Characteristics, fitness functions | TV4 |
| TV4 | Nguyễn Gia Khiêm | 2211572 | So sánh & chọn architecture style, ADR về style | TV3 |
| TV5 | Lê Đức Tâm | 2213016 | Logical architecture (container, component, sequence, ERD), giữ bảng tên component | TV2 |
| TV6 | Nguyễn Chí Duy Khang | 2311436 | Physical architecture, gom 8–10 ADR | TV1 |

## Mục lục báo cáo ↔ file

| Mục | Tiêu đề | File | Người viết | ~Trang | Task |
|---|---|---|---|---|---|
| — | Thành viên & phân công | `sections/00-members.tex` | TV1 | — | — |
| 1 | Bối cảnh (1.1 stakeholder & actor, 1.2 giả định & ràng buộc, 1.3 System Context) | `sections/01-context.tex` | TV1 | 5 | T05–T07 |
| 2 | Functional Requirements | `sections/02-functional-requirements.tex` (+ `sections/uc/UC-xx.tex`) | TV2 | 7 | T08, T09, T17 |
| 3 | Non-Functional Requirements | `sections/03-non-functional-requirements.tex` | TV3 | 4 | T10, T11, T18 |
| 4 | Architecture Characteristics | `sections/04-architecture-characteristics.tex` | TV3 | 3 | T12, T29 |
| 5 | Architecture Styles | `sections/05-architecture-styles.tex` | TV4 | 6 | T13, T16 |
| 6 | Logical Architecture | `sections/06-logical-architecture.tex` | TV5 | 8 | T14, T20–T23 |
| 7 | Physical Architecture | `sections/07-physical-architecture.tex` | TV6 | 3 | T24, T25 |
| 8 | Architecture Decisions | `sections/08-architecture-decisions.tex` | TV6 (+TV4) | 5 | T26, T27 |
| 9 | Design Principles | `sections/09-design-principles.tex` | TV1 | 2 | T19 |
| 10 | Truy vết yêu cầu | `sections/10-traceability.tex` | TV2 + TV3 | 2 | T28, T29 |
| PL | Thuật ngữ, mẫu UC, mẫu ADR, phân công | `sections/appendix.tex` | TV1 (mẫu: TV2, TV6) | 2 | T06, T03, T04 |
| | | | **Tổng** | **47** | |

## Mốc

| Mốc | Ngày | Phải đạt |
|---|---|---|
| G0 | 09/10 | Đủ tên, chốt giả định, file báo cáo chung + thư mục sơ đồ, mẫu UC & ADR |
| G1 | 14/10 | Nháp Bối cảnh + System Context; chốt danh sách UC + use case diagram; chốt driving characteristics; lý thuyết các style |
| G2 | 17/10 | Chốt architecture style; đủ đặc tả UC; bảo mật QR + pháp lý; Design Principles; container diagram nháp |
| G3 | 21/10 | Đủ nháp mọi mục (component, sequence, ERD, deployment, ADR, truy vết, fitness functions); TV1 ghép bản nháp |
| G4 | 22–23/10 | Review chéo bằng comment → sửa → TV1 ghép bản cuối, đánh số hình/bảng |
| Nộp | 24/10 | Soát, xuất PDF, TV1 nộp LMS trước 22:00, gửi ảnh xác nhận vào nhóm |

## Giả định thiết kế đã chốt

**Đã chốt** theo cột "Quyết định" của tab Giả định (nhóm xác nhận lại 13/10/2026):

- QR động `employeeId + timestamp + HMAC`, đổi mỗi 30 s, lệch ±1 chu kỳ, mỗi mã dùng 1 lần. Không tích hợp SSO. QR tạm chỉ in tại điểm quét sau xác minh trực tiếp bởi HR/người phụ trách có quyền; không gửi QR qua email.
- Kiosk tự kiểm tra QR bằng secret lưu sẵn, không gọi server (để đạt ≤ 2 s).
- Offline giới hạn: kiosk vẫn mở cổng, lưu outbox, có mạng thì gửi; `eventId` để chống trùng. Không đồng bộ hai chiều.
- On-premise: mỗi nhà máy 1 edge server + 1 server trung tâm; 2 nhà máy nối VPN.
- HR: tự đẩy 00:30 ngày 1 hằng tháng có retry + API để HR tự lấy lại (hạn chót 12:00 ngày 1).
- Stack: Spring Boot, React, PostgreSQL, RabbitMQ, Docker Compose.
- Demo M2: 1 laptop, điện thoại cùng wifi hiện QR, webcam làm máy quét, mock Turnstile API & HR API. Báo cáo tách view demo khỏi deployment thật.
- Pháp lý: Nghị định 13/2023/NĐ-CP, Luật BVDLCN 2025 (TV3 kiểm tra lại văn bản; reviewer đề nghị bổ sung NĐ 356/2025/NĐ-CP).

**Đề xuất của TV2 không được chọn.** `docs/t01-decisions.md` (nhánh `report/tv2-t01-t03-usecase-template`, chưa merge) đề xuất chuyển việc kiểm tra QR lên edge, offline chỉ khi mất WAN 30 phút, v.v. Nhóm giữ phương án kiosk tự kiểm tra như trên. Khi viết mục 3, 6, 7, 8 không dùng các đề xuất đó làm giả định.

Cột "Điểm cần sửa hoặc bổ sung" của tab Giả định là góp ý reviewer, **chưa áp dụng vào quyết định**. Các điểm này vẫn cần được trả lời trong báo cáo (rủi ro, đánh đổi trong ADR), nhất là:

- Kiosk giữ secret: rủi ro lộ khóa khi mất thiết bị.
- "Mỗi mã dùng 1 lần" khi mỗi kiosk tự kiểm tra: cùng một mã có thể bị quét ở hai kiosk trong cửa sổ hiệu lực (30 s ± 1 chu kỳ).
- Offline: phân biệt mất WAN với mất LAN/edge/cổng.
- Gửi HR: kỳ dữ liệu, xác nhận nhận đủ, chống gửi trùng, cảnh báo.

## Trạng thái hiện tại

- Đã cập nhật nền `main` đến `5890452` (PR #35), giữ phần dọn nội dung quy trình nhóm khỏi bản nộp. Ghi chú cũ chờ TV3 không còn áp dụng.
- TV1 đã xác nhận nhóm chọn Service-based Architecture và ghi 100% hoàn thành cho cả sáu thành viên. Mục 5, ADR-01 và bảng thành viên đã cập nhật theo xác nhận này.
- T30: đã ghép đủ các phần, 21 đặc tả UC, 10 ADR và toàn bộ hình được chèn trong báo cáo.
- T31/T32 (phần TV1): đã rà mục 7 và 8 của TV6; đối chiếu QR cục bộ, outbox, timeout cổng, RabbitMQ, HR batch, RBAC và deployment. Góp ý và cách xử lý ghi ở `docs/tv1-final-review.md`. Không đại diện xác nhận review của các cặp khác.
- T33: đã biên tập bản cuối, đối chiếu tên component trong bảng truy vết với sơ đồ C4 L3, sửa label, cập nhật phân công và tắt cờ TODO. Nguồn còn ở nhánh làm việc; chưa merge lên `main`.
- T34 (phần TV1): build PDF bằng `report/build.ps1`; các file trung gian nằm trong `report/build/` và không commit. Kết quả kiểm tra được ghi trong hồ sơ review.
- T35: người dùng tự nộp LMS; đã yêu cầu trợ lý chỉ hoàn tất đến PDF. Không có bằng chứng nộp bài hoặc gửi ảnh xác nhận.
- Trạng thái trong file Excel tải xuống là ảnh chụp cũ; chưa cập nhật file đó hoặc Google Sheets.

## Cách làm việc (tóm tắt)

- Không push thẳng `main`. Nhánh `<loại>/<mã-tv>-<nội-dung>` → PR → người review chéo approve → merge.
- Mỗi người chỉ sửa file section của mình; góp ý phần người khác bằng comment PR.
- Việc chưa xong đánh `\todo{...}`; hình chưa vẽ dùng `\placeholderfig`; trước khi nộp đổi `\showtodosfalse` và build sạch.
- Build: `cd report && latexmk` → `report/build/main.pdf` (cần MiKTeX/TeX Live có `vntex`).
- Đổi trạng thái task trong sheet ngay khi xong, trước buổi họp mốc.

## Điều chỉnh phạm vi do TV1 chốt ngày 24/10/2026

- Loại bỏ chức năng điều chỉnh chấm công; bỏ FR-4.3 và US-05, không đánh lại mã các mục còn lại. UC-32 chỉ còn file ghi chú lịch sử, không được input vào báo cáo.
- UC-31/UC-35 chỉ kiểm tra, đối chiếu và giải thích; không nhập bù, sửa giờ hoặc duyệt điều chỉnh. Sự kiện trong outbox phải đồng bộ tự động; quên quét không được tự tính đủ công.
- Không SSO. UC-02 chỉ cấp/in và bàn giao QR tạm ngay tại điểm quét sau khi nhân viên khai báo đủ thông tin và được người có quyền xác minh trực tiếp.
- Đã gỡ mô hình/component/bảng ADJUSTMENT cùng các liên kết và export lại sơ đồ. Không tự đánh dấu review của các thành viên khác đã hoàn tất.
- Đã build sạch lại theo yêu cầu TV1 và cập nhật `report/main.pdf`: 150 trang, gồm bìa không đánh số và 149 trang nội dung; mục lục và chân trang đã khớp. Giữ tab UC-32 đang mở.

Kiểm tra bản nộp: ba lượt pdfLaTeX và BibTeX hoàn tất tại `report/build/submission-verified-20261024`; không có tham chiếu chưa xác định, label trùng hoặc overfull box. Script build ưu tiên file phụ trợ trong thư mục đích để tránh đọc mục lục cũ ở thư mục nguồn. Trình biên dịch trong editor báo lỗi môi trường `Unable to find standard directories for platform`.
