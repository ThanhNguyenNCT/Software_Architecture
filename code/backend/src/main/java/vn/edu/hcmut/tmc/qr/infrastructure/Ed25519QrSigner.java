package vn.edu.hcmut.tmc.qr.infrastructure;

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

    Ed25519QrSigner(QrProperties properties) {
        this.properties = properties;
    }

    @Override
    public int currentKeyVersion() {
        return properties.keyVersion();
    }

    @Override
    public byte[] sign(byte[] signingInput) {
        // T42: nạp PrivateKey từ properties.privateKeyPath() một lần, Signature.getInstance("Ed25519").
        throw new UnsupportedOperationException("T42");
    }
}
