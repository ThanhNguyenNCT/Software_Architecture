# T01 - Phương án đề xuất từ đề bài M1

Ngày: 08/10/2026. Người tổng hợp: Trần Đăng Khoa (TV2).

**Trạng thái: Đề xuất được dùng làm cơ sở triển khai T03, chờ review nhóm.** Theo yêu cầu triển khai, tài liệu này chọn phương án cụ thể cho OQ-01–OQ-08, thay cho việc chỉ liệt kê câu hỏi. Đây không phải biên bản nhóm đã phê duyệt; ngày duyệt để trống. Không tự thay đổi workbook hay các ADR của thành viên khác.

## 1. Căn cứ và tiêu chí lựa chọn

Nguồn chính: [đề M1](requirements/SA_CC_hk261_Assignment_M1.pdf), trang 1 (bối cảnh, tích hợp, actor), trang 2 (phạm vi, FR/NFR). Nguồn giả định cũ: README và phần tổng hợp workbook trong [plan](implementation-plan-t01-t03.md). Thứ tự ưu tiên: đáp ứng đề, tính nhất quán dữ liệu, khả năng giải thích/kiểm thử, độ đơn giản phù hợp bài tập.

| Yêu cầu bắt buộc từ đề | Hệ quả cho phương án |
|---|---|
| Hai nhà máy, khoảng 800 và 600 nhân viên | Phân quyền và dữ liệu theo nhà máy; có tổng hợp trung tâm |
| Khoảng 800 giao dịch/30 phút/nhà máy; kiosk phản hồi ≤2 giây | Xử lý đường quét trong LAN; tải trung bình khoảng 0,44 giao dịch/giây không thay thế kiểm thử tải dồn lúc đổi ca |
| Không mất bản ghi khi vận hành bình thường | Ghi bền vững trước khi báo thành công; đồng bộ có xác nhận và chống trùng |
| RBAC, audit đầy đủ, bảo vệ dữ liệu cá nhân | Không phát secret cho điện thoại/kiosk; quyền tối thiểu, ghi lịch sử thay đổi |
| Dữ liệu qua API, sẵn sàng đối soát trước 12:00 ngày 1 | Theo dõi dữ liệu đủ của cả hai nhà máy, xác nhận nhận đủ và cảnh báo chậm |
| Có API điều khiển cổng; chưa có mô tả API xác nhận đi qua | Không suy diễn lệnh mở thành bằng chứng người đã đi qua |
| Ngoài phạm vi: khách và tính lương | Chỉ nhận diện nhân viên, ghi/tổng hợp/xuất chấm công |

Đề không bắt buộc QR động, HMAC, email cấp QR tạm, offline, RabbitMQ hay topology 3 server. Các thông số bên dưới đều là **đề xuất thiết kế bổ sung**, cần được đánh giá bằng kiểm thử và review.

## 2. Quyết định đề xuất

### OQ-01 - Edge cấp QR, thiết bị chỉ hiển thị

- Mỗi nhà máy có một dịch vụ cấp/xác minh trên edge. Portal trung tâm chuyển yêu cầu đến edge của nhà máy được chọn; app/web trong mạng công ty có thể truy cập endpoint edge đã xác thực. Không có hai nơi cùng tự cấp độc lập cho một nhà máy.
- QR động gồm định danh nhân viên dạng mã nội bộ, `factoryId`, `credentialVersion`, `timeSlot`, `keyId` và HMAC. Khóa chỉ nằm ở edge, được quản lý/luân chuyển bởi quản trị có quyền; truyền qua TLS. Không chứa tên, email hoặc thông tin lương.
- Giữ chu kỳ 30 giây và cửa sổ lệch ±1 chu kỳ của giả định cũ. Vì vậy cửa sổ chấp nhận tối đa là 90 giây, không được mô tả TTL là đúng 30 giây. Edge dùng cùng đồng hồ cho cấp và xác minh; giám sát đồng bộ thời gian.
- Cùng nhân viên/nhà máy/phiên bản/chu kỳ trả lại cùng mã; làm mới trang không tạo vô hạn mã mới. Khóa chống dùng lại dựa trên bộ này, không phụ thuộc khóa ký khi luân chuyển.
- Điện thoại không giữ secret và không tự cấp mã khi mất mọi kết nối. Mất WAN vẫn xin mã qua LAN nếu truy cập được edge. Không truy cập được edge: chỉ giữ mã hiện có trong hạn; hết hạn thì ẩn và báo chưa thể cấp mã. Không báo mã đã được dùng là còn sử dụng được.

