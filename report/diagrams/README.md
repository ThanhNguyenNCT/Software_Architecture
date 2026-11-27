# Sơ đồ

- `src/` — file nguồn (`.drawio`, `.puml`, `.mmd`).
- `export/` — ảnh export cùng tên (`.png` hoặc `.pdf`), chèn vào báo cáo bằng `\diagram{<tên file>}{Caption}{<label>}{0.9}`.

Luôn commit cả file nguồn và ảnh export để người khác sửa được. Vẽ theo [C4 model](https://c4model.com); tên component lấy đúng bảng tên chung do TV5 giữ.

## Danh sách sơ đồ dự kiến

Tên file đặt theo số mục để thư mục tự sắp đúng thứ tự báo cáo. Label đã có sẵn trong `\placeholderfig` của từng section — khi có ảnh thì thay `\placeholderfig{...}{label}` bằng `\diagram{file}{...}{label}{0.9}`, giữ nguyên label để không vỡ `\ref`.

| Tên file (src + export) | Mục | Nội dung | Label | Người vẽ | Task |
|---|---|---|---|---|---|
| `01-system-context` | 1 | System Context (C4 L1): 6 actor, HR/Payroll, Turnstile | `fig:system-context` | TV1 | T07 |
| `02-usecase-overview` | 2.1 | Use case diagram tổng quát, 5 nhóm FR | `fig:usecase-overview` | TV2 | T08 |
| `06-domain-model` | 6 | Domain model | `fig:domain-model` | TV5 | T14 |
| `06-container` | 6 | Container diagram (C4 L2) | `fig:container` | TV5 | T20 |
| `06-component` | 6 | Component diagram (C4 L3) | `fig:component` | TV5 | T21 |
| `06-seq-scan` | 6 | Sequence: quét QR và mở cổng | `fig:seq-scan` | TV5 | T22 |
| `06-seq-qr` | 6 | Sequence: sinh và kiểm tra QR động | `fig:seq-qr` | TV5 | T22 |
| `06-seq-hr` | 6 | Sequence: gửi dữ liệu HR cuối tháng | `fig:seq-hr` | TV5 | T22 |
| `06-seq-outbox` | 6 | Sequence: đồng bộ outbox | `fig:seq-outbox` | TV5 | T22 |
| `06-erd` | 6 | ERD (có bảng audit log) | `fig:erd` | TV5 | T23 |
| `07-deployment` | 7 | Deployment thật: 2 edge + 1 trung tâm + VPN + backup | `fig:deployment` | TV6 | T24 |
| `07-deployment-demo` | 7 | Demo deployment: laptop + 2 điện thoại + proxy mkcert + Docker Compose (+ edge2) | `fig:deployment-demo` | TV6 | T25 |
| `11-module-view` | 11 | Module view: backend và các package logic kiosk | `fig:module-view` | TV5 | T59 |
| `12-issue1-sequence` | 12 | Sequence: quét khi mất kết nối và đồng bộ lại | `fig:issue1-sequence` | TV6 | T57 |
| `13-issue2-flow` | 13 | Luồng ký, xác minh và ghi nhận QR động | `fig:issue2-flow` | TV5 | T58 |

Sơ đồ phát sinh thêm thì đặt theo cùng quy tắc `<số mục>-<tên ngắn>` và thêm một dòng vào bảng trên.
