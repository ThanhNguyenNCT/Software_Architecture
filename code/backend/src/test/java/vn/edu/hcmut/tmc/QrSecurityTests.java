package vn.edu.hcmut.tmc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigPublisher;
import vn.edu.hcmut.tmc.qr.domain.QrCodec;
import vn.edu.hcmut.tmc.qr.domain.QrPayload;
import vn.edu.hcmut.tmc.qr.domain.TimeStep;
import vn.edu.hcmut.tmc.support.QrTestKeys;
import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * T49 — kiểm thử bảo mật QR ở lớp edge (bằng chứng cho Issue 2 "lộ QR"). Bảng ca kiểm thử và kết quả:
 * {@code docs/testing/t49-bao-mat-qr.md}. Lớp này chỉ thêm các ca chưa có trong {@link TmcApplicationTests};
 * mỗi test ghi mã ca E-xx tương ứng trong bảng.
 *
 * <p>Các ca W1--W4 (chờ T42) dùng mã do core phát thật qua {@code GET /api/qr/current}; core ký bằng khóa
 * test của {@link QrTestKeys} ở keyVersion 3, giống {@link TmcApplicationTests}.
 *
 * <p>Dùng chung cặp container PostgreSQL + RabbitMQ Testcontainers với {@link TmcApplicationTests} (container
 * tĩnh, không cổng cố định) nhưng là một Spring context riêng: mỗi lớp khai báo {@code @DynamicPropertySource}
 * của mình nên khóa cache context khác nhau. Dùng kiosk {@code S-K0x}, nhân viên {@code S-E49} và keyVersion
 * 7--9 riêng để không đụng dữ liệu của lớp kia; khóa ký và trạng thái kiosk đổi trong test được trả lại trong
 * {@code finally}. Nhân viên S-E49 và sự kiện chấm công của W3 được giữ lại (không test nào đếm các bảng này).
 */
@SpringBootTest(properties = "tmc.edge-config.republish-interval=1h")
@ActiveProfiles({"core", "edge"})
@Import(TestcontainersConfiguration.class)
class QrSecurityTests {

    private static final String PROBLEM = "https://tmc.example/problems/";
    private static final String KEY_A = "t49-key-a";          // S-K01, cổng S-G01
    private static final String KEY_B = "t49-key-b";          // S-K02, cùng cổng S-G01
    private static final String KEY_REVOKED = "t49-key-revoked";   // S-K03, REVOKED ở core
    private static final String GATE = "S-G01";
    // Từ docs/api/test-vectors/qr-v1.json (TEST ONLY, công khai)
    private static final String TEST_PUBLIC_KEY = "ZA94wMdYBwrC0BhEcsbXEFZFmnc1qQTfPEUSa_rBBmM";
    private static final String REVOKED_PUBLIC_KEY = "IrcErQjhvhKS6Bw9mvGfRXvcnnudmeMrdUNSDh91UMo";
    private static final String TEST_PRIVATE_SEED = "Yoin4qyBEoj-0TvzoaUJvjaJ7ITeNqRFmShnfVozDjo";
    /** Vector wrong-key: ký bằng attackerKey nhưng ghi keyVersion = 1. */
    private static final String WRONG_KEY_CODE = "v1.AAGGygOQqHgAAaU2sFAnzT8E."
            + "RPwtpVd9ueOkTQ_gKLUR-VOK6_B41vuS0xRQMWAAdU-bz-lJAj1r2Aat1cNNISw_RIgiW5tVW6n_x12o8emTCg";
    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    EdgeConfigPublisher publisher;

    @Autowired
    PasswordEncoder passwordEncoder;

    MockMvc mvc;

    private static final ObjectMapper JSON = new ObjectMapper();
    /** Nhân viên riêng của lớp này (W3), để không đụng E001 mà {@link TmcApplicationTests} thu hồi rồi trả lại. */
    private static final long EMPLOYEE_ID = 100049;
    private static final String EMPLOYEE_CODE = "S-E49";

