package vn.edu.hcmut.tmc.gate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SHA-256 (hex, 64 ký tự) của API key kiosk. Key là chuỗi ngẫu nhiên dài nên băm nhanh không
 * salt là đủ và cho phép tra theo chỉ mục; mật khẩu người dùng thì dùng bcrypt.
 */
final class ApiKeyHasher {

    private ApiKeyHasher() {
    }

    static String sha256Hex(String apiKey) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(apiKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
