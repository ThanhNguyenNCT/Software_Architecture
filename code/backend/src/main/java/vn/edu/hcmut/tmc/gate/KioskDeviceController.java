package vn.edu.hcmut.tmc.gate;

import jakarta.validation.Valid;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.security.KioskPrincipal;

/** Device API của module gate: danh sách thu hồi và claim mã đã quét. Xác thực: X-Kiosk-Key. */
@RestController
@Profile(Profiles.EDGE)
class KioskDeviceController {

    private final RevocationService revocations;
    private final ScanClaimService scanClaims;

    KioskDeviceController(RevocationService revocations, ScanClaimService scanClaims) {
        this.revocations = revocations;
        this.scanClaims = scanClaims;
    }

    @GetMapping("/api/kiosk/revocations")
    Revocations revocations() {
        return revocations.current();
    }

    /**
     * Kiosk chờ tối đa 800 ms; quá hạn, lỗi kết nối hoặc 502/503/504 thì coi như offline và tự quyết
     * (recordedOffline = true). Quy tắc 201/409 và slug lỗi: xem ScanClaimService.
     */
    @PostMapping("/api/kiosk/scan-claims")
    ResponseEntity<ScanClaim> claim(@Valid @RequestBody ScanClaimRequest request,
            @AuthenticationPrincipal KioskPrincipal kiosk) {
        return ResponseEntity.status(HttpStatus.CREATED).body(scanClaims.claim(request, kiosk));
    }
}
