# Kế hoạch M1 của Trần Đăng Khoa (TV2)

Ngày đối chiếu: 09/10/2026. MSSV: 2211648.

Kế hoạch triển khai riêng cho Chuẩn bị/T01 và T03: [implementation-plan-t01-t03.md](implementation-plan-t01-t03.md). Bản workbook cập nhật đã có đủ tên TV1–TV6 và cột “Điểm cần sửa hoặc bổ sung” ở sheet Giả định; nội dung cột Quyết định chưa giải quyết các điểm mở đó.

### Cập nhật triển khai T01/T03 ngày 08/10/2026

- [x] Tạo nhánh `report/tv2-t01-t03-usecase-template`.
- [x] Đọc đề gốc và đề xuất phương án cụ thể cho OQ-01–OQ-08 trong [t01-decisions.md](t01-decisions.md), gồm lý do, giới hạn và nội dung đồng bộ workbook/README cho TV1.
- [x] Viết [tv2-conventions.md](tv2-conventions.md): ID, sáu actor, hai hệ thống ngoài, label, luồng/nhánh, FR/UC/user story và hướng dẫn tạo UC.
- [x] Xây môi trường `usecasespec`, giữ macro `\usecase` 8 đối số tương thích; tạo `report/templates/usecase-template.tex`.
- [x] Chuyển UC-01 thành file riêng, đủ trigger, actor, dependencies, ngoại lệ có bước đích và hậu điều kiện thành công/thất bại; áp dụng phương án cấp QR phía hệ thống.
- [x] Commit và push phần LaTeX/UC-01 lên nhánh TV2; đưa tài liệu T01/T03 và workbook kế hoạch nhóm vào Git để review.
- [ ] TV5 Lê Đức Tâm review và nhóm thống nhất mẫu; T03 ở trạng thái **Chờ review**, chưa nghiệm thu nhóm.
- [ ] TV1/TV3/TV5/TV6 thống nhất quyết định và cập nhật nguồn kế hoạch chung; T01 chưa hoàn tất việc thống nhất nhóm.

Kết quả build/kiểm tra và nội dung bàn giao: [t01-t03-review.md](t01-t03-review.md). Các checklist “thống nhất/xác nhận/gửi” bên dưới là công việc nhóm còn lại, không đánh dấu xong thay người review. Các mô tả “hiện trạng” và “giả định cũ” bên dưới là ghi nhận trước triển khai; phương án mới dùng cho T03 nằm trong tài liệu quyết định. T08 trở đi nằm ngoài đợt triển khai này.

## 1. Nguồn và phạm vi kế hoạch

- Đề gốc: [SA_CC_hk261_Assignment_M1.pdf](requirements/SA_CC_hk261_Assignment_M1.pdf), trang 1–3.
- Phân công: `docs/TMC M1 – Kế hoạch nhóm.xlsx`, sheet `Phân công`, dòng 6 xác nhận TV2 = Trần Đăng Khoa. Sheet `Tasks`, dòng 7, 12, 13, 21, 32 giao T03, T08, T09, T17, T28 cho TV2.
- Ngày hạn và tiêu chí hoàn thành dưới đây lấy từ workbook hiện có trong repo, chưa đối chiếu bản Google Sheets trực tuyến.
- Các đầu việc nhỏ và đề xuất nội dung bên dưới là phân rã để thực hiện 5 task trên, không phải phân công mới đã được cả nhóm phê duyệt.
- Chưa có đề M2 trong `docs/requirements`. Chưa có căn cứ giao module lập trình M2 cụ thể cho Khoa.

## 2. Hiểu đề bài

TMC có hai nhà máy: Bình Dương khoảng 800 nhân viên và Long An khoảng 600 nhân viên. Hệ thống cần nhận diện nhân viên bằng QR, điều khiển cổng xoay thông qua API có sẵn, ghi từng sự kiện vào/ra thành giao dịch chấm công, hỗ trợ báo cáo và gửi dữ liệu sang HR/Payroll.

Sáu nhóm người dùng: Employee, Production Supervisor, HR Staff, Security Guard, System Administrator, Executive Management. Hai hệ thống tích hợp ngoài ranh giới sản phẩm: HR/Payroll và Turnstile Control System.

Năm nhóm chức năng bắt buộc:

1. User and QR Code Management.
2. Gate Station Management.
3. Attendance Event Recording.
4. Reporting and Auditing.
5. System Administration.

Ràng buộc của đề cần phản ánh trong yêu cầu/use case:

