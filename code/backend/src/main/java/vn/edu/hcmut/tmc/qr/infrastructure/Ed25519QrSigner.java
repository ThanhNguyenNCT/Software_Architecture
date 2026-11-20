package vn.edu.hcmut.tmc.qr.infrastructure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.qr.domain.QrSigner;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Adapter ký Ed25519 bằng JDK ({@code Signature.getInstance("Ed25519")}). Khóa riêng đọc từ file
 * PKCS#8 tại {@code tmc.qr.private-key-path} (mount qua volume, không commit, không lưu DB).
 */
@Component
@Profile(Profiles.CORE)
class Ed25519QrSigner implements QrSigner {

    private final QrProperties properties;
    private volatile PrivateKey privateKey;

    Ed25519QrSigner(QrProperties properties) {
        this.properties = properties;
    }

    @Override
    public int currentKeyVersion() {
        return properties.keyVersion();
    }

    @Override
    public byte[] sign(byte[] signingInput) {
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(privateKey());
            signature.update(signingInput);
            return signature.sign();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Không thể ký mã QR bằng Ed25519.", ex);
        }
    }

    private PrivateKey privateKey() {
        PrivateKey cached = privateKey;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (privateKey == null) {
                privateKey = loadPrivateKey();
            }
            return privateKey;
        }
    }

    private PrivateKey loadPrivateKey() {
        String path = properties.privateKeyPath();
        if (path == null || path.isBlank()) {
            throw new IllegalStateException("Cần cấu hình TMC_QR_PRIVATE_KEY_PATH trỏ tới file Ed25519 PKCS#8.");
        }
        try {
            byte[] encoded = Files.readAllBytes(Path.of(path));
            return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(encoded));
        } catch (IOException | GeneralSecurityException ex) {
            throw new IllegalStateException("Không thể đọc hoặc giải mã khóa riêng Ed25519 từ file cấu hình.", ex);
        }
    }
}
