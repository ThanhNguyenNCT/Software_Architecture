package vn.edu.hcmut.tmc.qr.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Chạy toàn bộ docs/api/test-vectors/qr-v1.json (hợp đồng T39). Bước 1–4 do {@link QrVerifier}; bước 5
 * (thu hồi nhân viên) dùng {@code revocations} của file vector, như kiosk và edge làm.
 */
class QrVectorsTest {

    private static final Path VECTORS = Path.of("..", "..", "docs", "api", "test-vectors", "qr-v1.json");
    private static final Base64.Decoder B64URL = Base64.getUrlDecoder();

    private static final JsonNode ROOT = read();
    private static final Map<Integer, PublicKeyRecord> KEYS = keys();
    private static final KeySet KEY_SET = v -> Optional.ofNullable(KEYS.get(v));

    @TestFactory
    Stream<DynamicTest> everyVectorGivesExpectedResult() {
        Set<Long> revokedEmployees = new HashSet<>();
        ROOT.get("revocations").get("revokedEmployeeIds").forEach(n -> revokedEmployees.add(n.asLong()));
        QrVerifier verifier = new QrVerifier(KEY_SET);

        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode c : ROOT.get("cases")) {
            tests.add(DynamicTest.dynamicTest(c.get("id").asString(), () -> {
                QrVerifier.Result r = verifier.verify(c.get("code").asString(), c.get("nowTimeStep").asLong());
                String problem = r.problem();
                if (problem == null && revokedEmployees.contains(r.payload().employeeId())) {
                    problem = "employee-revoked";
                }
                JsonNode expected = c.get("expected");
                String expectedProblem = expected.get("problem").isNull() ? null : expected.get("problem").asString();
                assertThat(problem).as(c.get("description").asString()).isEqualTo(expectedProblem);
                assertThat(problem == null).isEqualTo(expected.get("valid").asBoolean());

                JsonNode decoded = c.get("decoded");
                if (decoded != null && !decoded.isNull()) {
                    QrPayload p = QrCodec.decode(c.get("code").asString()).payload();
                    assertThat(p.employeeId()).isEqualTo(decoded.get("employeeId").asLong());
                    assertThat(p.timeStep()).isEqualTo(decoded.get("timeStep").asLong());
                    assertThat(p.keyVersion()).isEqualTo(decoded.get("keyVersion").asInt());
                    assertThat(QrCodec.nonceToString(p.nonce())).isEqualTo(decoded.get("nonce").asString());
                }
            }));
        }
        assertThat(tests).hasSize(22);
        return tests.stream();
    }

    /** Ed25519 tất định: ký lại payload của vector hợp lệ bằng khóa test phải ra đúng chuỗi mã đó. */
    @Test
    void encodeReproducesValidVectorExactly() throws Exception {
        JsonNode c = caseById("valid-current-step");
        JsonNode d = c.get("decoded");
        QrPayload payload = new QrPayload(d.get("employeeId").asLong(), d.get("timeStep").asLong(),
                d.get("keyVersion").asInt(), B64URL.decode(d.get("nonce").asString()));

        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(privateKey(1));
        signer.update(QrCodec.signingInput(payload));

        assertThat(QrCodec.encode(payload, signer.sign())).isEqualTo(c.get("code").asString());
    }

    @Test
    void encodedCodeMatchesContractRegexAndLength() throws Exception {
        String code = caseById("valid-current-step").get("code").asString();
        assertThat(code).hasSize(vn.edu.hcmut.tmc.shared.QrCodeFormat.LENGTH)
                .matches(vn.edu.hcmut.tmc.shared.QrCodeFormat.PATTERN);
    }

    @Test
    void decodeRejectsNullAndEmptyParts() {
        assertThatThrownBy(() -> QrCodec.decode(null)).isInstanceOf(MalformedQrException.class);
        assertThatThrownBy(() -> QrCodec.decode("v1..")).isInstanceOf(MalformedQrException.class);
        assertThatThrownBy(() -> QrCodec.decode("v1.a.b.c")).isInstanceOf(MalformedQrException.class);
    }

    @Test
    void retiredKeyBoundariesAreInclusive() {
        PublicKeyRecord k = KEYS.get(3);
        long first = Math.floorDiv(k.notBefore().getEpochSecond(), TimeStep.SECONDS);
        long last = Math.floorDiv(k.notAfter().getEpochSecond(), TimeStep.SECONDS);
        assertThat(k.usableFor(first)).isTrue();
        assertThat(k.usableFor(last)).isTrue();
        assertThat(k.usableFor(last + 1)).isFalse();
        assertThat(KEYS.get(2).usableFor(first + 100_000)).as("REVOKED").isFalse();
    }

    private static PrivateKey privateKey(int keyVersion) throws Exception {
        for (JsonNode k : ROOT.get("keys")) {
            if (k.get("keyVersion").asInt() == keyVersion) {
                String pem = k.get("privateKeyPkcs8Pem").asString()
                        .replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
                return KeyFactory.getInstance("Ed25519")
                        .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
            }
        }
        throw new IllegalArgumentException("không có khóa " + keyVersion);
    }

    private static JsonNode caseById(String id) {
        for (JsonNode c : ROOT.get("cases")) {
            if (c.get("id").asString().equals(id)) {
                return c;
            }
        }
        throw new IllegalArgumentException(id);
    }

    private static Map<Integer, PublicKeyRecord> keys() {
        Map<Integer, PublicKeyRecord> map = new HashMap<>();
        for (JsonNode k : ROOT.get("keys")) {
            int v = k.get("keyVersion").asInt();
            map.put(v, new PublicKeyRecord(v, B64URL.decode(k.get("publicKey").asString()),
                    k.get("status").asString(), Instant.parse(k.get("notBefore").asString()),
                    Instant.parse(k.get("notAfter").asString())));
        }
        return map;
    }

    private static JsonNode read() {
        try {
            return JsonMapper.builder().build().readTree(Files.readString(VECTORS));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("không đọc được " + VECTORS.toAbsolutePath(), e);
        }
    }
}