- Kiosk phản hồi không quá 2 giây ở tải hiện tại, khoảng 800 giao dịch vào/ra trong 30 phút cho mỗi nhà máy lúc đổi ca.
- Không mất bản ghi chấm công khi vận hành bình thường.
- RBAC và audit logging đầy đủ.
- Bảo vệ dữ liệu cá nhân theo quy định áp dụng. TV3 phụ trách nghiên cứu và xác minh văn bản pháp lý.
- Dữ liệu chấm công gửi qua API và phải sẵn sàng đối soát trước 12:00 trưa ngày 1 hằng tháng.
- Không thực hiện quản lý khách và tính lương.

M1 yêu cầu báo cáo phân tích bối cảnh, FR/NFR, architecture characteristics, so sánh/chọn style, trình bày từng bước xây dựng logical/physical architecture, architecture decisions và design principles. M2 mới hoàn thiện thiết kế, hiện thực và kiểm thử theo đề tiếp theo.

Đề PDF hiện có không ghi hạn nộp. README/workbook ghi hạn 00:00 ngày 25/10/2026 và mục tiêu nộp nội bộ trước 22:00 ngày 24/10/2026. Đây là thông tin kế hoạch nhóm, cần đối chiếu LMS khi nộp.

## 3. Phân biệt đề gốc và lựa chọn của nhóm

| Nội dung | Nguồn/phân loại | Cách dùng trong phần TV2 |
|---|---|---|
| Dùng QR nhận diện nhân viên, ghi vào/ra, tích hợp cổng và HR | Đề gốc | Bắt buộc có FR và luồng nghiệp vụ tương ứng |
| QR động 30 giây, employeeId + timestamp + HMAC, lệch ±1 chu kỳ, một lần sử dụng | Giả định thiết kế của nhóm | Ghi là giả định/quy tắc đã chọn, phối hợp TV3/TV5 về tính khả thi |
| QR tạm qua email, hết hạn sau 1 ngày | Sheet `Giả định`, dòng 5 | Đặc tả riêng cách cấp, sử dụng, hết hạn và thu hồi |
| Kiosk tự xác minh, có secret lưu sẵn | Giả định thiết kế của nhóm | Liên kết ADR, không coi đây là yêu cầu bắt buộc từ đề |
| Offline, outbox, eventId chống ghi trùng | Nhóm bổ sung; sheet nêu đề không bắt buộc | Ghi phạm vi offline và tiêu chí đồng bộ rõ ràng |
| Đẩy dữ liệu HR lúc 00:30, có retry và API lấy lại | Giả định thiết kế của nhóm | Phân biệt lịch chạy 00:30 với hạn nghiệp vụ 12:00 |
| Anti-passback, mở cổng thủ công, quản lý ca, HR điều chỉnh | FR bổ sung trong phân công TV2 | Nêu lợi ích, actor, quyền và điều kiện áp dụng |
| Spring Boot, React, PostgreSQL, RabbitMQ, Docker Compose | Stack dự kiến của nhóm | Không tự suy ra Khoa phải lập trình một module nào ở M1 |

## 4. Những file Khoa sẽ làm việc

| Đường dẫn | Phạm vi |
|---|---|
| `report/sections/02-functional-requirements.tex` | File chính: danh mục FR/UC, đặc tả 5 nhóm, FR bổ sung, user stories và acceptance criteria |
| `report/diagrams/src/02-usecase-overview.puml` | Đề xuất tên nguồn sơ đồ UML use case; có thể dùng `.drawio` theo quy ước nhóm |
| `report/diagrams/export/02-usecase-overview.png` | Đề xuất tên ảnh export để chèn vào báo cáo |
| `report/sections/10-traceability.tex` | Chỉ phần `Use case -- component`, phối hợp TV5; phần NFR do TV3 viết |
| `report/config/macros.tex` | Đã có macro `\usecase` 8 đối số; chỉ đề xuất thay đổi dùng chung khi cần và phối hợp người phụ trách |
| `docs/TMC M1 – Kế hoạch nhóm.xlsx` / kế hoạch nhóm trực tuyến | Theo dõi task; phải thống nhất bản nào là nguồn trạng thái chính để tránh lệch bản |

Hiện trạng khi kiểm tra:

