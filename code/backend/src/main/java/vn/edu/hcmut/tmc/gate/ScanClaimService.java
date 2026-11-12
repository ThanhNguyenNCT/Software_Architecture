package vn.edu.hcmut.tmc.gate;

import java.sql.Timestamp;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.qr.QrCheck;
import vn.edu.hcmut.tmc.qr.QrCodeVerifier;
import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.problem.ProblemException;
import vn.edu.hcmut.tmc.shared.problem.ProblemTypes;
import vn.edu.hcmut.tmc.shared.security.KioskPrincipal;

/**
 * Chống dùng lại một mã QR giữa các kiosk (T43). Hợp đồng: docs/api/openapi.yaml, scan-claims.
 * <ol>
 *   <li>{@code gateId} phải là cổng của kiosk (lấy từ X-Kiosk-Key) → không thì 400 validation-failed.</li>
 *   <li>Xác minh {@code code} bước 1–4 bằng {@code edge.public_key} và đồng hồ edge: lỗi → 400 với đúng slug
 *       (qr-malformed, key-unknown, signature-invalid, qr-expired). Chỉ dùng các trường giải từ {@code code},
 *       không tin trường nào khác của kiosk.</li>
 *   <li>Nhân viên trong {@code edge.revoked_employee} → 403 employee-revoked (kiosk từ chối nhưng vẫn quét
 *       tiếp; khác 403 kiosk-revoked của bộ lọc X-Kiosk-Key).</li>
 *   <li>{@code INSERT ... ON CONFLICT (employee_id, time_step, nonce) DO NOTHING RETURNING}. Đã có claim:
 *       201 trả claim gốc CHỈ KHI cùng {@code kiosk_id} và cùng {@code event_id} (kiosk thử lại sau timeout);
 *       lệch một trong hai → 409 code-already-used kèm {@code firstKioskId}, {@code firstClaimedAt}.</li>
 * </ol>
 * Hai claim cùng mã chạy đồng thời: ON CONFLICT làm request sau chờ request trước commit rồi đọc claim đã có,
 * nên xung đột luôn ra 409, không bao giờ thành 500 (kiosk coi 502/503/504 là offline và sẽ mở cổng).
 */
@Service
@Profile(Profiles.EDGE)
class ScanClaimService {

    private final JdbcClient jdbc;
    private final QrCodeVerifier verifier;

    ScanClaimService(JdbcClient jdbc, QrCodeVerifier verifier) {
        this.jdbc = jdbc;
        this.verifier = verifier;
    }

    ScanClaim claim(ScanClaimRequest request, KioskPrincipal kiosk) {
        if (!request.gateId().equals(kiosk.gateId())) {
            throw new ProblemException(ProblemTypes.VALIDATION_FAILED,
                    "gateId " + request.gateId() + " không phải cổng của kiosk " + kiosk.kioskId() + ".");
        }
        QrCheck qr = verifier.verify(request.code());
        if (!qr.valid()) {
            throw new ProblemException(qr.problem(), ProblemTypes.title(qr.problem()) + ".");
        }
        if (isRevoked(qr.employeeId())) {
            throw new ProblemException(ProblemTypes.EMPLOYEE_REVOKED,
                    "Nhân viên " + qr.employeeId() + " đã bị thu hồi quyền ra vào.");
        }

        Optional<ScanClaim> created = jdbc.sql("""
                INSERT INTO edge.scan_claim (event_id, employee_id, time_step, nonce, key_version, kiosk_id, gate_id)
                VALUES (:eventId, :employeeId, :timeStep, :nonce, :keyVersion, :kioskId, :gateId)
                ON CONFLICT (employee_id, time_step, nonce) DO NOTHING
                RETURNING kiosk_id, gate_id, claimed_at
                """)
                .param("eventId", request.eventId())
                .param("employeeId", qr.employeeId())
                .param("timeStep", qr.timeStep())
                .param("nonce", qr.nonce())
                .param("keyVersion", qr.keyVersion())
                .param("kioskId", kiosk.kioskId())
                .param("gateId", kiosk.gateId())
                .query((rs, n) -> new ScanClaim(rs.getString("kiosk_id"), rs.getString("gate_id"),
                        rs.getObject("claimed_at", Timestamp.class).toInstant()))
                .optional();
        if (created.isPresent()) {
            return created.get();
        }

        ExistingClaim first = jdbc.sql("""
                SELECT event_id, kiosk_id, gate_id, claimed_at FROM edge.scan_claim
                WHERE employee_id = :employeeId AND time_step = :timeStep AND nonce = :nonce
                """)
                .param("employeeId", qr.employeeId())
                .param("timeStep", qr.timeStep())
                .param("nonce", qr.nonce())
                .query((rs, n) -> new ExistingClaim(rs.getObject("event_id", UUID.class),
                        new ScanClaim(rs.getString("kiosk_id"), rs.getString("gate_id"),
                                rs.getObject("claimed_at", Timestamp.class).toInstant())))
                .single();
        if (first.eventId().equals(request.eventId()) && first.claim().kioskId().equals(kiosk.kioskId())) {
            return first.claim();
        }
        throw new ProblemException(ProblemTypes.CODE_ALREADY_USED,
                "Mã đã được dùng tại kiosk " + first.claim().kioskId() + ".",
                Map.of("firstKioskId", first.claim().kioskId(),
                        "firstClaimedAt", first.claim().claimedAt().toString()));
    }

    private boolean isRevoked(long employeeId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM edge.revoked_employee WHERE employee_id = :id)")
                .param("id", employeeId)
                .query(Boolean.class)
                .single();
    }

    private record ExistingClaim(UUID eventId, ScanClaim claim) {
    }
}
