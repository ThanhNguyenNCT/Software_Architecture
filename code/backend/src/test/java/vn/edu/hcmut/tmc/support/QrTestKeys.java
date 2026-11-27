package vn.edu.hcmut.tmc.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Arrays;
import java.util.Base64;

/** Khóa Ed25519 dùng riêng trong test; mỗi JVM tự sinh một cặp, không dùng khóa vector/deploy. */
public final class QrTestKeys {

    private static final KeyPair KEY_PAIR = generateKeyPair();
    private static final Path PRIVATE_KEY_FILE = writePrivateKey(KEY_PAIR);

    private QrTestKeys() {
    }

    public static String privateKeyPath() {
        return PRIVATE_KEY_FILE.toString();
    }

    public static java.security.PublicKey publicKey() {
        return KEY_PAIR.getPublic();
    }

    public static byte[] rawPublicKey() {
        byte[] encoded = KEY_PAIR.getPublic().getEncoded();
        return Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
    }

    public static String publicKeyBase64() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(rawPublicKey());
    }

    private static KeyPair generateKeyPair() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (GeneralSecurityException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private static Path writePrivateKey(KeyPair pair) {
        try {
            Path file = Files.createTempFile("tmc-qr-test-", ".pk8");
            Files.write(file, pair.getPrivate().getEncoded());
            file.toFile().deleteOnExit();
            return file;
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }
}