- Mục 2 có khung 5 nhóm FR, TODO, hình placeholder và một UC-01 minh họa.
- Macro mẫu UC đã tồn tại. T03 là rà soát/hoàn thiện mẫu và quy ước sử dụng, không cần tạo lại từ đầu.
- Mục 10 chưa có bảng truy vết, cả hai tiểu mục còn TODO.
- Thư mục sơ đồ nguồn/export mới có `.gitkeep`.
- README và danh sách thành viên trong báo cáo chưa điền vai trò theo tên. Không suy ra TV từ số thứ tự thành viên.
- Workbook ghi cả 5 task cá nhân là `Chưa bắt đầu`. Có mẫu sẵn không đồng nghĩa T03 đã được nhóm nghiệm thu.

## 5. Task list thực hiện

### Chuẩn bị và T01 — đến 09/10/2026, việc chung

- [ ] Xác nhận với nhóm TV2 = Trần Đăng Khoa; đề nghị TV1 cập nhật README và bảng thành viên trong báo cáo.
- [ ] Tham gia chốt giả định, rà các điểm chưa rõ ở mục 7 của kế hoạch này.
- [ ] Thống nhất mã FR, UC, user story và tên actor dùng xuyên báo cáo.
- [ ] Làm trên nhánh riêng theo quy ước repo; dùng PR và review chéo với TV5.

### T03 — Mẫu đặc tả use case, 09/10/2026

Đầu ra: mẫu UC thống nhất trong phần báo cáo và quy ước cách điền.

- [x] Rà macro `\usecase` hiện có và mẫu UC-01 trong mục 2.
- [x] Mẫu có mã/tên, actor chính/phụ, tiền điều kiện, luồng chính đánh số, luồng thay thế/ngoại lệ, hậu điều kiện, quy tắc nghiệp vụ/NFR liên quan.
- [x] Thêm trigger thành trường riêng trong template và UC minh họa.
- [x] Tách kết quả thành công và kết quả khi thất bại trong hậu điều kiện.
- [ ] Thống nhất việc tham chiếu ngoại lệ tới bước trong luồng chính.
- [ ] Sửa mẫu cho phù hợp các giả định đã thống nhất, tránh biến chi tiết thuật toán chưa kiểm chứng thành yêu cầu nghiệp vụ.

Hoàn thành khi: nhóm có thể dùng cùng một mẫu để viết UC mà không thiếu các trường trong sheet `Mẫu & Quy ước`.

### T08 — Danh sách use case và sơ đồ, 10–12/10/2026

Phụ thuộc: T01. Được kiểm tra lại ở G1 ngày 14/10.

- [ ] Lập bảng FR: mã, mô tả, actor, nhóm chức năng, nguồn `Đề gốc / Nhóm bổ sung`, UC liên quan.
- [ ] Lập danh mục UC có ID ổn định, tên theo mục tiêu nghiệp vụ, actor chính/phụ và nhóm FR.
- [ ] Đối chiếu đủ 5 nhóm FR và nhu cầu của cả 6 actor.
- [ ] Đưa HR/Payroll và Turnstile vào vai trò hệ thống ngoài phù hợp; không tự tính chúng thành nhân sự nội bộ.
- [ ] Vẽ UML use case với ranh giới hệ thống, quan hệ actor–UC và include/extend nếu đúng ngữ nghĩa.
- [ ] Lưu file nguồn và ảnh export; thay placeholder trong mục 2.
- [ ] Gửi danh mục cho TV1 thống nhất actor/phạm vi, TV3 liên kết NFR và TV5 làm đầu vào domain/component design.

Hoàn thành khi: đủ bao phủ 5 nhóm, không có chức năng ngoài phạm vi chưa được phân loại, danh mục khớp sơ đồ. Không có số lượng UC bắt buộc trong đề.

### T09 — Đặc tả User & QR và Gate Station, 12–14/10/2026

Phụ thuộc: T08 và mẫu T03.

- [ ] Đặc tả quản lý hồ sơ/tài khoản nhân viên và trạng thái được phép sử dụng hệ thống.
- [ ] Đặc tả cấp/thu hồi thông tin phục vụ QR, hiển thị QR động trên app/web.
- [ ] Đặc tả cấp QR tạm qua email theo giả định nhóm, quyền cấp và hạn sử dụng.
- [ ] Đặc tả đăng ký/cấu hình trạm cổng, gán nhà máy và xem trạng thái.
- [ ] Đặc tả mở cổng thủ công: actor có quyền, lý do, kết quả và audit.
- [ ] Bổ sung ngoại lệ liên quan: tài khoản không hợp lệ, QR hết hạn/bị thu hồi, trạm lỗi, API cổng không phản hồi.
- [ ] Phối hợp TV3 về quy tắc bảo mật và TV5 về luồng tương tác, tránh hai phần báo cáo mâu thuẫn.

