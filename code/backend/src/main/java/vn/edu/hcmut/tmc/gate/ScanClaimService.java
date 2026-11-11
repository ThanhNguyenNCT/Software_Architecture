package vn.edu.hcmut.tmc.gate;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.security.KioskPrincipal;

/**
 * Chống dùng lại một mã QR giữa các kiosk: {@code INSERT INTO edge.scan_claim ... ON CONFLICT
 * (employee_id, time_step, nonce) DO NOTHING}. Cùng kiosk gửi lại -> 201 (idempotent); kiosk khác
 * -> 409 code-already-used kèm {@code firstKioskId}, {@code firstClaimedAt}.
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