**Lý do:** đáp ứng điện thoại app/web trong đề, giảm nơi giữ khóa và thống nhất cấp/thu hồi. Phương án điện thoại tự sinh mã cần quản lý khóa trên thiết bị và thu hồi offline phức tạp hơn; chưa cần cho M1. Điều kiện triển khai: LAN/Wi-Fi cho nhân viên và DNS/TLS cho endpoint edge; không mặc nhiên giả định điện thoại ngoài công ty truy cập được LAN.

### OQ-02 - Dùng một lần trong nhà máy, dùng chung trạng thái tại edge

- Mã chỉ hợp lệ tại `factoryId` đã cấp. Các kiosk của nhà máy gọi chung edge; thao tác giữ quyền sử dụng mã, kiểm tra anti-passback và tạo giao dịch yêu cầu mở cổng được ghi nguyên tử vào DB.
- Một mã động cho một lần cho phép qua cổng, không phải một ngày hoặc một kiosk. Gửi lại cùng `requestId` trả kết quả cũ, không phát lệnh mở mới. Mã đã giữ/chấp nhận không được tái sử dụng ở kiosk khác, kể cả khi lệnh cổng timeout; xử lý giao dịch chưa rõ kết quả riêng.
- Đổi nhà máy phải có quyền phù hợp và xin mã gắn nhà máy đích. Không hứa anti-passback toàn công ty tức thời khi hai nhà máy mất WAN. Mã bị ràng buộc nhà máy nên không dùng lại nguyên mã tại nhà máy khác.
- Anti-passback là quy tắc độc lập theo nhân viên/nhà máy: không cho hai lượt vào liên tiếp; trạng thái cập nhật từ lượt được xác nhận. Khi trạng thái đang chờ hoặc không rõ, chuyển đối soát/bảo vệ, không tự đoán.

**Lý do:** kiosk tự xác minh với bộ nhớ riêng không thể bảo đảm một lần giữa nhiều kiosk khi bị chia cắt. Edge là điểm phụ thuộc cục bộ; nếu edge hỏng thì dừng luồng tự động, không hạ xuống xác minh độc lập.

### OQ-03 - Offline chỉ là mất WAN, có giới hạn 30 phút

| Tình huống | Hành vi đề xuất |
|---|---|
| WAN/trung tâm lỗi, LAN + edge + DB + cổng còn tốt | Tiếp tục tối đa 30 phút tính từ lần đồng bộ quyền/cấu hình thành công cuối; ghi giao dịch và outbox bền vững tại edge |
| Snapshot quyền đã quá 30 phút hoặc không xác định được độ mới | Dừng cấp/cho phép QR tự động; thông báo bảo vệ; không hứa biết ngay tài khoản vừa bị khóa ở trung tâm |
| Kiosk mất LAN hoặc edge/DB không khả dụng | Không tự xác minh hoặc mở cổng; không báo đã chấm công; hỗ trợ quy trình bảo vệ có audit khi ghi được dữ liệu |
| Turnstile không phản hồi | Ghi trạng thái chưa rõ; tra cứu bằng mã yêu cầu trước khi retry; không phát lệnh mở lặp mù quáng |
| DB/outbox đầy, không ghi bền vững được | Dừng giao dịch tự động trước lệnh mở, cảnh báo vận hành |

Ngưỡng 30 phút là mức khởi đầu đề xuất để giới hạn thời gian dùng quyền cũ, không phải con số đề yêu cầu. Khóa/thu hồi tại edge có hiệu lực ngay ở nhà máy đó; thu hồi trung tâm trong lúc mất WAN có thể trễ tối đa ngưỡng này. Đồng bộ lại ưu tiên quyền/thu hồi, rồi tiếp tục cấp mã; sự kiện được retry với `eventId` ổn định. Việc thoát hiểm do cơ chế an toàn của hệ thống cổng hiện hữu xử lý, không dùng quyết định từ chối QR để thay chính sách thoát hiểm.

### OQ-04 - Tách giao dịch truy cập và bằng chứng đi qua