Hoàn thành khi: các UC đã chốt của hai nhóm có đủ trường theo T03 và không chỉ có luồng thành công.

### T17 — Ba nhóm còn lại, FR bổ sung, user stories, 15–17/10/2026

Phụ thuộc: T09.

- [ ] Attendance: đặc tả quét QR vào/ra, quyết định cho phép/từ chối, yêu cầu mở cổng và ghi sự kiện.
- [ ] Phân biệt thời điểm quét, thời điểm cho phép mở cổng và sự kiện đi qua thực tế theo hợp đồng Turnstile đã thống nhất.
- [ ] Đặc tả xử lý quét lặp, replay và anti-passback theo các quy tắc riêng.
- [ ] Đặc tả hoạt động offline giới hạn và đồng bộ lại, bao gồm xử lý sự kiện trùng.
- [ ] Reporting/Auditing: báo cáo, tra cứu/đối soát, xem audit theo phạm vi quyền của từng actor.
- [ ] Đặc tả HR điều chỉnh chấm công: người đề nghị/người duyệt, lý do, dữ liệu trước/sau và lịch sử audit.
- [ ] Đặc tả gửi dữ liệu HR theo tháng, nhận kết quả, retry và lấy lại khi đối soát; liên kết hạn 12:00 ngày 1.
- [ ] Administration: quản lý vai trò/quyền, cấu hình ca và cấu hình hệ thống đã chốt.
- [ ] Gom FR bổ sung, nêu lý do và tác động phạm vi; tham chiếu UC thay vì lặp lại đặc tả.
- [ ] Viết user stories cho các UC chính, kèm acceptance criteria có thể kiểm chứng (có thể dùng Given/When/Then).
- [ ] Liên kết FR–UC–user story và mã NFR do TV3 cung cấp.
- [ ] Kiểm tra không đưa tính lương hoặc quản lý khách vào phạm vi.

Hoàn thành khi: đủ đặc tả cho danh mục UC đã chốt, có ngoại lệ, user stories/acceptance criteria và phân biệt yêu cầu đề với phần nhóm bổ sung.

### T28 — Truy vết use case ↔ component, 20–21/10/2026

Phụ thuộc: T17 và T21 (bảng/component diagram của TV5).

- [ ] Nhận danh sách tên component thống nhất từ TV5; có thể chuẩn bị khung bảng trước nhưng chưa chốt mapping khi chưa có T21.
- [ ] Tạo bảng trong tiểu mục đầu của mục 10: UC ID, tên UC, component chính, component phối hợp, sơ đồ/luồng liên quan.
- [ ] Mapping toàn bộ UC đã chốt, không để UC thiếu thành phần thực hiện.
- [ ] Cùng TV5 đối chiếu mapping với 4 sequence diagram: quét/mở cổng, QR động, gửi HR, outbox.
- [ ] Đối chiếu nhu cầu dữ liệu trong UC với domain model/ERD, ghi góp ý cho TV5 nếu có chỗ thiếu.
- [ ] Không đặt tên component mới ngoài bảng thống nhất và không ghi đè phần NFR của TV3 trong file chung.

Hoàn thành khi: mọi UC có component đảm nhận, tên khớp sơ đồ và mapping đã được TV5 review.

### T31, T32, T34 — Review và chốt bản, 22–24/10/2026

- [ ] 22/10 (T31): review phần TV5 bằng comment, kiểm tra kiến trúc thực hiện đủ UC và xử lý các ngoại lệ đã đặc tả.
- [ ] 22–23/10 (T32): sửa phần TV2 theo góp ý, thống nhất lại FR/UC/component và đóng comment đã xử lý.
- [ ] 24/10 (T34): cùng nhóm đọc PDF cuối, kiểm tra hình, bảng, tham chiếu, tiếng Việt và bảng UC dài.
- [ ] Xóa/hoàn thành TODO và placeholder thuộc phạm vi TV2; không đánh đồng ẩn TODO với hoàn thành nội dung.
- [ ] Cập nhật trạng thái các task trên nguồn kế hoạch nhóm đã thống nhất.

T35 nộp LMS được giao cho TV1 (Nguyễn Công Thành). Khoa phối hợp soát bản cuối; không tự nhận trách nhiệm nộp thay.

## 6. Danh mục chức năng khởi đầu để phân tích

