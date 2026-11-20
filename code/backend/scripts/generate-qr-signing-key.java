import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;

public class GenerateQrSigningKey {

    private static final byte[] ED25519_SPKI_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("Usage: java generate-qr-signing-key.java <key-version> <private-key-pkcs8-path>");
            System.exit(2);
        }

        int keyVersion = Integer.parseInt(args[0]);
        if (keyVersion < 1 || keyVersion > 0xFFFF) {
            throw new IllegalArgumentException("key-version must be in the range 1..65535");
        }

        Path privateKeyPath = Path.of(args[1]).toAbsolutePath().normalize();
        Path parent = privateKeyPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Files.write(privateKeyPath, pair.getPrivate().getEncoded(), StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE);
        try {
            Files.setPosixFilePermissions(privateKeyPath,
                    Set.of(java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                            java.nio.file.attribute.PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException ex) {
            System.err.println("This filesystem does not support POSIX permissions; protect the file with OS ACLs.");
        }

        byte[] encodedPublicKey = pair.getPublic().getEncoded();
        if (encodedPublicKey.length != ED25519_SPKI_PREFIX.length + 32
                || !Arrays.equals(Arrays.copyOf(encodedPublicKey, ED25519_SPKI_PREFIX.length),
                        ED25519_SPKI_PREFIX)) {
            throw new IllegalStateException("Unexpected Ed25519 SubjectPublicKeyInfo encoding.");
        }
        String publicKeyHex = HexFormat.of().formatHex(
                Arrays.copyOfRange(encodedPublicKey, ED25519_SPKI_PREFIX.length, encodedPublicKey.length));

        System.out.println("Private key saved to: " + privateKeyPath);
        System.out.println("Run this SQL once after Flyway creates core.signing_key:");
        System.out.printf("""
                INSERT INTO core.signing_key
                    (key_version, alg, public_key, status, not_before, not_after)
                VALUES (%d, 'Ed25519', decode('%s', 'hex'), 'ACTIVE', now() - interval '1 minute',
                        now() + interval '365 days');
                %n""", keyVersion, publicKeyHex);
    }
}
