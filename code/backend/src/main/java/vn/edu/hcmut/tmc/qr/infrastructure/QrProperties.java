package vn.edu.hcmut.tmc.qr.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Cấu hình ký QR ({@code tmc.qr.*}).
 *
 * @param privateKeyPath file PKCS#8 chứa khóa riêng Ed25519 (để trống ở khung T40)
 * @param keyVersion     phiên bản khóa đang ký, phải có dòng tương ứng trong core.signing_key
 */
@ConfigurationProperties("tmc.qr")
record QrProperties(String privateKeyPath, @DefaultValue("1") int keyVersion) {
}
