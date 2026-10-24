# CONTEXT — đọc trước khi làm tiếp

File này để bất kỳ ai (thành viên mới vào, hoặc trợ lý AI ở phiên làm việc mới) nắm được dự án đang ở đâu mà không phải hỏi lại. README là tài liệu giới thiệu; file này là **trạng thái làm việc**. Cập nhật mục [Trạng thái hiện tại](#trạng-thái-hiện-tại) mỗi khi qua một mốc.

Cập nhật lần cuối: 24/10/2026 (TV1, T33 đang làm).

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

- QR động `employeeId + timestamp + HMAC`, đổi mỗi 30 s, lệch ±1 chu kỳ, mỗi mã dùng 1 lần. Email chỉ gửi QR tạm do HR cấp.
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

| Hạng mục | Trạng thái |
|---|---|
| T01 kickoff | Xong |
| T02 khung báo cáo + thư mục sơ đồ | Khung LaTeX đủ mục theo Mục lục BC, có header ghi người viết/task/số trang; `report/diagrams/` có bảng sơ đồ dự kiến — PR của TV1 |
| T03 mẫu UC | Đã merge (PR #1): môi trường `usecasespec`, `templates/usecase-template.tex`, ví dụ `sections/uc/UC-01.tex`. Phần giải thích mẫu ở Phụ lục còn `\todo` |
| T04 mẫu ADR | Có môi trường `adr` + ví dụ ADR-01 trong mục 8; TV6 cần chốt trường và viết vào Phụ lục |
| Nhánh TV2 sau merge | 2 commit chưa merge (docs T01–T03 + **file .xlsx kế hoạch bị commit vào repo**) — cần PR riêng, bỏ file .xlsx |
| T10 NFR | Xong |
| T05 mục tiêu, phạm vi, stakeholder, actor | Nháp xong trong `01-context.tex` (1.2–1.4): 5 mục tiêu MT1–MT5, phạm vi trong/ngoài, bảng stakeholder, bảng 6 actor — PR của TV1, chờ TV6 review. Bảng actor bám quy tắc quyền trong `docs/t01-decisions.md` mục 3 |
| T06 giả định, ràng buộc, thuật ngữ | Nháp xong: mục 1.6 (`01-context.tex`) có bảng GT-01–GT-08, RB-01–RB-09 và rủi ro đã biết; Phụ lục A thuật ngữ (`appendix.tex`). Mục khác dẫn chiếu giả định bằng mã GT-xx / RB-xx. PR của TV1, chờ TV6 review |
| T07 System Context | Nháp xong: mục 1.5 bảng 3 hệ thống ngoài (Turnstile, HR/Payroll, máy chủ email cho QR tạm), mục 1.7 sơ đồ C4 L1 `diagrams/src/01-system-context.puml` (PlantUML + C4 stdlib, `!pragma layout smetana`, không cần Graphviz) — PR của TV1, chờ TV6 review |
| T19 Design Principles | Nháp xong mục 9: bảng SOLID, security by design, fail-safe và idempotency, nguyên tắc khác; mỗi ý dẫn chiếu GT/RB/BR/UC. Tên interface (`TurnstileGateway`, `PayrollGateway`, `CredentialPolicy`) là minh họa, cần khớp bảng tên của TV5 khi có — PR của TV1, chờ TV6 review |
| Sửa build mục 8 | PR #29: upload qua web (PR #28) làm hỏng định dạng ADR-03, ADR-05; đã khôi phục từ `07b0691`, giữ ADR-01 của TV4. Không upload file qua web GitHub nữa |
| T33 bản cuối | Đã điền bảng thành viên (trừ cột % HT), soát lỗi dàn trang. Còn: TV3 viết mục 10.2, rồi mới đổi `\showtodosfalse` và build sạch |

## Cách làm việc (tóm tắt)

- Không push thẳng `main`. Nhánh `<loại>/<mã-tv>-<nội-dung>` → PR → người review chéo approve → merge.
- Mỗi người chỉ sửa file section của mình; góp ý phần người khác bằng comment PR.
- Việc chưa xong đánh `\todo{...}`; hình chưa vẽ dùng `\placeholderfig`; trước khi nộp đổi `\showtodosfalse` và build sạch.
- Build: `cd report && latexmk` → `report/build/main.pdf` (cần MiKTeX/TeX Live có `vntex`).
- Đổi trạng thái task trong sheet ngay khi xong, trước buổi họp mốc.
