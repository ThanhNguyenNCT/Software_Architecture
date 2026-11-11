package vn.edu.hcmut.tmc.gate;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.security.KioskPrincipal;

/**
 * Chống dùng lại một mã QR (T43). Hợp đồng (docs/api/openapi.yaml, scan-claims):
 * <ol>
 *   <li>Giải {@code request.code()} ra employeeId, timeStep, keyVersion, nonce (không tin trường nào
 *       khác của kiosk). Kiểm chữ ký bằng {@code edge.public_key} (khóa dùng được khi status ACTIVE hoặc
 *       RETIRED và notBefore ≤ timeStep × 30 s ≤ notAfter) và cửa sổ thời gian ±1 bước so với đồng hồ
 *       server, trước khi claim. {@code code} không khớp regex QR v1 -> 400 validation-failed (Bean
 *       Validation, trước khi vào đây). Qua regex nhưng không qua kiểm tra -> {@code ProblemException} 400
 *       với đúng slug: qr-malformed (kể cả base64url không chuẩn, tức mã hóa lại ra chuỗi khác),
 *       key-unknown, signature-invalid, qr-expired. Nhân viên bị thu hồi -> 403 employee-revoked: kiosk
 *       từ chối lần quét này nhưng vẫn quét tiếp. Khác với 403 kiosk-revoked (từ bộ lọc X-Kiosk-Key):
 *       kiosk ngừng quét hẳn.</li>
 *   <li>{@code INSERT INTO edge.scan_claim (event_id, kiosk_id, employee_id, time_step, nonce, ...) ...
 *       ON CONFLICT (employee_id, time_step, nonce) DO NOTHING}.</li>
 *   <li>Đã có claim với cùng khóa: 201 trả lại claim gốc CHỈ KHI cả {@code kiosk_id} và {@code event_id}
 *       khớp claim đã lưu (kiosk thử lại sau timeout). Lệch một trong hai -> 409 code-already-used kèm
 *       {@code firstKioskId}, {@code firstClaimedAt}, kể cả khi cùng kiosk.</li>
 * </ol>
 * TODO(T43): vi phạm UNIQUE {@code scan_claim_once} khi hai claim chạy đồng thời (DuplicateKeyException,
 * nếu không dùng ON CONFLICT) phải đổi thành 409 code-already-used, không bao giờ để lọt thành 500.
 *
 * <p>Kiosk chỉ coi là offline (fail-open) khi timeout 800 ms, lỗi kết nối hoặc 502/503/504; mọi mã khác,
 * kể cả 500, là từ chối (403 kiosk-revoked thì kiosk ngừng quét).
 * Fail-open còn bị giới hạn bởi {@code maxConfigAge} (C8): kiosk không làm mới được key/revocations quá
 * 24 giờ thì từ chối mọi lần quét.
 */
@Service
@Profile(Profiles.EDGE)
class ScanClaimService {

    private final JdbcClient jdbc;

    ScanClaimService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    ScanClaim claim(ScanClaimRequest request, KioskPrincipal kiosk) {
        throw new UnsupportedOperationException("T43");
    }
}