    /** Giống {@link TmcApplicationTests}: core ký bằng khóa test của JVM ({@link QrTestKeys}), keyVersion 3. */
    @DynamicPropertySource
    static void qrSigningKeyProperties(DynamicPropertyRegistry registry) {
        registry.add("tmc.qr.private-key-path", QrTestKeys::privateKeyPath);
        registry.add("tmc.qr.key-version", () -> "3");
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.sql("""
                INSERT INTO core.employee (id, employee_code, full_name, status)
                VALUES (:id, :code, 'Nhân viên T49', 'ACTIVE')
                ON CONFLICT (id) DO UPDATE SET status = 'ACTIVE'
                """).param("id", EMPLOYEE_ID).param("code", EMPLOYEE_CODE).update();
        jdbc.sql("""
                INSERT INTO core.app_user (employee_id, password_hash, enabled) VALUES (:id, :hash, true)
                ON CONFLICT (employee_id) DO UPDATE SET password_hash = EXCLUDED.password_hash, enabled = true
                """).param("id", EMPLOYEE_ID).param("hash", passwordEncoder.encode("dev-password")).update();
        jdbc.sql("INSERT INTO core.user_role (employee_id, role) VALUES (:id, 'EMPLOYEE') ON CONFLICT DO NOTHING")
                .param("id", EMPLOYEE_ID).update();
        for (String table : new String[] {"core.kiosk", "edge.kiosk"}) {
            jdbc.sql("INSERT INTO " + table + " (id, gate_id, api_key_hash, status) VALUES"
                            + " ('S-K01', :gate, encode(sha256(convert_to(:a, 'UTF8')), 'hex'), 'ACTIVE'),"
                            + " ('S-K02', :gate, encode(sha256(convert_to(:b, 'UTF8')), 'hex'), 'ACTIVE'),"
                            + " ('S-K03', :gate, encode(sha256(convert_to(:r, 'UTF8')), 'hex'), 'REVOKED')"
                            + " ON CONFLICT (id) DO NOTHING")
                    .param("gate", GATE).param("a", KEY_A).param("b", KEY_B).param("r", KEY_REVOKED)
                    .update();
        }
        jdbc.sql("""
                INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after)
                VALUES (1, :pk, 'ACTIVE', '2026-11-01T00:00:00Z', '2027-11-01T00:00:00Z'),
                       (2, :pk2, 'REVOKED', '2026-11-01T00:00:00Z', '2027-11-01T00:00:00Z')
                ON CONFLICT (key_version) DO NOTHING
                """)
                .param("pk", Base64.getUrlDecoder().decode(TEST_PUBLIC_KEY))
                .param("pk2", Base64.getUrlDecoder().decode(REVOKED_PUBLIC_KEY))
                .update();
        jdbc.sql("""
                INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after)
                VALUES (3, :pk, 'ACTIVE', :nb, :na)
                ON CONFLICT (key_version) DO UPDATE SET public_key = EXCLUDED.public_key,
                    status = EXCLUDED.status, not_before = EXCLUDED.not_before, not_after = EXCLUDED.not_after
                """)
                .param("pk", QrTestKeys.rawPublicKey())
                .param("nb", java.sql.Timestamp.from(Instant.now().minus(Duration.ofDays(1))))
                .param("na", java.sql.Timestamp.from(Instant.now().plus(Duration.ofDays(365))))
                .update();
        syncConfigToEdge();
    }

    /*
     * W1 (nhân viên bị thu hồi không lấy được mã mới, không đăng nhập được) đã có ở TmcApplicationTests:
     * currentQrIsSignedAndNotCachedAndStopsAfterRevocation và revokedEmployeeCannotLogin. Không lặp lại ở đây.
     */

