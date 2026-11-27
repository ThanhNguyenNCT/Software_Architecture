package vn.edu.hcmut.tmc.qr.api;

import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

import vn.edu.hcmut.tmc.qr.application.ListPublicKeys;
import vn.edu.hcmut.tmc.qr.application.PublicKeyView;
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
    ResponseEntity<?> keys(WebRequest request) {
        List<PublicKeyView> publicKeys = listPublicKeys.list();
        String etag = etag(publicKeys);
        if (request.checkNotModified(etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).build();
        }
        List<KeyDto> keys = publicKeys.stream()
                .map(k -> new KeyDto(k.keyVersion(), k.alg(), k.publicKey(), k.notBefore(), k.notAfter(), k.status()))
                .toList();
        return ResponseEntity.ok().eTag(etag).body(new KeysResponse(keys));
    }

    private static String etag(List<PublicKeyView> keys) {
        String canonical = keys.stream()
                .map(key -> key.keyVersion() + "|" + key.alg() + "|" + key.publicKey() + "|"
                        + key.notBefore() + "|" + key.notAfter() + "|" + key.status())
                .collect(Collectors.joining("\n"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return "\"ks-" + Base64.getUrlEncoder().withoutPadding().encodeToString(digest) + "\"";
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 không khả dụng để tạo ETag cho keyset.", ex);
        }
    }

    record KeysResponse(List<KeyDto> keys) {
    }

    record KeyDto(int keyVersion, String alg, String publicKey, Instant notBefore, Instant notAfter, String status) {
    }
}