- Trước khi gọi cổng, edge lưu `eventId`, mã yêu cầu cổng và trạng thái `PENDING`. Sau đó ghi riêng `OPEN_ACCEPTED`, `OPEN_FAILED` hoặc `UNKNOWN` theo kết quả quan sát được.
- Chỉ `PASSAGE_CONFIRMED` khi API/cảm biến thực sự cung cấp bằng chứng đi qua; đây là căn cứ chấm công tự động ưu tiên. Lưu cả thời điểm quét, phản hồi cổng và đi qua nếu có.
- Đề chỉ khẳng định có API mở/đóng. Nếu API thật chỉ ACK lệnh, giữ giao dịch ở trạng thái chưa xác nhận đi qua, phục vụ bảo vệ/HR đối soát; không tính ACK thành người đã đi qua. Đây là giới hạn tích hợp phải nêu trong M1; cần hợp đồng API hoặc xác nhận nghiệp vụ trước khi chốt UC ghi chấm công.
- Mock có thể hỗ trợ hai chế độ: chỉ ACK và có callback đi qua. Callback là khả năng giả lập bổ sung, không phải bằng chứng API thật hỗ trợ. Callback trùng được loại theo ID; callback trễ cập nhật giao dịch cũ.
- Nếu cổng đã nhận lệnh nhưng edge chưa kịp lưu ACK, dùng yêu cầu đã lưu để tra cứu/đối soát. Nếu API không hỗ trợ idempotency/tra cứu thì không tự retry thao tác mở khi kết quả chưa rõ. Không khẳng định giao dịch phân tán luôn rollback được.

**Lý do:** khớp ý nghĩa sự kiện vào/ra trong đề và không tạo bản ghi thành công giả. Việc thiếu hợp đồng API không ngăn hoàn thiện mẫu/UC hiển thị QR trong T03.

### OQ-05 - QR tạm là chứng danh trong ngày, ngoại lệ có kiểm soát

- HR Staff có quyền tại nhà máy cấp/thu hồi QR tạm cho nhân viên còn hoạt động sau khi xác minh danh tính; Security Guard chỉ kiểm tra/hỗ trợ và mở thủ công theo quyền, không tự cấp chứng danh. Gửi tới email công ty đã đăng ký.
- Hạn đến 00:00 đầu ngày kế tiếp theo `Asia/Ho_Chi_Minh`, không phải 24 giờ từ khi cấp. Ca qua đêm cần cấp lại; UI phải hiện chính xác thời điểm hết hạn.
- QR tạm là token ngẫu nhiên gắn nhân viên/nhà máy, tra cứu trạng thái tại edge, lưu bản băm token; không chứa secret hay dữ liệu cá nhân trực tiếp. Cấp lại thu hồi mã tạm cũ trong cùng thao tác.
- Dùng cho các lượt vào/ra hợp lệ trong ngày, **không áp quy tắc một lần của QR động**. Chặn yêu cầu trùng và áp anti-passback theo OQ-02; bảo vệ đối chiếu người sử dụng vì email/ảnh mã tĩnh có thể bị chia sẻ. Ghi audit người cấp, lý do, hạn, thu hồi và lượt sử dụng, không ghi token vào log.
- Khi WAN mất chỉ dùng QR tạm đã đồng bộ tới edge và còn trong giới hạn OQ-03; không cấp trung tâm rồi coi edge đã nhận khi chưa có ACK.

**Lý do:** một mã email dùng đúng một lượt sẽ không đáp ứng cả vào và ra. Chọn ngoại lệ rõ ràng, rủi ro cao hơn QR động và có kiểm tra bảo vệ; không mô tả hai loại mã là cùng cơ chế chống replay.

### OQ-06 - Tổng cộng 2 edge + 1 trung tâm

- Bình Dương một edge, Long An một edge; một server trung tâm dùng chung. Kết nối WAN/VPN giữa các điểm, không phải mỗi nhà máy có thêm một trung tâm riêng.
- Trung tâm giữ nguồn dữ liệu nhân viên, quyền, cấu hình và báo cáo toàn công ty. Edge giữ bản sao quyền có phiên bản, khóa nhà máy và DB giao dịch cục bộ. Đây là đề xuất topology, không đặt vào luồng nghiệp vụ của mẫu UC.
- Hướng lên: sự kiện/audit qua outbox, nhận ACK sau khi trung tâm lưu bền vững, deduplicate theo `eventId`. Chưa ACK thì giữ lại và retry. Giữ dữ liệu nguồn theo chính sách lưu trữ sẽ được xác minh, không xóa chỉ vì đã phát message.
- Hướng xuống: snapshot ban đầu + cập nhật có phiên bản, thu hồi, cấu hình; edge xác nhận phiên bản áp dụng. Mất phiên bản thì lấy lại snapshot, không áp mù cập nhật thiếu thứ tự. Theo dõi riêng watermark sự kiện và thời điểm quyền được đồng bộ.
- Một edge mỗi nhà máy là điểm lỗi đơn; cần backup/restore và giám sát. Không tuyên bố HA khi chưa thiết kế dự phòng. Đề chỉ bắt buộc không mất dữ liệu trong vận hành bình thường, không tự biến thành cam kết chịu mọi thảm họa.

