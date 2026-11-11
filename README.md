# TMC QR Attendance & Access Control System

Bài tập lớn môn **Kiến trúc phần mềm** (HK261, 2026–2027) — Trường Đại học Bách Khoa, ĐHQG-HCM.

Thiết kế kiến trúc và hiện thực hệ thống **chấm công và kiểm soát ra vào bằng mã QR** cho Công ty Cổ phần Sản xuất TMC (2 nhà máy: Bình Dương ~800 nhân viên, Long An ~600 nhân viên).

---

## Mục lục

- [Tổng quan](#tổng-quan)
- [Milestones](#milestones)
- [Cấu trúc repository](#cấu-trúc-repository)
- [Nhóm và phân công](#nhóm-và-phân-công)
- [Build báo cáo](#build-báo-cáo)
- [Quy trình làm việc với Git](#quy-trình-làm-việc-với-git)
- [Quy ước viết báo cáo](#quy-ước-viết-báo-cáo)
- [Mã nguồn (Milestone 2)](#mã-nguồn-milestone-2)
- [Giả định thiết kế đã chốt](#giả-định-thiết-kế-đã-chốt)
- [Tài liệu](#tài-liệu)

---

## Tổng quan

Nhân viên dùng điện thoại hiển thị **mã QR động** (đổi mỗi 30 giây). Khi quét tại cổng, kiosk kiểm tra mã, gọi API của hệ thống cổng xoay (turnstile) để mở cổng và ghi lại sự kiện vào/ra thành giao dịch chấm công. Cuối tháng, dữ liệu chấm công được gửi sang hệ thống HR/Payroll trước **12:00 ngày 1**.

| | |
|---|---|
| **Actor** | Employee, Production Supervisor, HR Staff, Security Guard, System Administrator, Executive Management |
| **Hệ thống ngoài** | HR/Payroll System (nhận dữ liệu qua API), Turnstile Control System (API mở/đóng cổng) |
| **Chức năng chính** | Quản lý người dùng & mã QR · Quản lý trạm cổng · Ghi nhận sự kiện chấm công · Báo cáo & audit · Quản trị hệ thống |
| **NFR chính** | Kiosk phản hồi ≤ 2 giây (~800 giao dịch / 30 phút / nhà máy lúc đổi ca) · Không mất bản ghi chấm công · RBAC + audit log · Bảo vệ dữ liệu cá nhân |
| **Ngoài phạm vi** | Quản lý khách (visitor), tính lương |

Đề bài đầy đủ: [M1](docs/requirements/SA_CC_hk261_Assignment_M1.pdf) · [M2](docs/requirements/SA_CC_hk261_Assignment_M2.pdf)

## Milestones

| Milestone | Nội dung | Hạn | Sản phẩm |
|---|---|---|---|
| **M1** | Phân tích yêu cầu, thiết kế kiến trúc | **12:00 AM CN 25/10/2026** (nhóm nộp trước 22:00 T7 24/10) | Báo cáo PDF trên LMS — nguồn ở [`report/`](report/) |
| **M2** | Hoàn thiện thiết kế, hiện thực và kiểm thử | **01/12/2026** (nhóm nộp trước 22:00 30/11) | Báo cáo PDF kèm link GitHub; mã nguồn ở [`code/`](code/) |

Đề M2 giữ nguyên bối cảnh, FR, NFR của M1 và thêm:

- Đề xuất kiến trúc cho hai vấn đề: **mất kết nối khi đang xử lý giao dịch chấm công** và **mã QR tĩnh bị lộ**.
- Trình bày kiến trúc theo **module view, component-and-connector view, allocation view**.
- Giải thích cách áp dụng **SOLID** và viết **reflection** về SOLID.
- **Hiện thực ít nhất một module chính** (nhóm chọn: ghi nhận sự kiện chấm công) và kiểm thử.

Các mốc nội bộ của M2:

| Mốc | Ngày | Điều kiện đạt |
|---|---|---|
| G5 | 08/11 | Chốt module, phương án QR, người làm từng task |
| G6 | 11/11 | Hợp đồng API, khung code chạy được, CI |
| G7 | 19/11 | Module chạy end-to-end bằng Docker Compose |
| G8 | 22/11 | Kiểm thử, đo tải xong |
| G9 | 24/11 | Đủ bản nháp báo cáo M2 |
| G10 | 27/11 | Review chéo xong |
| Nộp | 30/11 | Nộp PDF + link GitHub trước 22:00 |

Các mốc nội bộ của M1 (đã xong):

| Mốc | Ngày | Điều kiện đạt |
|---|---|---|
| G0 | 09/10 | Đủ tên thành viên, chốt giả định, có mẫu UC & ADR |
| G1 | 14/10 | Chốt use case, chốt driving characteristics, bản nháp bối cảnh |
| G2 | 17/10 | Chốt architecture style, đủ đặc tả use case |
| G3 | 21/10 | Đủ bản nháp mọi mục (logical, physical, ADR, truy vết) |
| G4 | 23/10 | Review chéo xong, ghép bản cuối |
| Nộp | 24/10 | Xuất PDF, nộp LMS trước 22:00 |

## Cấu trúc repository

```
.
├── README.md
├── CONTEXT.md                 # Trạng thái làm việc hiện tại — đọc trước khi làm tiếp
├── docs/
│   └── requirements/          # Đề bài các milestone
├── report/                    # Báo cáo LaTeX
│   ├── main.tex               # File chính — chỉ \input các section
│   ├── .latexmkrc             # Cấu hình build (output vào build/)
│   ├── config/
│   │   ├── layout.tex         # Header, footer, đánh số mục
│   │   ├── titlepage.tex      # Trang bìa
│   │   └── macros.tex         # \todo, \placeholderfig, \diagram, \usecase, môi trường adr
│   ├── sections/              # Mỗi mục một file, mỗi file một người phụ trách
│   ├── diagrams/
│   │   ├── src/               # File nguồn sơ đồ (.drawio, .puml)
│   │   └── export/            # Ảnh export (.png/.pdf) để \diagram{...}
│   └── assets/                # Logo, ảnh tĩnh
└── code/                      # Mã nguồn Milestone 2
    ├── backend/               # Spring Boot
    ├── web-portal/            # React — portal nhân viên, HR, quản trị, báo cáo
    ├── kiosk/                 # React — ứng dụng kiosk tại cổng
    ├── mocks/
    │   ├── turnstile-api/     # Giả lập hệ thống cổng xoay
    │   └── hr-api/            # Giả lập hệ thống HR/Payroll
    └── infra/                 # docker-compose, cấu hình môi trường
```

## Nhóm và phân công

| STT | Họ và tên | MSSV |
|---|---|---|
| 1 | Nguyễn Công Thành | 2313119 |
| 2 | Nguyễn Gia Khiêm | 2211572 |
| 3 | Trần Đăng Khoa | 2211648 |
| 4 | Đặng Đình Thiên Quân | 2312818 |
| 5 | Nguyễn Chí Duy Khang | 2311436 |
| 6 | Lê Đức Tâm | 2213016 |

| Mã | Thành viên | Phụ trách | File trong `report/sections/` |
|---|---|---|---|
| TV1 | _..._ | Bối cảnh hệ thống, Design Principles, biên tập báo cáo | `01-context.tex`, `09-design-principles.tex`, `appendix.tex` |
| TV2 | _..._ | Functional Requirements, truy vết use case ↔ component | `02-functional-requirements.tex`, `10-traceability.tex` |
| TV3 | _..._ | NFR, Architecture Characteristics | `03-non-functional-requirements.tex`, `04-architecture-characteristics.tex`, `10-traceability.tex` |
| TV4 | _..._ | So sánh và chọn architecture style | `05-architecture-styles.tex`, ADR về style trong `08-architecture-decisions.tex` |
| TV5 | _..._ | Logical architecture | `06-logical-architecture.tex` |
| TV6 | _..._ | Physical architecture, Architecture Decisions | `07-physical-architecture.tex`, `08-architecture-decisions.tex` |

Review chéo: TV1 ↔ TV6 · TV2 ↔ TV5 · TV3 ↔ TV4.

**Kế hoạch chi tiết, task, timeline, checklist:** [Google Sheets — TMC Kế hoạch nhóm](https://docs.google.com/spreadsheets/d/1ae-Mp0f8V1_gIDsziMolFrdX_mhFdn3cHwIvmvrW9Vc/edit). M1 ở các tab gốc, M2 ở các tab bắt đầu bằng `M2`. Cập nhật trạng thái task mỗi khi xong việc.

## Build báo cáo

### Yêu cầu

- TeX distribution có gói `vntex` (tiếng Việt): [MiKTeX](https://miktex.org/) (Windows) hoặc [TeX Live](https://tug.org/texlive/) (Linux/macOS).
- `latexmk` (có sẵn trong MiKTeX và TeX Live; MiKTeX cần Perl).

### Build local

```bash
cd report
latexmk            # build -> report/build/main.pdf
latexmk -pvc       # tự build lại mỗi khi lưu file
latexmk -c         # dọn file trung gian
```

Không dùng latexmk thì chạy: `pdflatex main` → `bibtex main` → `pdflatex main` ×2.

Trên Windows có MiKTeX nhưng chưa có Perl, chạy `./report/build.ps1` từ
thư mục gốc. Script dùng trực tiếp pdfLaTeX và BibTeX, xuất
`report/build/main.pdf` và kiểm tra tham chiếu sau ba lượt biên dịch.
Muốn build vào thư mục mới để tránh dùng file trung gian cũ:
`./report/build.ps1 -OutputDirectory build/final`.

### Build trên Overleaf

Nén thư mục `report/` thành zip → Overleaf: *New Project → Upload Project*. Compiler: **pdfLaTeX**, main document: `main.tex`.

### Trước khi nộp

1. Trong `config/macros.tex`, đổi `\showtodostrue` thành `\showtodosfalse` và tìm lại xem còn `\todo` hay `\placeholderfig` nào không.
2. Build sạch: `latexmk -C && latexmk`, kiểm tra không còn `??` (tham chiếu lỗi) trong PDF.

## Quy trình làm việc với Git

- **Không push thẳng lên `main`.** Mỗi người làm trên nhánh riêng, mở Pull Request, người review chéo approve rồi mới merge.
- Đặt tên nhánh: `<loại>/<mã-tv>-<nội-dung>`, ví dụ `report/tv2-use-cases`, `report/tv5-sequence`, `code/tv3-rbac`.
- Commit message theo [Conventional Commits](https://www.conventionalcommits.org/):

  ```
  docs(report): thêm đặc tả UC-03 ghi nhận sự kiện chấm công
  feat(backend): kiểm tra QR động bằng HMAC
  fix(kiosk): retry outbox khi mất mạng
  ```

- Mỗi người chỉ sửa file section của mình. Cần sửa phần của người khác thì comment trong PR.
- `git pull --rebase origin main` trước khi mở PR để tránh conflict.
- Không commit `report/build/`, file `.pdf` build ra, `node_modules/`, `target/`, `.env`.

## Quy ước viết báo cáo

| Hạng mục | Quy ước |
|---|---|
| Ngôn ngữ | Tiếng Việt, giữ nguyên thuật ngữ tiếng Anh (use case, container, ADR, fitness function, ...) |
| Sơ đồ | Vẽ bằng draw.io hoặc PlantUML theo [C4 model](https://c4model.com). Lưu nguồn vào `diagrams/src/`, export PNG vào `diagrams/export/` rồi chèn bằng `\diagram{file}{Caption}{fig:label}{0.9}` |
| Label | `fig:...` cho hình, `tab:...` cho bảng, `sec:...` cho mục |
| Use case | Dùng macro `\usecase{UC-xx}{...}` — mẫu ở `02-functional-requirements.tex` |
| ADR | Dùng môi trường `adr` — mẫu ở `08-architecture-decisions.tex` |
| Việc chưa xong | Đánh dấu bằng `\todo{...}` (hiện chữ đỏ trong PDF) |
| Tên component | Dùng đúng tên trong bảng component do TV5 giữ, không tự đặt tên khác |
| Tài liệu tham khảo | Thêm vào `sections/ref.bib`, trích bằng `\cite{key}` |

## Mã nguồn (Milestone 2)

Khung thư mục đã có sẵn ở [`code/`](code/). Stack dự kiến:

| Thành phần | Công nghệ |
|---|---|
| Backend | Java 21, Spring Boot 4.1 (một codebase, hai profile `core`/`edge`), Spring Security, Spring Data JPA + JdbcClient, Flyway, Spring AMQP |
| Frontend (web portal, kiosk) | React + TypeScript (Vite) |
| Cơ sở dữ liệu | PostgreSQL |
| Message broker | RabbitMQ |
| Triển khai demo | Docker Compose trên 1 laptop |

Kiến trúc chọn ở M1 là Service-based Architecture (ADR-01). Module hiện thực ở M2: ghi nhận sự kiện chấm công. Chi tiết: [`code/README.md`](code/README.md).

## Giả định thiết kế đã chốt

- **QR động**: mã gồm `employeeId`, chu kỳ thời gian, `keyVersion`, đổi mỗi 30 giây, chấp nhận lệch ±1 chu kỳ, mỗi mã chỉ dùng 1 lần. **Từ M2 (06/11): server ký mã bằng Ed25519 thay cho HMAC**; kiosk chỉ giữ public key nên mất kiosk không làm lộ khóa ký.
- **Kiosk tự kiểm tra QR** bằng public key đã lưu sẵn, không cần gọi server → đạt ≤ 2 giây.
- **Mất kết nối** (đề M2 yêu cầu xử lý): kiosk vẫn mở cổng và lưu sự kiện vào outbox trước khi mở; có mạng lại thì gửi lên, server bỏ qua bản trùng nhờ `eventId`.
- **On-premise**: mỗi nhà máy 1 edge server + 1 server trung tâm, 2 nhà máy nối qua VPN.
- **Tích hợp HR**: hệ thống tự đẩy dữ liệu lúc 00:30 ngày 1 hằng tháng (có retry) + API để HR tự lấy lại khi đối soát.
- **Demo** (chốt 09/11): 1 laptop + 2 điện thoại cùng Wi-Fi. Điện thoại A mở web-portal hiện QR; điện thoại B là kiosk (PWA, quét bằng camera điện thoại, HTTPS trong LAN bằng mkcert); laptop chạy backend, Turnstile API và HR API dạng mock, trang cổng 3D. Chi tiết: `docs/design/tech-stack.md`.

Muốn thay đổi giả định nào phải báo cả nhóm trước vì ảnh hưởng nhiều mục của báo cáo.

## Tài liệu

- M. Richards, N. Ford — *Fundamentals of Software Architecture*, O'Reilly, 2020.
- L. Bass, P. Clements, R. Kazman — *Software Architecture in Practice*, 4th ed., Addison-Wesley, 2021.
- S. Brown — [The C4 model](https://c4model.com).
- M. Nygard — [Documenting Architecture Decisions](https://cognitect.com/blog/2011/11/15/documenting-architecture-decisions), 2011.
