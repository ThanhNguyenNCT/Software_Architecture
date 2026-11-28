# T49 — Kiểm thử bảo mật mã QR (bằng chứng cho Issue 2 "lộ QR")

Task T49 (issue #51), người làm TV1. Tài liệu này là bảng ca kiểm thử, kết quả mong đợi và thực tế, kèm test làm bằng chứng. Mục 13 của báo cáo (`report/sections/13-issue-qr-leak.tex`, T58) lấy số liệu ở đây.

Cập nhật 28/11/2026: T42 đã merge (PR #119, #121); các ca W1–W4 ở [mục 4](#4-ca-chờ-t42) đã chạy, W5 đã chạy tay trên điện thoại sau khi kiosk camera (PR #97) và web-portal (PR #108) merge.

Bản 17/11/2026, trên `main` sau PR #96: T42 (core phát mã, `GET /api/kiosk/keys`, đăng nhập) **chưa hiện thực**, nên phần này chỉ kiểm phần đã chạy được: xác minh ở kiosk (`code/kiosk/src/qr`, `src/scan`, `src/outbox`) và ở edge (`scan-claims`, `events:batch`, ảnh chụp cấu hình core → edge). Mã QR trong test được ký bằng khóa test của [`docs/api/test-vectors/qr-v1.json`](../api/test-vectors/qr-v1.json) hoặc bằng khóa sinh trong lúc chạy test, không qua core. Các ca cần T42 ghi ở [mục 4](#4-ca-chờ-t42).

## 1. Cách chạy

```bash
# Backend (JDK 21 + Docker đang chạy; Testcontainers tự dựng PostgreSQL + RabbitMQ, không cần docker compose)
cd code/backend
./mvnw -B verify                                   # toàn bộ, như CI
./mvnw -B test -Dtest='QrSecurityTests,TmcApplicationTests,QrVectorsTest'   # chỉ các lớp liên quan

# Kiosk
cd code/kiosk
npm ci && npm test && npm run typecheck
npx vitest run src/scan/qrSecurity.test.ts         # chỉ các ca T49 mới
```

Test mới của T49:

| File | Lớp | Số test |
|---|---|---|
| `code/backend/src/test/java/vn/edu/hcmut/tmc/QrSecurityTests.java` | edge + core (Spring Boot, Testcontainers) | 6 chạy, 1 `@Disabled` (phát hiện F1) |
| `code/kiosk/src/scan/qrSecurity.test.ts` | kiosk (Vitest, fake-indexeddb) | 23 |

Mã ca trong test: `K-xx` ở kiosk, `E-xx` ở edge. Các test có sẵn trước T49 ghi theo tên.

Kết quả lần chạy ngày 17/11/2026 (Windows 11, JDK 21.0.11, Docker 29.5):

- `./mvnw -B verify`: BUILD SUCCESS, 103 test, 0 lỗi, 1 bỏ qua (chính là test `@Disabled` của F1). Sau khi gộp T48 (PR #99, thêm 1 test vào `TmcApplicationTests`), CI trên `main` chạy 104 test, 0 lỗi, 1 bỏ qua. `QrSecurityTests`: 7 test, 6 đạt, 1 bỏ qua. `TmcApplicationTests`: 21 đạt. `QrVectorsTest`: 26 đạt.
- `npm test`: 5 file, 227 test đạt (trong đó 23 test của `qrSecurity.test.ts`). `npm run typecheck` sạch.

## 2. Bảng ca kiểm thử

Ký hiệu cột Lớp: **K** = kiosk (xác minh offline, bước 1–5 và cache nonce), **E** = edge (`scan-claims`, `events:batch`), **C** = core (ảnh chụp cấu hình, sổ chấm công, audit).

"Thực tế" là kết quả của lần chạy ở mục 1. Đạt = khớp mong đợi.

| # | Ca | Tấn công / tình huống | Lớp | Mong đợi | Thực tế | Bằng chứng (test · file) |
|---|---|---|---|---|---|---|
| C1 | Mã hết hạn | Dùng mã ký đúng nhưng `timeStep` lệch 2 bước (t−2, t+2) so với đồng hồ thiết bị kiểm | K, E | Kiosk: `qr-expired`, không claim, không mở cổng. Edge: 400 `qr-expired`. Lệch ±1 bước vẫn hợp lệ | Đạt | Vector `expired-past`, `expired-future` · `verifyQr.test.ts` (3 verifier) và `QrVectorsTest.everyVectorGivesExpectedResult` · K-01 `đồng hồ kiosk lệch %i bước…` · `qrSecurity.test.ts` · `lỗi bước 2–5 (expired-past)` · `scan.test.ts` · E-01 `codeOutsideOneStepSkewIsExpiredAtEdge` · `QrSecurityTests` · `scanClaimIsValidated` · `TmcApplicationTests` |
| C2 | Replay cùng kiosk, LAN còn | Chụp mã rồi quét lại ở chính kiosk đó (lượt quét mới, `eventId` mới) | E | 409 `code-already-used`, kèm `firstKioskId`. Kiosk thử lại cùng `eventId` sau timeout thì 201 claim gốc | Đạt | `scanClaimIsSingleUseAcrossKiosks` · `TmcApplicationTests` · `claim 409 code-already-used → từ chối…` · `scan.test.ts` |
| C3 | Replay cùng kiosk, offline | Kiosk mất LAN; quét lại cùng mã, kể cả sau khi tải lại trang hoặc sau khi dọn cache nonce | K | Lần hai `code-already-used` (chặn ở cache nonce IndexedDB, trước bước 6), cổng chỉ mở một lần. Sau khi dọn cache, mã đã quá ±1 bước nên `qr-expired` | Đạt | `offline: cùng mã quét lần hai ở kiosk này bị từ chối…` · `scan.test.ts` · `cùng kiosk không chấp nhận một mã hai lần, kể cả offline` · `outbox.test.ts` · K-02 (2 test) · `qrSecurity.test.ts` |
| C4 | Chữ ký giả | (a) sửa payload, giữ chữ ký cũ; (b) lật 1 bit trong chữ ký (base64url vẫn chuẩn tắc); (c) ký bằng khóa ngoài keyset nhưng ghi `keyVersion = 1`; (d) viết lại chữ ký ở dạng base64url không chuẩn tắc | K, E | (a)(b)(c) `signature-invalid`; (d) `qr-malformed`. Lần thử giả không "đốt" mã thật | Đạt | Vector `tampered-payload`, `wrong-key`, `malformed-noncanonical-base64` · `verifyQr.test.ts`, `QrVectorsTest` · K-03 (4 vị trí byte × 3 verifier) · `qrSecurity.test.ts` · E-03 `forgedSignatureIsRejectedAtEdge` · `QrSecurityTests` · `scanClaimRejectsBadCodesWithExactSlug` · `TmcApplicationTests` |
| C5 | Cùng mã ở 2 kiosk, LAN còn | Người chụp màn hình QR quét ở kiosk khác trong cửa sổ ±1 bước | E, K | Kiosk đầu claim 201; kiosk sau 409 `code-already-used`, không mở cổng. Nhiều claim đồng thời: đúng một 201, còn lại 409, không 5xx | Đạt | `scanClaimIsSingleUseAcrossKiosks`, `concurrentClaimsNeverReturn5xx` · `TmcApplicationTests` · K-04 `kiosk thứ hai online nhận 409…` · `qrSecurity.test.ts` (K-04 giả lập phản hồi 409 của edge, chỉ kiểm kiosk từ chối và không mở cổng; edge trả 409 thật được kiểm ở hai test `TmcApplicationTests` kể trên) |
| C6 | Cùng mã ở 2 kiosk, cả hai offline | Mất LAN/edge, hai kiosk cùng nhận một mã trong ±1 bước | K, C | Cả hai mở cổng (fail-open theo Issue 1, đây là rủi ro R1). Hai sự kiện mang cùng `(employeeId, qrTimeStep, nonce)`; khi đồng bộ, core ghi audit `ATTENDANCE_CODE_REUSED` nêu cả hai kiosk | Đạt | K-04 `hai kiosk cùng offline…` · `qrSecurity.test.ts` · `sameCodeGrantedAtTwoKiosksIsAudited` · `TmcApplicationTests` |
| C7 | Kiosk A offline, kiosk B còn LAN | A cho qua offline (sự kiện đã lên edge); kẻ chụp mã dùng ở B trong ±1 bước | E, C | Theo hợp đồng hiện tại B claim 201 (edge chỉ đối chiếu claim, không đối chiếu sự kiện offline). Core ghi audit `ATTENDANCE_CODE_REUSED` với cả hai kiosk (rủi ro R2) | Đạt | E-08 `offlineGrantThenOnlineClaimAtSecondKioskIsOnlyDetectedAtCore` · `QrSecurityTests` |
| C8 | Kiosk bị thu hồi | Admin `POST /api/admin/kiosks/{id}/revoke`; kiosk (hoặc ai giữ API key của nó) tiếp tục gọi API | C, E, K | Core ghi `KIOSK_REVOKE` vào audit, ảnh chụp tới edge; mọi `/api/kiosk/**` trả 403 `kiosk-revoked` (đọc cấu hình, claim, gửi sự kiện). Kiosk ngừng quét, đánh dấu bền qua tải lại trang, giữ outbox. Mã không bị "đốt" | Đạt | `kioskRevokedAtCoreIsBlockedAtEdge`, `kioskEndpointsUseApiKey` · `TmcApplicationTests` · E-05 `revokedKioskCannotClaimOrUploadEvents` · `QrSecurityTests` · `kiosk-revoked → ngừng quét, đánh dấu cấu hình`, `403 kiosk-revoked → ngừng quét, còn sau khi tải lại` · `scan.test.ts` · `kiosk bị thu hồi thì dừng và giữ outbox` · `outbox.test.ts` · `kiosk đã bị thu hồi: không gửi events:batch…` · `runtime.test.ts` |
| C9 | Nhân viên bị thu hồi | Nhân viên đã nghỉ việc dùng mã còn trong ±1 bước | C, E, K | Core đổi `status = REVOKED` → ảnh chụp → `edge.revoked_employee` → claim 403 `employee-revoked`; `/api/kiosk/revocations` có id đó; kiosk offline từ chối theo danh sách đã cache; kiosk vẫn quét tiếp cho người khác | Đạt | Vector `employee-revoked` · `verifyQr.test.ts`, `QrVectorsTest` · `employee-revoked không làm kiosk ngừng quét` · `scan.test.ts` · `revokedEmployeeGets403ButKioskKeepsWorking` · `TmcApplicationTests` · E-06 `employeeRevokedAtCoreIsBlockedAtEdge` · `QrSecurityTests` |
| C10 | `keyVersion` lạ, bị thu hồi hoặc ngoài cửa sổ | Mã ghi `keyVersion` không có trong keyset; khóa `REVOKED`; khóa có trong `revokedKeyVersions` dù keyset cache còn ghi `ACTIVE`; khóa đã bị xoay ra khỏi keyset; ký ngoài `notBefore…notAfter` | K, E, C | `key-unknown` ở cả kiosk và edge. Thu hồi khóa đang `ACTIVE` ở core: trước thu hồi claim 201, sau khi ảnh chụp tới edge claim 400 `key-unknown`, sự kiện GRANTED bị `rejected`, `revokedKeyVersions` có khóa đó | Đạt | Vector `unknown-key-version`, `revoked-key-version`, `key-after-not-after`, `key-before-not-before` · `verifyQr.test.ts`, `QrVectorsTest` · `scanClaimRejectsBadCodesWithExactSlug` · `TmcApplicationTests` · K-05 (2 test) · `qrSecurity.test.ts` · E-07 `keyVersionRevokedAtCoreIsRejectedAtEdge` · `QrSecurityTests` |
| C11 | Lộ `X-Kiosk-Key`, giả sự kiện GRANTED | Có API key, gửi `events:batch` với mã đã sửa hoặc trường lệch với `code` | E | Sự kiện GRANTED có chữ ký sai → `rejected` `signature-invalid`; trường lệch → `validation-failed`; key sai → 401 | Đạt | `eventBatchIsIdempotentAndReachesCore`, `kioskEndpointsUseApiKey` · `TmcApplicationTests` |
| C12 | Lộ `X-Kiosk-Key` + một mã thật chụp được | Gửi sự kiện GRANTED đúng chữ ký nhưng `scannedAt` cách xa `qrTimeStep × 30 s` (ví dụ 10 giờ sau) | E | (Đề xuất) `rejected` `validation-failed` khi `scannedAt` lệch quá vài bước so với giờ ký | **Không đạt**: edge trả `accepted` | E-09 `grantedEventWithScannedAtFarFromQrTimeStepIsRejected` (`@Disabled`) · `QrSecurityTests`. Xem phát hiện **F1** |
| C13 | Kiosk offline lâu với danh sách thu hồi cũ | Kiosk mất kết nối hơn `maxConfigAge` (24 giờ) | K | Từ chối mọi lượt quét (`config-stale`), không xác minh; đúng 24 giờ vẫn dùng được | Đạt | `cấu hình quá cũ → từ chối mọi lượt quét, không xác minh`, `cũ hơn 24 giờ → config-stale; đúng 24 giờ vẫn dùng được` · `scan.test.ts` |
| C14 | Mã sai định dạng, phiên bản lạ | Quét chuỗi QR lạ, tiền tố `v2`, thiếu phần, sai độ dài, có padding | K, E | Kiosk `qr-malformed`, chỉ gọi `/reject`, không tạo sự kiện, không claim. Edge: không khớp regex → 400 `validation-failed`; khớp regex nhưng giải sai → `qr-malformed` | Đạt | Vector `malformed-*` (7 trên 8 case; `malformed-noncanonical-base64` tính ở C4 vì đó là chữ ký viết lại) · `verifyQr.test.ts`, `QrVectorsTest` · `mã sai định dạng → chỉ gọi reject…` · `scan.test.ts` · `scanClaimIsValidated`, `scanClaimRejectsBadCodesWithExactSlug` · `TmcApplicationTests` |

Tổng: 14 ca, 13 đạt, 1 không đạt (C12, phát hiện F1). C6 và C7 đạt theo nghĩa hệ thống làm đúng thiết kế, nhưng cổng vẫn mở hai lần; đó là rủi ro còn lại R1, R2 ở mục 3.

## 3. Rủi ro còn lại

Các rủi ro dưới đây đã biết và được chấp nhận cho M2. Mục 13 của báo cáo nên nêu rõ, cùng biện pháp giảm nhẹ.

**R1. Hai kiosk cùng offline nhận cùng một mã (C6).** Khi mất LAN hoặc edge, kiosk quyết định theo bước 1–5 và cache nonce cục bộ. Cache nonce là của từng kiosk, nên người cầm ảnh chụp màn hình QR có thể qua một kiosk khác trong cửa sổ ±1 bước, tối đa khoảng 90 giây. Giới hạn bởi: cửa sổ thời gian; mỗi kiosk không nhận một mã hai lần (C3); kiosk ngừng quét nếu cấu hình cũ hơn 24 giờ (C13); core ghi audit `ATTENDANCE_CODE_REUSED` khi đồng bộ để bảo vệ xử lý (UC-21). Tùy chọn "từ chối khi offline" cho cổng nhạy cảm có trong `qr-format.md` nhưng chưa hiện thực.

**R2. Kiosk A offline, kiosk B online (C7).** `edge.scan_claim` chỉ chứa claim của kiosk online. Sự kiện GRANTED mà A ghi offline, kể cả khi đã lên edge, không chặn được claim ở B. Phát hiện ở core như R1. Có thể thu hẹp: khi edge nhận sự kiện GRANTED offline thì ghi thêm vào `edge.scan_claim` (`ON CONFLICT DO NOTHING`), để claim sau đó trả 409. Việc này đổi hợp đồng `scan-claims`, cần nhóm quyết định; T49 không sửa.

**R3. Chụp màn hình QR khi LAN còn.** Bước 6 chặn lượt dùng thứ hai, nhưng không biết ai cầm điện thoại. Nếu người chụp quét trước, người thật bị 409 và phải đợi mã mới (30 giây). Hệ thống không phân biệt được người, phải nhờ bảo vệ hoặc camera; ngoài phạm vi M2.

**R4. Danh sách thu hồi cũ khi offline.** Trong tối đa `maxConfigAge` (24 giờ), kiosk offline dùng danh sách thu hồi đã cache. Nhân viên bị thu hồi trong khoảng đó vẫn qua được bằng mã còn trong ±1 bước. Khi T42 xong, core không phát mã mới cho nhân viên bị thu hồi (chờ kiểm, mục 4), nên rủi ro chỉ còn với mã cuối cùng đã phát. Edge cũng không kiểm lại danh sách thu hồi với sự kiện GRANTED ghi offline: core nhận và lưu sự kiện; đối chiếu là việc của bảo vệ xử lý.

**R5. API key kiosk nằm trong bundle JS (giới hạn đã biết).** Kiosk gửi `X-Kiosk-Key` lấy từ biến build `VITE_KIOSK_KEY` (`import.meta.env.VITE_KIOSK_KEY`, PR #97 của T41, chưa merge). Vite thay `import.meta.env.VITE_*` bằng giá trị thật lúc build, nên key nằm nguyên văn trong bundle JS; ai mở được trang kiosk trong LAN đều đọc được. Chấp nhận cho demo. Kích hoạt kiosk bằng mã dùng một lần (UC-10) chưa hiện thực. Người có key làm được:

- đọc keyset và danh sách thu hồi (thông tin công khai với kiosk);
- gửi sự kiện DENIED tùy ý (edge nhận mà không xác minh, theo thiết kế để giữ bằng chứng tấn công), làm nhiễu audit;
- gọi `scan-claims` với mã chụp được để "đốt" mã trước người thật (từ chối dịch vụ trong ±1 bước);
- kết hợp với một mã thật chụp được: gửi sự kiện GRANTED với `scannedAt` tùy ý (phát hiện F1).

Người có key không giả được sự kiện GRANTED nếu không có mã thật do core ký (C11). Khi phát hiện lộ key, admin thu hồi kiosk (C8) và cấp key mới. Khi triển khai thật: UC-10 cấp key riêng cho từng thiết bị lúc kích hoạt, lưu trong storage của thiết bị, không nhúng vào bundle.

## 4. Ca chờ T42

Các ca này cần core phát mã thật (`GET /api/qr/current`), đăng nhập và `GET /api/kiosk/keys`. W1–W4 chạy ngày 28/11/2026 trên nhánh của PR #124 (`main` sau PR #121 cộng ba test W2–W4), theo hai cách:

- Test tự động (Testcontainers) trong `QrSecurityTests` và `TmcApplicationTests`. Core ký bằng khóa test sinh lúc chạy (`QrTestKeys`, keyVersion 3), giống cấu hình của `TmcApplicationTests`.
- Chạy tay trên stack Docker Compose theo đúng phụ lục chạy demo: tạo khóa bằng `scripts/generate-qr-signing-key.java`, `INSERT` public key, restart backend, rồi gọi API qua proxy HTTPS (`https://localhost`) bằng `curl`.

| # | Ca | Lớp | Mong đợi | Thực tế | Bằng chứng |
|---|---|---|---|---|---|
| W1 | Nhân viên bị thu hồi không lấy được mã mới, không đăng nhập được | C | `GET /api/qr/current` 403 (hoặc phiên bị hủy); đăng nhập bị từ chối | Đạt. Phiên đang mở gọi `GET /api/qr/current` sau khi thu hồi: 403 `employee-revoked`. Đăng nhập của nhân viên đã thu hồi: 403 `employee-revoked`. Trên Docker, E900 của seed demo không có tài khoản nên đăng nhập trả 401 `unauthenticated`, cũng không lấy được mã | `TmcApplicationTests.currentQrIsSignedAndNotCachedAndStopsAfterRevocation`, `revokedEmployeeCannotLogin` (có từ T42) |
| W2 | Xoay khóa end-to-end | C, E, K | Core ký bằng `keyVersion` mới; kiosk tải keyset qua `GET /api/kiosk/keys` (ETag/304); mã ký bằng khóa `RETIRED` vẫn qua tới `notAfter`; thu hồi khóa → kiosk nhận `revokedKeyVersions` và chặn cả khi offline | Đạt. Edge/kiosk (tự động): thêm khóa 9 ACTIVE, chuyển khóa 8 sang RETIRED → `If-None-Match` với ETag cũ trả 200 và keyset mới (8 RETIRED, 9 ACTIVE); mã của khóa 8 và khóa 9 đều claim 201; thu hồi khóa 8 → claim 400 `key-unknown`, `revokedKeyVersions` có 8. Core (Docker): tạo khóa 2, `INSERT`, chuyển khóa 1 sang RETIRED, đổi `TMC_QR_KEY_VERSION=2` và `TMC_QR_PRIVATE_KEY_PATH` trong `.env`, `docker compose up -d backend` → `GET /api/qr/current` trả `keyVersion: 2`; mã keyVersion 1 lấy trước khi đổi vẫn claim 201. Kiosk chặn khóa bị thu hồi khi offline đã kiểm ở K-05 | `QrSecurityTests.keyRotationReachesKioskKeysetAndRetiredKeyStillVerifies`; chạy tay trên Docker |
| W3 | Mã do core phát đi được qua kiosk và edge | C, E, K | Mã từ `GET /api/qr/current` qua bước 1–6; hai lần gọi trong cùng bước 30 s ra nonce khác nhau (CSPRNG) hoặc cùng mã theo thiết kế của T42; `expiresAt` khớp `timeStep` | Đạt. Hai lần gọi liền nhau ra nonce khác nhau (CSPRNG). `expiresAt` = (`timeStep` + 1) × 30 s. Có `Cache-Control: no-store`. Mã claim ở edge 201, claim lần hai 409 `code-already-used`, sự kiện GRANTED của mã được edge xác minh lại (`accepted`) và lên `core.attendance_event` với đúng `kiosk_id`, `employee_id`. Trên Docker cho kết quả giống hệt (kiosk `BD-K01`, nhân viên E001). Bước quét bằng camera của kiosk nằm ở W5 | `QrSecurityTests.coreIssuedCodePassesEdgeAndReachesCore`; chạy tay trên Docker |
| W4 | `GET /api/kiosk/keys` không lộ khóa riêng | E | Chỉ có public key 32 byte, không có trường seed/PKCS#8 | Đạt. Mỗi phần tử có đúng sáu trường `keyVersion`, `alg`, `publicKey`, `notBefore`, `notAfter`, `status`; `publicKey` giải mã ra đúng 32 byte, nên không có trường khóa riêng/seed/PKCS#8 nào. Trên Docker: một khóa, đúng sáu trường, `If-None-Match` với ETag đang dùng trả 304 | `QrSecurityTests.kioskKeysetContainsOnlyRaw32BytePublicKeys`; `TmcApplicationTests.kioskEndpointsUseApiKey` |
| W5 | Demo thật: chụp màn hình QR rồi đưa lại vào kiosk | K, E | Một kiosk, ảnh chụp màn hình thay cho điện thoại thứ hai: như C2 khi LAN còn; như C3 khi tắt backend (`docker compose stop backend`) | Đạt (chạy tay 28/11, Android, stack từ clone mới). W5a: ảnh chụp mã vừa dùng, LAN còn → `code-already-used`, cổng không mở. W5b: ảnh để quá 90 s → `qr-expired`. W5c: dùng lại mã khi backend tắt → bị từ chối, cổng không mở; bật lại thì bước đó chỉ một dòng GRANTED. W5d: QR không do hệ thống phát → sai định dạng, core không có dòng mới. W5c bị từ chối vì `qr-expired` (ảnh đưa vào sau cửa sổ ±1 bước) nên chưa cho thấy cache nonce khi offline; cơ chế đó có test tự động C3. Muốn thấy bước `code-already-used` ở W5a phải quay camera đi hơn 10 s, vì trong 10 s kiosk chỉ báo "Bạn vừa chấm công" (chống quét lặp, không tạo sự kiện) | Comment kết quả nhóm C của TV6 ở issue #51; Mục 14, Bảng `tab:impl-t49-w5`; ảnh/video trong Drive chung |

Trích kết quả chạy tay trên Docker (28/11/2026, `curl` qua `https://localhost` và `http://localhost:8080`):

```text
# W3: đăng nhập E001 → GET /api/qr/current → claim → batch → core
cache-control: no-store
nonce1 96e13db53effc2dd   nonce2 1fe856ca9257d516
{"kioskId":"BD-K01","gateId":"BD-G01",...}                       claim 201
{"type":"https://tmc.example/problems/code-already-used",...}   claim-again 409
{"accepted":["41c7a344-..."],"duplicates":[],"rejected":[]}     batch 200
core.attendance_event: BD-K01 100001
GET /api/kiosk/keys với If-None-Match = ETag hiện tại          304
# W2 phía core: thêm khóa 2, khóa 1 → RETIRED, TMC_QR_KEY_VERSION=2, docker compose up -d backend
trước: "keyVersion":1     sau: "keyVersion":2
keyset: 1 RETIRED, 2 ACTIVE
mã keyVersion 1 lấy trước khi đổi                               claim 201
```

Ghi chú khi chạy tay trên Linux: script tạo khóa đặt file khóa riêng quyền `0600`, chủ là user của máy (uid 1000). Container backend chạy bằng user `tmc` (uid 999) nên không đọc được, `GET /api/qr/current` trả 500 (`AccessDeniedException` trong log). Trên Windows (máy demo) script không đặt quyền POSIX nên không gặp. macOS chưa thử. Cách xử lý ghi ở mục Sự cố thường gặp của `code/infra/README.md`.

## 5. Phát hiện

**F1. `scannedAt` của sự kiện GRANTED không bị ràng với giờ ký của mã.** Mức: trung bình (cần cả API key kiosk lẫn một mã thật).

- Chỗ: `IngestEventBatch.check` (`code/backend/.../attendance/application/IngestEventBatch.java`). Edge xác minh chữ ký và bốn trường `employeeId`, `qrTimeStep`, `keyVersion`, `nonce`, cố ý bỏ qua cửa sổ thời gian vì sự kiện offline có thể tới muộn. Nhưng `scannedAt` (do kiosk khai) không được so với `qrTimeStep × 30 s`.
- Tái hiện: lấy API key kiosk (R5) và một mã thật (chụp màn hình QR của đồng nghiệp, kể cả mã cũ trong năm hiệu lực của khóa). Gửi `POST /api/kiosk/events:batch` một sự kiện GRANTED đúng bốn trường của mã, `scannedAt` = 10 giờ sau, `recordedOffline: true`. Edge trả `accepted`, sự kiện lên `core.attendance_event`. Core không cảnh báo nếu mã đó chưa từng được dùng ở cổng.
- Hệ quả: chấm công hộ từ xa với giờ tùy chọn, không cần có mặt ở cổng.
- Test: `QrSecurityTests.grantedEventWithScannedAtFarFromQrTimeStepIsRejected`, đang `@Disabled`. Bỏ `@Disabled` thì test fail với `No value at JSON path "$.rejected[0].eventId"` (sự kiện vào `accepted`).
- Đề xuất (cần nhóm quyết định, sửa `docs/api/openapi.yaml` và `qr-format.md` trước rồi mới sửa code): edge từ chối GRANTED khi `|scannedAt − qrTimeStep × 30 s|` vượt ngưỡng lệch đồng hồ (ví dụ 2 bước = 60 s). Sự kiện offline tới muộn vẫn qua, vì `scannedAt` là giờ quét chứ không phải giờ gửi. Lấy `qrTimeStep × 30 s` làm giờ chấm công thay cho `scannedAt` cũng là một cách.