### OQ-07 - Xuất tháng trước, xác nhận đủ và có phiên bản

- Lịch 00:30 ngày 1 theo `Asia/Ho_Chi_Minh`, xuất kỳ tháng trước theo khoảng nửa mở `[00:00 ngày 1 tháng trước, 00:00 ngày 1 tháng này)`. Lưu timestamp UTC và chuyển múi giờ khi xác định kỳ.
- Mỗi sự kiện thuộc kỳ theo thời điểm xảy ra tại nhà máy, không theo lúc trung tâm nhận. Ca qua đêm giữ từng sự kiện đúng kỳ và gắn cùng phiên ca để đối soát, không tự tính lương hay loại lượt lẻ.
- Chỉ gắn trạng thái bản xuất đầy đủ khi cả hai edge xác nhận đã gửi hết sự kiện trước mốc đóng kỳ; có thể dùng số thứ tự liên tục kèm watermark để phát hiện thiếu đoạn. Đối soát cả số bản ghi, bản lỗi/chưa xác nhận; ghi rõ danh sách cần xử lý, không im lặng bỏ qua.
- Batch có `period`, `version`, `batchId`, số lượng và checksum; HR phải trả xác nhận nghiệp vụ nhận đủ. HTTP 2xx đơn thuần không đủ nếu chưa có kết quả nghiệp vụ. Retry giữ cùng ID/nội dung; lần điều chỉnh dùng phiên bản mới thay thế hoặc bản bổ sung tham chiếu phiên bản cũ theo hợp đồng HR.
- Retry có backoff; cảnh báo từ 01:00 nếu chưa thành công/đủ, nâng mức lúc 08:00 và 11:00 để HR xử lý trước hạn **12:00**. API lấy lại trả đúng phiên bản batch đã xuất, không tạo bản ghi trùng. Đây là lịch vận hành đề xuất, không sửa hạn trong đề.
- Dữ liệu về muộn sau xuất phải tạo bản điều chỉnh có audit, gửi lại và được HR ACK; không sửa âm thầm batch đã nhận. Nếu edge chưa về trước hạn, báo thiếu và vi phạm mục tiêu, không đánh dấu đủ. Offline dài và cam kết đủ trước hạn không thể đồng thời được bảo đảm khi chưa phục hồi kết nối.

### OQ-08 - RabbitMQ cho đồng bộ, mock tách biệt, pháp lý cần xác minh

- Giữ RabbitMQ dự kiến của nhóm, chỉ dùng đường bất đồng bộ từ outbox đến trung tâm, không đặt broker/WAN trên đường kiosk quyết định mở cổng. Producer dùng publisher confirm, consumer ACK sau commit DB; mọi consumer idempotent. RabbitMQ không thay thế DB/outbox và không được gọi là bảo đảm exactly-once.
- Với quy mô hiện tại, có thể triển khai backend dạng modular monolith tại mỗi điểm, không cần chia microservice chỉ để dùng broker. TV4 quyết định style trong phạm vi task riêng; đề xuất này không tự đánh dấu ADR style đã chấp nhận.
- Demo một laptop mô phỏng 2 edge + 1 trung tâm bằng các tiến trình/container độc lập, điện thoại cùng Wi-Fi, webcam làm scanner. Mock Turnstile/HR có timeout, lỗi, trùng, ACK và dữ liệu về trễ; ghi rõ khả năng mock bổ sung. Demo không chứng minh hiệu năng triển khai thật.
- Đề yêu cầu tuân thủ quy định bảo vệ dữ liệu nhưng không nêu văn bản cụ thể. T03 chỉ đề xuất giảm dữ liệu trong QR/log, RBAC, TLS, kiểm soát khóa và audit; không tuyên bố tuân thủ một nghị định/luật cụ thể khi chưa kiểm chứng nguồn chính thức và hiệu lực. TV3 xác minh phạm vi áp dụng, thời hạn lưu trữ, quyền truy cập/xóa và căn cứ xử lý trước bản nộp. Không tự đặt thời hạn lưu dữ liệu pháp lý.

