package vn.edu.hcmut.tmc.gate;

import java.security.Principal;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.edu.hcmut.tmc.shared.Profiles;

/** {@code POST /api/admin/kiosks/{kioskId}/revoke}. Quyền: session ADMIN (SecurityConfig). */
@RestController
@Profile(Profiles.CORE)
class AdminKioskController {

    private final KioskAdminService kioskAdmin;

    AdminKioskController(KioskAdminService kioskAdmin) {
        this.kioskAdmin = kioskAdmin;
    }

    @PostMapping("/api/admin/kiosks/{kioskId}/revoke")
    ResponseEntity<Void> revoke(@PathVariable @Size(min = 1, max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$")
            String kioskId, Principal admin) {
        kioskAdmin.revoke(kioskId, admin.getName());
        return ResponseEntity.noContent().build();
    }
}
