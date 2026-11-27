package vn.edu.hcmut.tmc.qr.api;

import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.edu.hcmut.tmc.identity.EmployeeUserDetails;
import vn.edu.hcmut.tmc.qr.application.IssueQrCode;
import vn.edu.hcmut.tmc.qr.application.IssuedQrCode;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Web portal (điện thoại A) lấy mã QR hiện tại. Quyền: session có vai EMPLOYEE (SecurityConfig). */
@RestController
@Profile(Profiles.CORE)
class QrController {

    private final IssueQrCode issueQrCode;

    QrController(IssueQrCode issueQrCode) {
        this.issueQrCode = issueQrCode;
    }

    @GetMapping("/api/qr/current")
    ResponseEntity<QrCodeResponse> current(@AuthenticationPrincipal EmployeeUserDetails principal) {
        IssuedQrCode qr = issueQrCode.issue(principal.employeeId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new QrCodeResponse(qr.code(), qr.timeStep(), qr.expiresAt(), qr.keyVersion(), qr.serverTime()));
    }
}