## 3. Các quy tắc liên quan để viết UC tiếp theo

- Điều chỉnh chấm công: HR Staff có scope nhà máy lập yêu cầu kèm lý do; một HR Staff khác có quyền duyệt trong cùng scope phê duyệt, không tự duyệt. Giữ dữ liệu trước/sau và liên kết batch HR bị ảnh hưởng.
- Employee xem dữ liệu của mình; Production Supervisor xem nhân viên thuộc bộ phận được giao; HR Staff xem/sửa theo scope được cấp; Security Guard xem thông tin tối thiểu tại cổng phụ trách; System Administrator cấu hình/quyền, không mặc nhiên được sửa công; Executive Management xem tổng hợp, dữ liệu cá nhân chỉ khi được cấp quyền riêng. Scope không sinh thêm actor ngoài sáu actor của đề.
- Đo ≤2 giây từ khi kiosk đọc xong mã đến khi hiển thị quyết định/kết quả yêu cầu mở cổng, bao gồm edge/DB/API cổng trong luồng thành công; đo riêng thời gian chờ người đi qua. Test cả burst/concurrency, lỗi và timeout; không thay yêu cầu bằng chỉ thời gian HMAC hoặc percentile. Ngân sách thành phần và ID NFR chờ TV3 cung cấp.

## 4. Tác động triển khai và review

| Phạm vi | Việc thực hiện |
|---|---|
| T03 hiện tại | Mẫu nhiều trang; UC-01 áp dụng OQ-01/OQ-03 ở mức hành vi; không tạo chấm công khi chỉ hiển thị mã |
| TV1 | Đồng bộ tên/vai trò, thay mô tả giả định cũ trong README sau review |
| TV3 | Review cửa sổ QR, offline 30 phút, quyền, QR tạm, NFR và pháp lý |
| TV5 Lê Đức Tâm | Review mẫu và luồng cấp QR, giao dịch/outbox, hợp đồng HR/Turnstile |
| TV6 | Review topology, vận hành offline, đối soát lệnh cổng và phục hồi |

OQ-01–OQ-08 đã có phương án đề xuất; không còn là các câu hỏi trống. Những đầu vào bên ngoài còn cần xác minh: hợp đồng API thực tế, pháp lý, mã NFR và sự đồng thuận nhóm. UC-01 có thể triển khai theo phương án này mà không giả định các đầu vào đó đã có.

## 5. Nội dung đề xuất đồng bộ workbook/README

- Sheet `Giả định`: thay sinh mã trên thiết bị/kiosk giữ secret bằng OQ-01/OQ-02; tách QR tạm (OQ-05); thay offline chung chung bằng bảng OQ-03; nêu rõ tổng 3 server (OQ-06); bổ sung nhận đủ và phiên bản xuất HR (OQ-07); RabbitMQ/mock theo OQ-08. Ghi trạng thái “Đề xuất, chờ review”, không “Đã chốt”.
- Sheet `Mẫu & Quy ước`: bổ sung trigger, actor chính/phụ, dependencies, hậu điều kiện thành công/thất bại, nguồn FR/NFR, liên kết quyết định và trạng thái. Dùng mẫu trong `report/templates/usecase-template.tex`.
- README phần giả định cũ cần thay bằng các phương án trên sau review; người đọc T03 phải lấy tài liệu này làm cơ sở đề xuất, không trộn với mô tả kiosk tự kiểm tra/offline trong README cũ.
- Bảng phân công để TV1 cập nhật (không suy ra mã TV theo STT):

| Mã | Họ tên | MSSV | Phụ trách |
|---|---|---|---|
| TV1 | Nguyễn Công Thành | 2313119 | Bối cảnh, design principles, biên tập |
| TV2 | Trần Đăng Khoa | 2211648 | FR/UC/user stories, truy vết UC |
| TV3 | Đặng Đình Thiên Quân | 2312818 | NFR, architecture characteristics, truy vết NFR |
| TV4 | Nguyễn Gia Khiêm | 2211572 | Architecture styles |
| TV5 | Lê Đức Tâm | 2213016 | Logical architecture, review TV2 |
| TV6 | Nguyễn Chí Duy Khang | 2311436 | Physical architecture, ADR |
