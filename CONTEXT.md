# CONTEXT — đọc trước khi làm tiếp

File này để bất kỳ ai (thành viên mới vào, hoặc trợ lý AI ở phiên làm việc mới) nắm được dự án đang ở đâu mà không phải hỏi lại. README là tài liệu giới thiệu; file này là **trạng thái làm việc**. Cập nhật mục [Trạng thái hiện tại](#trạng-thái-hiện-tại) mỗi khi qua một mốc.

Cập nhật lần cuối: 17/11/2026 (TV1, trạng thái sau các PR merge 13–17/11, việc còn chặn, quy ước `Closes`/`Refs`).

## Dự án trong 5 dòng

- Môn **Kiến trúc phần mềm** HK261, ĐH Bách Khoa TP.HCM — GVHD Lê Đình Thuận. Nhóm 6 người.
- Đề: hệ thống **chấm công & kiểm soát ra vào bằng QR** cho Công ty CP Sản xuất TMC (Bình Dương ~800 NV, Long An ~600 NV). Đề gốc: [M1](docs/requirements/SA_CC_hk261_Assignment_M1.pdf), [M2](docs/requirements/SA_CC_hk261_Assignment_M2.pdf).
- **M1** = chỉ báo cáo (yêu cầu + kiến trúc). Đã nộp 24/10/2026.
- **M2** = hoàn thiện thiết kế + hiện thực ≥ 1 module + kiểm thử. Hạn **01/12/2026** (giờ chưa rõ) → **nhóm nộp trước 22:00 30/11**. Nộp báo cáo PDF **kèm link GitHub**. Code ở `code/`.
- Báo cáo viết bằng **LaTeX trong repo này** (`report/`), build bằng `latexmk`. Không dùng Google Docs / Word cho báo cáo.

## Nguồn sự thật — cái gì nằm ở đâu

| Cần biết | Xem ở |
|---|---|
| Task, người làm, hạn, trạng thái, timeline, checklist mốc | [Google Sheets — TMC Kế hoạch nhóm](https://docs.google.com/spreadsheets/d/1ae-Mp0f8V1_gIDsziMolFrdX_mhFdn3cHwIvmvrW9Vc/edit). M1: tab Tasks, Timeline, Checklist (giữ nguyên, không sửa). M2: tab `M2 Tổng quan`, `M2 Tasks`, `M2 Timeline`, `M2 Checklist` |
| Yêu cầu đề M2 ↔ chỗ trong báo cáo ↔ task xử lý | Sheet, tab **M2 Đối chiếu đề** |
| Giả định thay đổi ở M2 | Sheet, tab **M2 Giả định** |
| Khung mục lục + số trang ước lượng mỗi mục | Sheet, tab **Mục lục BC** — đã ánh xạ 1-1 sang `report/sections/*.tex` (bảng dưới) |
| Giả định thiết kế đã chốt + điểm reviewer yêu cầu sửa | Sheet, tab **Giả định** (cột "Điểm cần sửa hoặc bổ sung") · tóm tắt ở README |
| Mẫu ADR, mẫu use case, quy ước viết | Sheet, tab **Mẫu & Quy ước** · macro trong `report/config/macros.tex` · mẫu UC ở `report/templates/usecase-template.tex` |
| Quy ước Git, build, viết báo cáo | [`README.md`](README.md) |
| Danh sách sơ đồ, tên file, label | [`report/diagrams/README.md`](report/diagrams/README.md) |
| Task M2 theo vai code, người làm, mô tả chi tiết | GitHub Issues #38–#71 (nhãn `BE`, `FE`, `DEVOPS`, `QA`, `tv1`…`tv6`) · [GitHub Project](https://github.com/users/ThanhNguyenNCT/projects/1) |
| Công nghệ, kiến trúc code và lý do không chọn phương án khác | [`docs/design/tech-stack.md`](docs/design/tech-stack.md) |
| Hợp đồng API, định dạng QR v1, bộ test vector | [`docs/api/`](docs/api/) (T39) |
| Theme, mockup 3 thiết bị, các phương án UI đã cân nhắc | [`docs/design/tokens.css`](docs/design/tokens.css), [`mockup-m2.html`](docs/design/mockup-m2.html), [`ui-options.html`](docs/design/ui-options.html) |
| Cách chạy backend, package, test kiến trúc | [`code/backend/README.md`](code/backend/README.md) (T40) |

## Nhóm

| Mã | Họ tên | MSSV | GitHub | Phụ trách báo cáo (M1, M2 sửa tiếp) | Vai code M2 | Review cho |
|---|---|---|---|---|---|---|
| TV1 | Nguyễn Công Thành | 2313119 | `ThanhNguyenNCT` | Bối cảnh, Design Principles, phụ lục, **ghép & biên tập**, nộp LMS | BE + QA | TV6 |
| TV2 | Trần Đăng Khoa | 2211648 | `khoaphunsonac` | Functional Requirements, truy vết UC ↔ component | FE | TV5 |
| TV3 | Đặng Đình Thiên Quân | 2312818 | `QuanDang-GB` | NFR, Architecture Characteristics, fitness functions | FE | TV4 |
| TV4 | Nguyễn Gia Khiêm | 2211572 | `xuanthu-git` | So sánh & chọn architecture style, ADR về style | FE | TV3 |
| TV5 | Lê Đức Tâm | 2213016 | `fokert` | Logical architecture (container, component, sequence, ERD), giữ bảng tên component | BE | TV2 |
| TV6 | Nguyễn Chí Duy Khang | 2311436 | `davidnguyen1802` | Physical architecture, gom 8–10 ADR | BE + DevOps | TV1 |

Task code M2 (chốt 11/11/2026, chi tiết trong từng issue):

| Người | Task code | Mục báo cáo mới |
|---|---|---|
| TV1 | T39 hợp đồng API, T40 khung backend, T43 backend `attendance`, T46 compose/proxy/mkcert, T47 test, T48 mất kết nối, T49 bảo mật QR | T62 Hiện thực và kiểm thử |
| TV6 | T41 phần turnstile-mock, T50 đo tải k6, phần Docker/CI của T40 | T57 Issue 1 mất kết nối |
| TV5 | T42 backend `qr` | T58 Issue 2 lộ QR, T59 Module view |
| TV2, TV3 | T44 kiosk PWA | — |
| TV4 | T41 khung kiosk và web-portal, T45 web-portal | — |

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
| 11 | Các view kiến trúc (Module, C&C, Allocation) — mới M2 | `sections/11-architecture-views.tex` | TV5 (work assignment: TV1) | 3 | T59, T63 |
| 12 | Issue 1: Mất kết nối khi đang xử lý giao dịch — mới M2 | `sections/12-issue-connection-loss.tex` | TV6 | 3 | T57 (bằng chứng T48) |
| 13 | Issue 2: Mã QR tĩnh bị lộ — mới M2 | `sections/13-issue-qr-leak.tex` | TV5 | 3 | T58 (bằng chứng T49) |
| 14 | Hiện thực và kiểm thử — mới M2 | `sections/14-implementation-testing.tex` | TV1 | 4 | T62 |
| 9.x | Reflection về SOLID — mới M2 (trong Mục 9) | `sections/09-design-principles.tex` | TV1 | 1 | T61 |
| PL | Thuật ngữ, mẫu UC, mẫu ADR, phân công; hướng dẫn chạy demo (M2) | `sections/appendix.tex` | TV1 (mẫu: TV2, TV6) | 2 | T06, T03, T04, T63 |
| | | | **Tổng** | **61** | |

Mục mới ở M2 đặt sau Mục 10 để số các mục cũ không đổi. Khung đã có `\todo` ghi việc cần làm; `\showtodostrue` đang bật trong `report/config/macros.tex`, đổi lại `\showtodosfalse` trước khi nộp.

## Mốc M2

| Mốc | Ngày | Phải đạt |
|---|---|---|
| G5 | 08/11 | Họp kickoff (T36): chốt người làm các task "Chờ chốt" (đã chốt 11/11), demo edge→trung tâm có chạy không, phần nào chỉ mô tả không code |
| G6 | 11/11 | Hợp đồng API & định dạng QR; khung backend, kiosk, web-portal, turnstile-mock; CI |
| G7 | 19/11 | Module ghi nhận sự kiện chấm công chạy end-to-end bằng Docker Compose từ clone mới |
| G8 | 22/11 | Unit/integration test, kiểm thử mất kết nối, kiểm thử bảo mật QR, đo tải 800 lượt/30 phút |
| G9 | 24/11 | Đủ nháp báo cáo M2: mục Issue 1, Issue 2, module/C&C/allocation view, SOLID theo code, Reflection, Hiện thực & kiểm thử, link GitHub |
| G10 | 27/11 | Review chéo xong, hết comment mở |
| Nộp | 30/11 | TV1 nộp PDF + link GitHub trước 22:00 |

## Mốc M1 (đã xong)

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

- QR động gồm `employeeId`, chu kỳ thời gian, `keyVersion`, đổi mỗi 30 s, lệch ±1 chu kỳ, mỗi mã dùng 1 lần. **M2 (TV1 chốt 06/11/2026): server ký bằng Ed25519 thay cho HMAC; kiosk chỉ giữ public key.** Kèm theo: edge kiểm tra mã đã dùng giữa các kiosk khi LAN còn hoạt động. Không tích hợp SSO. QR tạm chỉ in tại điểm quét sau xác minh trực tiếp bởi HR/người phụ trách có quyền; không gửi QR qua email.
- Kiosk tự kiểm tra QR bằng public key lưu sẵn, không gọi server (để đạt ≤ 2 s).
- Mất kết nối: kiosk vẫn mở cổng, lưu outbox trước khi mở, có mạng thì gửi; `eventId` để chống trùng. Không đồng bộ hai chiều. **Đề M2 bắt buộc xử lý vấn đề này** — không còn ghi "đề không bắt buộc".
- On-premise: mỗi nhà máy 1 edge server + 1 server trung tâm; 2 nhà máy nối VPN.
- HR: tự đẩy 00:30 ngày 1 hằng tháng có retry + API để HR tự lấy lại (hạn chót 12:00 ngày 1).
- Stack: Spring Boot, React, PostgreSQL, RabbitMQ, Docker Compose. **M2 (chốt 10/11):** Java 21, Spring Boot 4.1, React 19 + Vite, Tailwind v4 + shadcn/ui; chi tiết và lý do ở `docs/design/tech-stack.md`.
- Kiến trúc code M2: một codebase backend, hai profile `core` và `edge`; demo chạy cả hai trong một container (đúng Mục 7). Edge không đọc bảng của core: edge → core gửi sự kiện chấm công qua outbox + RabbitMQ (ADR-07), core → edge gửi ảnh chụp cấu hình (public key, kiosk, nhân viên bị thu hồi) cũng qua RabbitMQ (module `edgesync`).
- Demo M2 (chốt 09/11): 1 laptop + 2 điện thoại cùng Wi-Fi. Điện thoại A mở web-portal hiện QR; **điện thoại B là kiosk (PWA, quét bằng camera điện thoại)**, chạy HTTPS trong LAN bằng mkcert; laptop chạy backend, mock Turnstile/HR, trang cổng cánh kính 3D và bảng điều khiển demo. Không còn dùng webcam laptop làm máy quét. Demo mất kết nối chính bằng `docker compose stop backend`. Báo cáo tách view demo khỏi deployment thật.
- Pháp lý: Nghị định 13/2023/NĐ-CP, Luật BVDLCN 2025 (TV3 kiểm tra lại văn bản; reviewer đề nghị bổ sung NĐ 356/2025/NĐ-CP).

**Đề xuất của TV2 không được chọn.** `docs/t01-decisions.md` (nhánh `report/tv2-t01-t03-usecase-template`, chưa merge) đề xuất chuyển việc kiểm tra QR lên edge, offline chỉ khi mất WAN 30 phút, v.v. Nhóm giữ phương án kiosk tự kiểm tra như trên. Khi viết mục 3, 6, 7, 8 không dùng các đề xuất đó làm giả định.

Cột "Điểm cần sửa hoặc bổ sung" của tab Giả định là góp ý reviewer, **chưa áp dụng vào quyết định**. Các điểm này vẫn cần được trả lời trong báo cáo (rủi ro, đánh đổi trong ADR), nhất là:

- Kiosk giữ secret: rủi ro lộ khóa khi mất thiết bị. → M2 xử lý bằng Ed25519 (kiosk không giữ khóa ký).
- "Mỗi mã dùng 1 lần" khi mỗi kiosk tự kiểm tra: cùng một mã có thể bị quét ở hai kiosk trong cửa sổ hiệu lực (30 s ± 1 chu kỳ). → M2: edge kiểm tra mã đã dùng khi LAN còn; mất LAN thì phát hiện sau như cũ.
- Offline: phân biệt mất WAN với mất LAN/edge/cổng.
- Gửi HR: kỳ dữ liệu, xác nhận nhận đủ, chống gửi trùng, cảnh báo.

## Trạng thái hiện tại

**M2 — 17/11/2026**

- Đã merge 13–17/11: #91 + #94 (T44 runtime kiosk), #95 (T47 coverage kiosk), #96 (sửa tràn lề Mục 9, footer M2), #98 + #102 (T49 kiểm thử bảo mật QR, phần không cần T42), #99 (T48 kiểm thử mất kết nối, phần không cần T42), #100 (T46 compose + proxy HTTPS mkcert + seed + README), #101 (T63 bảng phân công M2, phụ lục chạy demo), #103 (script sheet chỉ ghi Xong khi PR có `Closes` hoặc issue đã đóng).
- Sau #103 đã chạy đồng bộ lại sheet: 7 dòng T42, T44, T46, T47, T48, T49, T63 về "Đang làm" (issue còn mở).
- T46 thuộc TV1: đã sửa issue #48 và `code/infra/AGENTS.md` (dòng ở khối 12/11 giữ làm lịch sử).
- Đang chặn:
  - T42 (TV5, #44) chưa có nhánh; chặn UC-01/UC-05, web-portal và demo đầu cuối.
  - T41 (TV4 + TV6, #43) trễ hạn từ 12/11; `code/web-portal/` và turnstile-mock chưa có.
  - PR #97 (kiosk camera) và #92 (Mục 2, 10.1) đang chờ sửa theo review.
- Chờ nhóm quyết:
  - Phát hiện F1 trong `docs/testing/t49-bao-mat-qr.md`: edge không so `scannedAt` với `qrTimeStep`. Nếu sửa thì đổi hợp đồng `docs/api/` trước.
  - Repo đang private nên link GitHub ở trang bìa chưa mở được khi chưa đăng nhập (T63).
- Quy ước PR từ nay: xong task thì ghi `Closes #n`; làm một phần thì ghi `Refs #n` và không ghi mã task khác trong tiêu đề.

**M2 — 12/11/2026**

- T36 kickoff đã xong (#38 đóng). T51 đã merge (PR #81).
- Chuyển T43 (backend `attendance`) và T46 (compose, seed, README demo) từ TV6 sang TV1 để giảm tải TV6 và gỡ nghẽn cho T47–T49, T60, T62. TV6 giữ T41 (cùng TV4), T50, T56, T57.
- Sheet: cột Người làm chỉ nhận 1 người; task 2 người (T40, T41, T44) ghi người còn lại ở cột Ghi chú ("Cùng TVx"), do script đồng bộ tự ghi.

**M2 — 11/11/2026**

- Đã chốt vai code (bảng [Nhóm](#nhóm)); mọi task đã có người làm, không còn "Chờ chốt". Mô tả issue T41–T62 đã sửa theo các lựa chọn 09–11/11 (điện thoại thay webcam, mkcert, k6, `edgesync`). Tên task trong sheet chưa tự đổi theo: TV1 sửa tay T41, T44, T50.
- Đã merge vào `main`: T38 khung mục mới (PR #76), T39 hợp đồng API (#73), T40 khung backend (#74), CONTEXT + `docs/design` (#75), cổng cánh kính (#77), file hướng dẫn agent `AGENTS.md` (#78), design system (#79). Hai PR #73, #74 đã qua 2 vòng review độc lập.
- Quy tắc migration (chốt 11/11): được sửa thẳng `V1__baseline.sql` đến mốc G7 (19/11); sau G7 mọi thay đổi schema là file `V2__...` mới. Sửa V1 thì phải xóa volume `pgdata` trên máy rồi chạy lại.
- Chỗ báo cáo cần sửa thêm do quyết định 09–11/11 (đã ghi vào issue của chủ mục):
  - `07-physical-architecture.tex` bảng demo còn "webcam làm máy quét", chưa có proxy; `08-architecture-decisions.tex` ADR-07 chưa có chiều core → edge — TV6, T56.
  - `05-architecture-styles.tex` / ADR-01 "Điều kiện kiểm chứng" cần thêm "một codebase hai vai, ranh giới kiểm bằng test" — TV4, T54.
  - `06-logical-architecture.tex` thêm luồng đồng bộ cấu hình core → edge, sổ kiosk gốc ở core — TV5, T55.

**M2 — 06/11/2026**

- Đề M2 đã đưa vào `docs/requirements/`. Kế hoạch M2 (T36–T69) ở các tab `M2 …` của sheet; file nguồn `TMC_M2_KeHoach_Nhom.xlsx` để import vào sheet (File → Import → Insert new sheet(s)).
- Đã chốt (TV1, 06/11): module hiện thực là **ghi nhận sự kiện chấm công**; QR ký bằng **Ed25519**.
- 16 task mới "Chờ chốt" người làm (đã chốt 11/11, xem trên).
- Chỗ trong báo cáo đang mâu thuẫn đề M2 hoặc quyết định mới — chủ mục tự sửa, TV1 chỉ ghi nhận:
  - `01-context.tex` GT-04 "Đề bài không bắt buộc chạy offline", GT-01/GT-03 (HMAC, secret); `appendix.tex` thuật ngữ HMAC, Secret — TV1, task T51.
  - `09-design-principles.tex` nhắc HMAC ở bảng SOLID và Security by design — TV1, task T60.
  - `02-functional-requirements.tex` BR-01 và bảng FR bổ sung (ký HMAC); `10-traceability.tex` mục 10.1 — TV2, task T52.
  - `03-non-functional-requirements.tex` QA-03 và mục bảo mật QR (khóa bí mật, HMAC); `04-architecture-characteristics.tex` mục Security; `10-traceability.tex` NFR-SEC-01 — TV3, task T53.
  - `06-logical-architecture.tex` Core Service còn "điều chỉnh" (đã bỏ 24/10); luồng quét và luồng sinh QR còn HMAC-SHA256 — TV5, task T55.
  - `07-physical-architecture.tex` mục sao lưu "Khóa HMAC"; `08-architecture-decisions.tex` ADR-02/ADR-03 còn HMAC, ADR-05 có câu "Đề bài không bắt buộc chạy offline" — TV6, task T56.

**M1 — đã nộp 24/10/2026.** Bản nộp: `report/main.pdf` 150 trang, Service-based Architecture (ADR-01), 21 đặc tả UC, 10 ADR. Hồ sơ review của TV1 ở `docs/tv1-final-review.md`.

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