    /**
     * W3: mã do core phát ({@code GET /api/qr/current}) đi hết đường quét: edge nhận claim (201), sự kiện GRANTED
     * của mã đó được edge xác minh lại, lên core. Claim lần hai cùng mã: 409 code-already-used. Hai lần gọi liền
     * nhau cho nonce khác nhau (CSPRNG); {@code expiresAt} là cuối bước 30 s của {@code timeStep}; không cache.
     */
    @Test
    void coreIssuedCodePassesEdgeAndReachesCore() throws Exception {
        awaitSafeDistanceFromStepBoundary();
        MockHttpSession session = login();
        JsonNode first = currentQr(session);
        JsonNode second = currentQr(session);

        String code = first.get("code").asText();
        QrPayload payload = QrCodec.decode(code).payload();
        assertThat(payload.employeeId()).isEqualTo(EMPLOYEE_ID);
        assertThat(payload.keyVersion()).isEqualTo(3).isEqualTo(first.get("keyVersion").asInt());
        assertThat(payload.timeStep()).isEqualTo(first.get("timeStep").asLong());
        assertThat(Instant.parse(first.get("expiresAt").asText())).isEqualTo(TimeStep.end(payload.timeStep()));
        assertThat(nonceOf(second.get("code").asText())).isNotEqualTo(nonceOf(code));

        String eventId = UUID.randomUUID().toString();
        mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(eventId, code)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kioskId").value("S-K01"));
        mvc.perform(kioskPost(KEY_B, "/api/kiosk/scan-claims", claim(code)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(PROBLEM + "code-already-used"));
        mvc.perform(kioskPost(KEY_A, "/api/kiosk/events:batch", "{\"events\":[" + grantedEvent(eventId, code,
                        Instant.now()).replace("\"recordedOffline\":true", "\"recordedOffline\":false") + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted[0]").value(eventId));
        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.sql(
                        "SELECT count(*) FROM core.attendance_event WHERE event_id = CAST(:id AS uuid)"
                                + " AND employee_id = :emp AND kiosk_id = 'S-K01'")
                .param("id", eventId).param("emp", EMPLOYEE_ID).query(Integer.class).single() == 1);
    }

    /**
     * W2: xoay khóa đi tới edge và kiosk. Thêm khóa mới (ACTIVE) và chuyển khóa cũ sang RETIRED ở core:
     * keyset của kiosk đổi ETag (If-None-Match cũ không còn 304), mã ký bằng khóa RETIRED vẫn claim được
     * trong [notBefore, notAfter], mã của khóa mới claim được. Thu hồi khóa cũ: claim 400 key-unknown và
     * {@code revokedKeyVersions} báo khóa đó để kiosk chặn khi offline. Phía core đổi khóa ký bằng cấu hình
     * ({@code TMC_QR_KEY_VERSION} + file PKCS#8) rồi khởi động lại, nên không kiểm trong context này.
     */
    @Test
    void keyRotationReachesKioskKeysetAndRetiredKeyStillVerifies() throws Exception {
        int oldVersion = 8;
        int newVersion = 9;
        KeyPair oldPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        KeyPair newPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        try {
            upsertKey(oldVersion, oldPair, "ACTIVE");
            syncConfigToEdge();
            String etagBefore = mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", KEY_A))
                    .andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
            mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", KEY_A).header("If-None-Match", etagBefore))
                    .andExpect(status().isNotModified());

            upsertKey(newVersion, newPair, "ACTIVE");
            jdbc.sql("UPDATE core.signing_key SET status = 'RETIRED' WHERE key_version = :v")
                    .param("v", oldVersion).update();
            syncConfigToEdge();

            String etagAfter = mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", KEY_A)
                            .header("If-None-Match", etagBefore))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.keys[?(@.keyVersion == 8)].status").value("RETIRED"))
                    .andExpect(jsonPath("$.keys[?(@.keyVersion == 9)].status").value("ACTIVE"))
                    .andReturn().getResponse().getHeader("ETag");
            assertThat(etagAfter).isNotEqualTo(etagBefore);

            awaitSafeDistanceFromStepBoundary();
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code(100042, oldVersion, 0, oldPair.getPrivate()))))
                    .andExpect(status().isCreated());
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code(100042, newVersion, 0, newPair.getPrivate()))))
                    .andExpect(status().isCreated());

            jdbc.sql("UPDATE core.signing_key SET status = 'REVOKED' WHERE key_version = :v")
                    .param("v", oldVersion).update();
            syncConfigToEdge();
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code(100042, oldVersion, 0, oldPair.getPrivate()))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value(PROBLEM + "key-unknown"));
            mvc.perform(get("/api/kiosk/revocations").header("X-Kiosk-Key", KEY_A))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.revokedKeyVersions[?(@ == 8)]").exists())
                    .andExpect(jsonPath("$.revokedKeyVersions[?(@ == 9)]").doesNotExist());
        } finally {
            jdbc.sql("DELETE FROM core.signing_key WHERE key_version IN (:a, :b)")
                    .param("a", oldVersion).param("b", newVersion).update();
            syncConfigToEdge();
        }
    }

    /**
     * W4: keyset cho kiosk chỉ có public key: mỗi phần tử đúng sáu trường của hợp đồng, {@code publicKey} giải mã
     * ra đúng 32 byte (Ed25519 thô), không có trường seed/PKCS#8/khóa riêng nào.
     */
    @Test
    void kioskKeysetContainsOnlyRaw32BytePublicKeys() throws Exception {
        String body = mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", KEY_A))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode root = JSON.readTree(body);
        assertThat(root.properties()).extracting(java.util.Map.Entry::getKey).containsExactly("keys");
        assertThat(root.get("keys")).isNotEmpty();
        for (JsonNode key : root.get("keys")) {
            Set<String> fields = new java.util.HashSet<>();
            key.fieldNames().forEachRemaining(fields::add);
            assertThat(fields).containsExactlyInAnyOrder(
                    "keyVersion", "alg", "publicKey", "notBefore", "notAfter", "status");
            assertThat(key.get("alg").asText()).isEqualTo("Ed25519");
            assertThat(Base64.getUrlDecoder().decode(key.get("publicKey").asText())).hasSize(32);
        }
    }

    /** E-01: mã ký đúng nhưng timeStep ngoài ±1 bước theo đồng hồ edge → 400 qr-expired; ±1 → 201. */
    @Test
    void codeOutsideOneStepSkewIsExpiredAtEdge() throws Exception {
        awaitSafeDistanceFromStepBoundary();
        PrivateKey key = vectorKey();
        for (int offset : new int[] {-2, 2}) {
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code(100042, 1, offset, key))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value(PROBLEM + "qr-expired"));
        }
        for (int offset : new int[] {-1, 1}) {
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code(100042, 1, offset, key))))
                    .andExpect(status().isCreated());
        }
    }

    /** E-03: sửa chữ ký (lật một bit, base64url vẫn chuẩn tắc) hoặc ký bằng khóa lạ → 400 signature-invalid. */
    @Test
    void forgedSignatureIsRejectedAtEdge() throws Exception {
        String good = code(100042, 1, 0, vectorKey());
        for (int index : new int[] {0, 31, 32, 63}) {
            String eventId = UUID.randomUUID().toString();
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(eventId, flipSignatureByte(good, index))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value(PROBLEM + "signature-invalid"));
            assertThat(claimCount(eventId)).isZero();
        }
        // Bước 3 đứng trước bước 4: mã của vector đã cũ nhưng vẫn báo signature-invalid, không phải qr-expired.
        mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(WRONG_KEY_CODE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "signature-invalid"));
        // Mã gốc vẫn dùng được: lần thử giả không "đốt" mã thật.
        mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(good))).andExpect(status().isCreated());
    }

    /** E-05: kiosk bị thu hồi (REVOKED ở core, đã đồng bộ xuống edge) không claim, không gửi sự kiện được. */
    @Test
    void revokedKioskCannotClaimOrUploadEvents() throws Exception {
        String code = code(100042, 1, 0, vectorKey());
        String eventId = UUID.randomUUID().toString();
        mvc.perform(kioskPost(KEY_REVOKED, "/api/kiosk/scan-claims", claim(eventId, code)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "kiosk-revoked"));
        mvc.perform(kioskPost(KEY_REVOKED, "/api/kiosk/events:batch",
                        "{\"events\":[" + grantedEvent(eventId, code, Instant.now()) + "]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "kiosk-revoked"));
        assertThat(claimCount(eventId)).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM edge.edge_event WHERE event_id = CAST(:id AS uuid)")
                .param("id", eventId).query(Integer.class).single()).isZero();
        // Mã không bị kiosk bị thu hồi "đốt": kiosk hợp lệ vẫn claim được.
        mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code))).andExpect(status().isCreated());
    }

    /**
     * E-06: nhân viên bị thu hồi ở core → ảnh chụp → edge.revoked_employee → claim 403 employee-revoked,
     * kiosk vẫn dùng được cho người khác.
     */
    @Test
    void employeeRevokedAtCoreIsBlockedAtEdge() throws Exception {
        long revoked = 200_077L;
        jdbc.sql("INSERT INTO core.employee (id, employee_code, full_name, status)"
                        + " VALUES (:id, 'T49-E077', 'T49 test', 'REVOKED') ON CONFLICT (id) DO UPDATE SET status = 'REVOKED'")
                .param("id", revoked).update();
        try {
            syncConfigToEdge();
            PrivateKey key = vectorKey();
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code(revoked, 1, 0, key))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.type").value(PROBLEM + "employee-revoked"));
            mvc.perform(get("/api/kiosk/revocations").header("X-Kiosk-Key", KEY_A))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.revokedEmployeeIds[?(@ == 200077)]").exists());
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code(100042, 1, 0, key))))
                    .andExpect(status().isCreated());
        } finally {
            jdbc.sql("DELETE FROM core.employee WHERE id = :id").param("id", revoked).update();
            syncConfigToEdge();
        }
    }

    /**
     * E-07: thu hồi một keyVersion đang ACTIVE (lộ khóa ký). Trước thu hồi mã của khóa đó claim được; sau khi
     * core đổi status REVOKED và ảnh chụp tới edge: claim 400 key-unknown, sự kiện GRANTED gửi lên bị
     * rejected, và /api/kiosk/revocations báo keyVersion đó để kiosk tự chặn khi offline.
     */
    @Test
    void keyVersionRevokedAtCoreIsRejectedAtEdge() throws Exception {
        int version = 7;
        KeyPairGenerator gen = KeyPairGenerator.getInstance("Ed25519");
        KeyPair pair = gen.generateKeyPair();
        byte[] x509 = pair.getPublic().getEncoded();
        byte[] raw = Arrays.copyOfRange(x509, x509.length - 32, x509.length);
        Instant now = Instant.now();
        jdbc.sql("""
                INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after)
                VALUES (:v, :pk, 'ACTIVE', :nb, :na)
                ON CONFLICT (key_version) DO UPDATE SET public_key = EXCLUDED.public_key, status = 'ACTIVE',
                    not_before = EXCLUDED.not_before, not_after = EXCLUDED.not_after
                """)
                .param("v", version).param("pk", raw)
                .param("nb", java.sql.Timestamp.from(now.minus(Duration.ofDays(1))))
                .param("na", java.sql.Timestamp.from(now.plus(Duration.ofDays(1))))
                .update();
        try {
            syncConfigToEdge();
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(code(100042, version, 0, pair.getPrivate()))))
                    .andExpect(status().isCreated());

            jdbc.sql("UPDATE core.signing_key SET status = 'REVOKED' WHERE key_version = :v").param("v", version).update();
            syncConfigToEdge();

            String afterRevoke = code(100042, version, 0, pair.getPrivate());
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/scan-claims", claim(afterRevoke)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value(PROBLEM + "key-unknown"));
            String eventId = UUID.randomUUID().toString();
            mvc.perform(kioskPost(KEY_A, "/api/kiosk/events:batch",
                            "{\"events\":[" + grantedEvent(eventId, afterRevoke, Instant.now()) + "]}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.rejected[0].eventId").value(eventId))
                    .andExpect(jsonPath("$.rejected[0].type").value(PROBLEM + "signature-invalid"));
            mvc.perform(get("/api/kiosk/revocations").header("X-Kiosk-Key", KEY_A))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.revokedKeyVersions[?(@ == 7)]").exists());
        } finally {
            jdbc.sql("DELETE FROM core.signing_key WHERE key_version = :v").param("v", version).update();
            syncConfigToEdge();
        }
    }

    /**
     * E-08 (rủi ro còn lại R2): kiosk A mất LAN, cho qua và sự kiện đã lên edge; kẻ chụp mã đưa sang kiosk B
     * còn LAN trong cửa sổ ±1 bước. Claim ở B vẫn 201 vì edge.scan_claim không biết lượt offline của A
     * (đúng hợp đồng hiện tại: claim chỉ đối chiếu claim). Core phát hiện khi cả hai sự kiện tới:
     * audit ATTENDANCE_CODE_REUSED.
     */
    @Test
    void offlineGrantThenOnlineClaimAtSecondKioskIsOnlyDetectedAtCore() throws Exception {
        String code = code(100042, 1, 0, vectorKey());
        String offlineAtA = UUID.randomUUID().toString();
        mvc.perform(kioskPost(KEY_A, "/api/kiosk/events:batch",
                        "{\"events\":[" + grantedEvent(offlineAtA, code, Instant.now()) + "]}"))
                .andExpect(jsonPath("$.accepted[0]").value(offlineAtA));

        String onlineAtB = UUID.randomUUID().toString();
        mvc.perform(kioskPost(KEY_B, "/api/kiosk/scan-claims", claim(onlineAtB, code)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kioskId").value("S-K02"));
        mvc.perform(kioskPost(KEY_B, "/api/kiosk/events:batch",
                        "{\"events\":[" + grantedEvent(onlineAtB, code, Instant.now()).replace(
                                "\"recordedOffline\":true", "\"recordedOffline\":false") + "]}"))
                .andExpect(jsonPath("$.accepted[0]").value(onlineAtB));

        String nonce = nonceOf(code);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(jdbc.sql(
                        "SELECT detail::text FROM core.audit_log WHERE action = 'ATTENDANCE_CODE_REUSED'"
                                + " AND detail->>'nonce' = :nonce")
                .param("nonce", nonce).query(String.class).optional())
                .hasValueSatisfying(d -> assertThat(d).contains("S-K01").contains("S-K02")
                        .contains(offlineAtA).contains(onlineAtB)));
    }

    /**
     * E-09 — PHÁT HIỆN F1 (xem docs/testing/t49-bao-mat-qr.md, mục "Phát hiện"). Lộ X-Kiosk-Key + một mã chụp
     * được (bất kỳ lúc nào trong năm hiệu lực của khóa) cho phép gửi sự kiện GRANTED với {@code scannedAt}
     * tùy ý: edge chỉ xác minh chữ ký và bốn trường, cố ý không kiểm cửa sổ thời gian (sự kiện offline tới
     * muộn), và không ràng {@code scannedAt} với {@code qrTimeStep × 30 s}. Hiện edge trả accepted.
     * Kết quả mong đợi đề xuất: rejected validation-failed khi |scannedAt − qrTimeStep × 30 s| vượt
     * ngưỡng lệch đồng hồ (ví dụ 2 bước). Cần sửa hợp đồng (docs/api) trước rồi mới sửa IngestEventBatch.
     */
    @Disabled("Phát hiện F1 của T49: scannedAt không bị ràng với qrTimeStep; chờ quyết định của nhóm")
    @Test
    void grantedEventWithScannedAtFarFromQrTimeStepIsRejected() throws Exception {
        String code = code(100042, 1, 0, vectorKey());
        String eventId = UUID.randomUUID().toString();
        Instant forgedTime = Instant.now().plus(Duration.ofHours(10));
        mvc.perform(kioskPost(KEY_A, "/api/kiosk/events:batch",
                        "{\"events\":[" + grantedEvent(eventId, code, forgedTime) + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejected[0].eventId").value(eventId))
                .andExpect(jsonPath("$.rejected[0].type").value(PROBLEM + "validation-failed"));
    }

    // ---- hỗ trợ ----

    private MockHttpSession login() throws Exception {
        var result = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeCode\":\"" + EMPLOYEE_CODE + "\",\"password\":\"dev-password\"}"))
                .andExpect(status().isNoContent())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private JsonNode currentQr(MockHttpSession session) throws Exception {
        var response = mvc.perform(get("/api/qr/current").session(session))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        return JSON.readTree(response.getContentAsString());
    }

    private void upsertKey(int version, KeyPair pair, String status) {
        byte[] x509 = pair.getPublic().getEncoded();
        Instant now = Instant.now();
        jdbc.sql("""
                INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after)
                VALUES (:v, :pk, :s, :nb, :na)
                ON CONFLICT (key_version) DO UPDATE SET public_key = EXCLUDED.public_key, status = EXCLUDED.status,
                    not_before = EXCLUDED.not_before, not_after = EXCLUDED.not_after
                """)
                .param("v", version).param("pk", Arrays.copyOfRange(x509, x509.length - 32, x509.length))
                .param("s", status)
                .param("nb", java.sql.Timestamp.from(now.minus(Duration.ofDays(1))))
                .param("na", java.sql.Timestamp.from(now.plus(Duration.ofDays(1))))
                .update();
    }

    /** Gửi ảnh chụp cấu hình ngay và chờ edge áp xong. */
    private void syncConfigToEdge() {
        long version = publisher.publishNow().version();
        String epoch = jdbc.sql("SELECT epoch::text FROM core.edge_config_epoch").query(String.class).single();
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc
                .sql("SELECT count(*) FROM edge.config_state WHERE epoch::text = :e AND version >= :v")
                .param("e", epoch).param("v", version).query(Integer.class).single() == 1);
    }

    /**
     * Mã ký ở bước {@code offset} so với bước hiện tại tính trên đồng hồ edge. Các test so biên ±1/±2 gọi
     * {@link #awaitSafeDistanceFromStepBoundary()} trước để bước không đổi giữa lúc ký và lúc edge kiểm.
     */
    private static String code(long employeeId, int keyVersion, int offset, PrivateKey key) throws Exception {
        byte[] nonce = new byte[8];
        new SecureRandom().nextBytes(nonce);
        var payload = new QrPayload(employeeId, Instant.now().getEpochSecond() / 30 + offset, keyVersion, nonce);
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(key);
        signer.update(QrCodec.signingInput(payload));
        return QrCodec.encode(payload, signer.sign());
    }

    /** Khóa riêng keyVersion 1 của file vector (TEST ONLY), dựng PKCS#8 từ seed 32 byte. */
    private static PrivateKey vectorKey() throws Exception {
        byte[] seed = Base64.getUrlDecoder().decode(TEST_PRIVATE_SEED);
        byte[] pkcs8 = new byte[48];
        System.arraycopy(HexFormat.of().parseHex("302e020100300506032b657004220420"), 0, pkcs8, 0, 16);
        System.arraycopy(seed, 0, pkcs8, 16, 32);
        return java.security.KeyFactory.getInstance("Ed25519")
                .generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pkcs8));
    }

    /** Chờ nếu đang trong 5 giây cuối của bước 30 s, để test biên không lật kết quả khi sang bước mới. */
    private static void awaitSafeDistanceFromStepBoundary() throws InterruptedException {
        long intoStep = Instant.now().getEpochSecond() % 30;
        if (intoStep >= 25) {
            Thread.sleep((30 - intoStep) * 1000 + 200);
        }
    }

    /** Lật một bit của byte thứ {@code index} trong chữ ký; mã hóa lại nên base64url vẫn chuẩn tắc. */
    private static String flipSignatureByte(String code, int index) {
        String[] parts = code.split("\\.");
        byte[] sig = Base64.getUrlDecoder().decode(parts[2]);
        sig[index] ^= 0x01;
        return parts[0] + "." + parts[1] + "." + B64URL.encodeToString(sig);
    }

    private static String nonceOf(String code) {
        byte[] payload = Base64.getUrlDecoder().decode(code.split("\\.")[1]);
        return B64URL.encodeToString(Arrays.copyOfRange(payload, 10, 18));
    }

    private int claimCount(String eventId) {
        return jdbc.sql("SELECT count(*) FROM edge.scan_claim WHERE event_id = CAST(:id AS uuid)")
                .param("id", eventId).query(Integer.class).single();
    }

    /** Sự kiện GRANTED đúng bốn trường của {@code code}, ghi offline, {@code scannedAt} do người gửi chọn. */
    private static String grantedEvent(String eventId, String code, Instant scannedAt) throws Exception {
        var p = QrCodec.decode(code).payload();
        return "{\"eventId\":\"" + eventId + "\",\"gateId\":\"" + GATE + "\",\"employeeId\":" + p.employeeId()
                + ",\"direction\":\"IN\",\"scannedAt\":\"" + scannedAt + "\",\"code\":\"" + code
                + "\",\"qrTimeStep\":" + p.timeStep() + ",\"keyVersion\":" + p.keyVersion()
                + ",\"nonce\":\"" + nonceOf(code) + "\",\"result\":\"GRANTED\",\"denyReason\":null"
                + ",\"recordedOffline\":true}";
    }

    private static String claim(String code) {
        return claim(UUID.randomUUID().toString(), code);
    }

    private static String claim(String eventId, String code) {
        return "{\"eventId\":\"" + eventId + "\",\"code\":\"" + code + "\",\"gateId\":\"" + GATE + "\"}";
    }

    private static MockHttpServletRequestBuilder kioskPost(String kioskKey, String path, String body) {
        return post(path).header("X-Kiosk-Key", kioskKey).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