Bảng này là gợi ý gom nghiệp vụ từ đề và khung hiện có. Chưa phải danh mục UC được nhóm duyệt và chưa gán ID chính thức.

| Nhóm | Các mục tiêu cần phân tích |
|---|---|
| User & QR | Quản lý nhân viên; hiển thị QR; cấp/thu hồi QR; cấp QR tạm |
| Gate Station | Đăng ký/cấu hình trạm; gán nhà máy; xem trạng thái; mở cổng thủ công |
| Attendance | Quét vào/ra; ghi nhận kết quả; kiểm soát passback; lưu/đồng bộ sự kiện khi offline |
| Reporting & Auditing | Tra cứu chấm công; báo cáo tháng; đối soát/điều chỉnh; gửi HR; xem audit |
| System Administration | Quản lý vai trò/quyền; cấu hình ca; cấu hình hệ thống |

Một bước kỹ thuật như kiểm tra chữ ký hay gọi database không mặc nhiên là UC độc lập. Chia UC theo mục tiêu actor và dùng đặc tả/sequence để mô tả các bước nội bộ.

## 7. Các điểm cần thống nhất trước khi chốt đặc tả

1. **Anti-replay và anti-passback:** replay là dùng lại mã; passback là vi phạm trạng thái/quy tắc vào–ra. Cần quy định độc lập. QR đổi theo thời gian chưa tự bảo đảm chỉ dùng được một lần.
2. **Phạm vi dùng một lần:** toàn công ty, nhà máy hay kiosk? Khi hai kiosk mất kết nối, trạng thái chống dùng lại được chia sẻ/giới hạn thế nào? TV2 mô tả hành vi mong muốn, TV3/TV5 xác định cơ chế và giới hạn.
3. **Offline và thu hồi:** mất kết nối tới trung tâm có khác mất kết nối Turnstile LAN không? Kiosk biết nhân viên bị khóa/QR bị thu hồi bằng cách nào, chấp nhận dữ liệu cũ trong bao lâu? Chưa tự đặt ngưỡng thành yêu cầu đã chốt.
4. **QR tạm:** dùng một lần hay dùng nhiều lần trong một ngày? Dùng cho cả vào và ra thế nào? Ai được cấp, cấp lại hoặc thu hồi?
5. **Mở cổng và chấm công:** API trả thành công có xác nhận người đã đi qua không? Nếu ghi sự kiện thành công nhưng mở cổng lỗi, hoặc ngược lại, kết quả và ngoại lệ được biểu diễn thế nào?
6. **Điều chỉnh chấm công:** actor nào đề nghị/duyệt? Người sửa có được tự duyệt không? Dữ liệu đã gửi HR thì đối soát hoặc gửi lại thế nào?
7. **Ca và tháng:** ca qua đêm, múi giờ, thiếu lượt vào/ra và ranh giới kỳ báo cáo xử lý ra sao? Giới hạn ở tổng hợp chấm công, không mở rộng sang tính lương.
8. **Scope quyền:** Supervisor xem bộ phận nào, HR theo nhà máy hay toàn công ty, Executive xem tổng hợp hay dữ liệu cá nhân? Phối hợp TV1/TV3 để chốt.
9. **Đo phản hồi:** thống nhất điểm bắt đầu/kết thúc của yêu cầu ≤2 giây với TV3, không tự đổi thành percentile hoặc chỉ đo thời gian xác minh QR.
10. **Tích hợp HR:** kỳ dữ liệu, cơ chế xác nhận nhận đủ, gửi trùng và sửa dữ liệu sau lần xuất đầu cần mô tả rõ. Không coi HTTP thành công mặc nhiên là đã đối soát xong.

## 8. Thứ tự ưu tiên và bàn giao

T03 → T08 → T09 → T17 → T28 → review/chốt bản.

- Ưu tiên ngay: mẫu UC, danh mục FR/UC và các câu hỏi ảnh hưởng luồng chính.
- TV1 nhận actor, phạm vi và giả định cần làm rõ.
- TV3 nhận các luồng có yêu cầu bảo mật, thời gian phản hồi, độ tin cậy; cung cấp lại mã NFR/scenario để TV2 tham chiếu.
- TV5 (Lê Đức Tâm, theo workbook cập nhật) nhận UC làm đầu vào thiết kế; cung cấp bảng component cho truy vết và review chéo với TV2.
- Chỉ chuyển task sang `Xong` khi đầu ra và tiêu chí đã đạt; việc lập kế hoạch này không hoàn thành thay 5 task M1.
