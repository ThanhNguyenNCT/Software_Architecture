package vn.edu.hcmut.tmc.qr.api;

import java.time.Instant;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.edu.hcmut.tmc.qr.application.ListPublicKeys;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Device API: kiosk tải public key để tự xác minh QR khi mất mạng. Hỗ trợ ETag/If-None-Match
 * (T42: tính ETag từ danh sách key, trả 304 khi khớp). Xác thực: X-Kiosk-Key (module gate).
 */
@RestController
@Profile(Profiles.EDGE)
class KioskKeysController {

    private final ListPublicKeys listPublicKeys;

    KioskKeysController(ListPublicKeys listPublicKeys) {
        this.listPublicKeys = listPublicKeys;
    }

    @GetMapping("/api/kiosk/keys")
    KeysResponse keys() {
        List<KeyDto> keys = listPublicKeys.list().stream()
                .map(k -> new KeyDto(k.keyVersion(), k.alg(), k.publicKey(), k.notBefore(), k.notAfter(), k.status()))
                .toList();
        return new KeysResponse(keys);
    }

    record KeysResponse(List<KeyDto> keys) {
    }

    record KeyDto(int keyVersion, String alg, String publicKey, Instant notBefore, Instant notAfter, String status) {
    }
}
