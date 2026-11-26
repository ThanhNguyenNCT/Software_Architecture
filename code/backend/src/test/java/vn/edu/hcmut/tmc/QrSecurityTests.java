package vn.edu.hcmut.tmc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigPublisher;
import vn.edu.hcmut.tmc.qr.domain.QrCodec;
import vn.edu.hcmut.tmc.qr.domain.QrPayload;
import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * T49 — kiểm thử bảo mật QR ở lớp edge (bằng chứng cho Issue 2 "lộ QR"). Bảng ca kiểm thử và kết quả:
 * {@code docs/testing/t49-bao-mat-qr.md}. Lớp này chỉ thêm các ca chưa có trong {@link TmcApplicationTests};
 * mỗi test ghi mã ca E-xx tương ứng trong bảng.
 *
 * <p>Cùng cấu hình Spring với {@link TmcApplicationTests} nên dùng lại context (một cặp container
 * PostgreSQL + RabbitMQ Testcontainers, không cổng cố định). Dùng kiosk riêng {@code S-K0x} để không đụng
 * dữ liệu của lớp kia; mọi thay đổi ở {@code core.*} được trả lại trong {@code finally}.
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

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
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
        syncConfigToEdge();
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
