package vn.edu.hcmut.tmc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.rabbitmq.RabbitMQContainer;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigPublisher;
import vn.edu.hcmut.tmc.qr.domain.QrCodec;
import vn.edu.hcmut.tmc.qr.domain.TimeStep;
import vn.edu.hcmut.tmc.support.QrTestKeys;
import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * Khởi động đủ hai vai (core,edge) trên PostgreSQL + RabbitMQ thật (Testcontainers), Flyway chạy
 * V1, and exercises core authentication and QR issuance with generated test-only key material.
 */
@SpringBootTest(properties = "tmc.edge-config.republish-interval=1h")
@ActiveProfiles({"core", "edge"})
@Import(TestcontainersConfiguration.class)
class TmcApplicationTests {

    private static final String PROBLEM = "https://tmc.example/problems/";
    // Key gốc kiosk gửi qua X-Kiosk-Key; DB chỉ lưu SHA-256 (xem setUp)
    private static final String ACTIVE_KEY = "test-key-active";
    private static final String REVOKED_KEY = "test-key-revoked";
    private static final String TO_REVOKE_KEY = "test-key-to-revoke";
    private static final String SECOND_KEY = "test-key-second";   // kiosk T-K04, cùng cổng T-G01 với T-K01
    // Vector valid-current-step trong docs/api/test-vectors/qr-v1.json
    private static final String VALID_CODE = "v1.AAGGygOQqHgAAbZW-2NKRf3T."
            + "jJsFG-qjfT1ONbZkr_CUFUNaNkjkpuCtUF6K6FOwUu1BZxeBFjWkxZf4WGb6ujG_g7Q9cFhpeJhrAmvbacMcDA";
    // Vector tampered-payload: employeeId đổi 100042 -> 100043 sau khi ký
    private static final String TAMPERED_CODE = "v1.AAGGywOQqHgAAaKggOHW5abe."
            + "L8rkV1eP2GuudYSIE3THqZgKrOFgJqxRzTRkTBC9k-tvumAnIC__Rok7EhX6SJ-XUNTrMcFHifJ_QkTgrk7nDw";
    // Public key của keyVersion 1 trong file vector (TEST ONLY)
    private static final String TEST_PUBLIC_KEY = "ZA94wMdYBwrC0BhEcsbXEFZFmnc1qQTfPEUSa_rBBmM";
    private static final String REVOKED_PUBLIC_KEY = "IrcErQjhvhKS6Bw9mvGfRXvcnnudmeMrdUNSDh91UMo";
    // Seed khóa riêng keyVersion 1 của file vector (TEST ONLY, công khai), để ký mã cho bước hiện tại
    private static final String TEST_PRIVATE_SEED = "Yoin4qyBEoj-0TvzoaUJvjaJ7ITeNqRFmShnfVozDjo";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    EdgeConfigPublisher publisher;

    @Autowired
    RabbitMQContainer rabbit;

    @Autowired
    PasswordEncoder passwordEncoder;

    MockMvc mvc;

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
                VALUES (100001, 'E001', 'Nguyễn Văn An', 'ACTIVE'),
                       (100900, 'E900', 'Võ Văn Thu Hồi', 'REVOKED')
                ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status
                """).update();
        String passwordHash = passwordEncoder.encode("dev-password");
        jdbc.sql("""
                INSERT INTO core.app_user (employee_id, password_hash, enabled)
                VALUES (100001, :hash, true), (100900, :hash, true)
                ON CONFLICT (employee_id) DO UPDATE SET password_hash = EXCLUDED.password_hash, enabled = true
                """).param("hash", passwordHash).update();
        jdbc.sql("""
                INSERT INTO core.user_role (employee_id, role) VALUES (100001, 'EMPLOYEE'), (100900, 'EMPLOYEE')
                ON CONFLICT DO NOTHING
                """).update();
        // core.kiosk là sổ gốc; edge.kiosk là bản sao. Ghi cả hai để ảnh chụp định kỳ không ghi đè.
        for (String table : new String[] {"core.kiosk", "edge.kiosk"}) {
            jdbc.sql("INSERT INTO " + table + " (id, gate_id, api_key_hash, status) VALUES"
                            + " ('T-K01', 'T-G01', encode(sha256(convert_to(:active, 'UTF8')), 'hex'), 'ACTIVE'),"
                            + " ('T-K02', 'T-G01', encode(sha256(convert_to(:revoked, 'UTF8')), 'hex'), 'REVOKED'),"
                            + " ('T-K03', 'T-G01', encode(sha256(convert_to(:toRevoke, 'UTF8')), 'hex'), 'ACTIVE'),"
                            + " ('T-K04', 'T-G01', encode(sha256(convert_to(:second, 'UTF8')), 'hex'), 'ACTIVE')"
                            + " ON CONFLICT (id) DO NOTHING")
                    .param("active", ACTIVE_KEY)
                    .param("revoked", REVOKED_KEY)
                    .param("toRevoke", TO_REVOKE_KEY)
                    .param("second", SECOND_KEY)
                    .update();
        }
        // Khóa test của file vector, để edge xác minh lại được sự kiện GRANTED (đi qua ảnh chụp như thật).
        jdbc.sql("""
                INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after)
                VALUES (1, :pk, 'ACTIVE', '2026-11-01T00:00:00Z', '2027-11-01T00:00:00Z'),
                       (2, :pk2, 'REVOKED', '2026-11-01T00:00:00Z', '2027-11-01T00:00:00Z')
                ON CONFLICT (key_version) DO NOTHING
                """)
                .param("pk", java.util.Base64.getUrlDecoder().decode(TEST_PUBLIC_KEY))
                .param("pk2", java.util.Base64.getUrlDecoder().decode(REVOKED_PUBLIC_KEY))
                .update();
        jdbc.sql("""
                INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after)
                VALUES (3, :pk, 'ACTIVE', :notBefore, :notAfter)
                ON CONFLICT (key_version) DO UPDATE SET public_key = EXCLUDED.public_key,
                    status = EXCLUDED.status, not_before = EXCLUDED.not_before, not_after = EXCLUDED.not_after
                """)
                .param("pk", QrTestKeys.rawPublicKey())
                .param("notBefore", java.sql.Timestamp.from(Instant.now().minus(Duration.ofDays(1))))
                .param("notAfter", java.sql.Timestamp.from(Instant.now().plus(Duration.ofDays(365))))
                .update();
        // Chờ edge áp một ảnh chụp chứa các kiosk trên. Nếu không, ảnh chụp cũ còn trên đường đi (gửi lúc
        // context khởi động, khi core.kiosk còn trống) có thể tới sau và chuyển T-K01 sang REVOKED.
        long version = publisher.publishNow().version();
        String epoch = jdbc.sql("SELECT epoch::text FROM core.edge_config_epoch").query(String.class).single();
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc
                .sql("SELECT count(*) FROM edge.config_state WHERE epoch::text = :e AND version >= :v")
                .param("e", epoch).param("v", version).query(Integer.class).single() == 1);
    }

    @Test
    void flywayCreatedBothSchemas() {
        Integer applied = jdbc.sql("SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success")
                .query(Integer.class).single();
        assertThat(applied).isEqualTo(1);
        for (String table : new String[] {"core.employee", "core.app_user", "core.user_role", "core.signing_key",
                "core.kiosk", "core.edge_config_epoch", "core.attendance_event", "core.audit_log", "edge.config_state", "edge.kiosk",
                "edge.public_key", "edge.revoked_employee", "edge.scan_claim", "edge.edge_event", "edge.outbox"}) {
            String found = jdbc.sql("SELECT to_regclass(:t)::text").param("t", table).query(String.class).single();
            assertThat(found).as(table).isEqualTo(table);
        }
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void sessionEndpointsNeedLoginAndSetCsrfCookie() throws Exception {
        mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value(PROBLEM + "unauthenticated"))
                .andExpect(cookie().exists("XSRF-TOKEN"));
        mvc.perform(get("/api/qr/current"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRequiresCsrfToken() throws Exception {
        String body = "{\"employeeCode\":\"E001\",\"password\":\"dev-password\"}";
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "forbidden"));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeCode\":\"E001\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value(PROBLEM + "unauthenticated"));
        var result = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNotNull();
        mvc.perform(get("/api/me").session((MockHttpSession) result.getRequest().getSession(false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(100001))
                .andExpect(jsonPath("$.employeeCode").value("E001"))
                .andExpect(jsonPath("$.roles[0]").value("EMPLOYEE"));
    }

    @Test
    void revokedEmployeeCannotLogin() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeCode\":\"E900\",\"password\":\"dev-password\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "employee-revoked"));
    }

    @Test
    void currentQrIsSignedAndNotCachedAndStopsAfterRevocation() throws Exception {
        MockHttpSession session = loginEmployee();
        var response = mvc.perform(get("/api/qr/current").session(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        assertThat(response.getHeader("Cache-Control")).contains("no-store");

        String code = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString())
                .get("code").asText();
        QrCodec.DecodedQr decoded = QrCodec.decode(code);
        assertThat(decoded.payload().employeeId()).isEqualTo(100001);
        assertThat(decoded.payload().keyVersion()).isEqualTo(3);
        assertThat(Math.abs(decoded.payload().timeStep() - TimeStep.of(Instant.now()))).isLessThanOrEqualTo(1);
        java.security.Signature verifier = java.security.Signature.getInstance("Ed25519");
        verifier.initVerify(QrTestKeys.publicKey());
        verifier.update(decoded.signingInput());
        assertThat(verifier.verify(decoded.signature())).isTrue();

        jdbc.sql("UPDATE core.employee SET status = 'REVOKED' WHERE id = 100001").update();
        mvc.perform(get("/api/qr/current").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "employee-revoked"));
    }

    @Test
    void rolesAreEnforced() throws Exception {
        mvc.perform(post("/api/admin/kiosks/T-K01/revoke").with(csrf()).with(user("E001").roles("EMPLOYEE")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/kiosks/NO-SUCH/revoke").with(csrf()).with(user("A001").roles("ADMIN")))
                .andExpect(status().isNotFound());
    }

    /** Thu hồi ở core -> ảnh chụp qua RabbitMQ -> bản sao ở edge -> kiosk bị chặn 403. */
    @Test
    void kioskRevokedAtCoreIsBlockedAtEdge() throws Exception {
        mvc.perform(get("/api/kiosk/revocations").header("X-Kiosk-Key", TO_REVOKE_KEY))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/kiosks/T-K03/revoke").with(csrf()).with(user("A001").roles("ADMIN")))
                .andExpect(status().isNoContent());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(
                jdbc.sql("SELECT status FROM edge.kiosk WHERE id = 'T-K03'").query(String.class).single())
                .isEqualTo("REVOKED"));
        mvc.perform(get("/api/kiosk/revocations").header("X-Kiosk-Key", TO_REVOKE_KEY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "kiosk-revoked"));
        assertThat(jdbc.sql("SELECT count(*) FROM core.audit_log WHERE action = 'KIOSK_REVOKE' AND target = 'T-K03'")
                .query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT version FROM edge.config_state").query(Long.class).single()).isPositive();
    }

    @Test
    void kioskEndpointsUseApiKey() throws Exception {
        mvc.perform(get("/api/kiosk/keys"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value(PROBLEM + "kiosk-unauthenticated"));
        mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", "wrong"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", REVOKED_KEY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "kiosk-revoked"));
        var response = mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", ACTIVE_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys.length()").value(3))
                .andExpect(jsonPath("$.keys[2].keyVersion").value(3))
                .andExpect(jsonPath("$.keys[2].publicKey").value(QrTestKeys.publicKeyBase64()))
                .andExpect(jsonPath("$.keys[2].privateKey").doesNotExist())
                .andReturn()
                .getResponse();
        String etag = response.getHeader("ETag");
        assertThat(etag).isNotBlank();
        mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", ACTIVE_KEY).header("If-None-Match", etag))
                .andExpect(status().isNotModified())
                .andExpect(content().string(""));
    }

    @Test
    void kioskPostNeedsNoCsrfAndBatchIsLimited() throws Exception {
        String tooLarge = "{\"events\":[" + String.join(",", Collections.nCopies(101, "{}")) + "]}";
        mvc.perform(kioskPost("/api/kiosk/events:batch", tooLarge))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "batch-too-large"));
        for (String wholeBatchError : new String[] {"{\"events\":[]}", "{}", "{\"events\":"}) {
            mvc.perform(kioskPost("/api/kiosk/events:batch", wholeBatchError))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value(PROBLEM + "validation-failed"));
        }
        // Lỗi của từng sự kiện (rỗng, direction lạ, thiếu code) không làm hỏng cả lô: 200, vào rejected[].
        mvc.perform(kioskPost("/api/kiosk/events:batch", "{\"events\":[{}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejected[0].eventId").value(""))
                .andExpect(jsonPath("$.rejected[0].type").value(PROBLEM + "validation-failed"));
        mvc.perform(kioskPost("/api/kiosk/events:batch",
                        "{\"events\":[{\"eventId\":\"x\",\"direction\":\"SIDEWAYS\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejected[0].eventId").value("x"));
    }

    @Test
    void scanClaimIsValidated() throws Exception {
        String eventId = "0b7f7c8e-6a59-4c55-9d43-8a2f0c3e1d11";
        // Mã của file vector ký lúc 11/11 01:00Z: chữ ký đúng nhưng đã hết hạn theo đồng hồ edge.
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(eventId, VALID_CODE, "T-G01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "qr-expired"));
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim("not-a-uuid", VALID_CODE, "T-G01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "validation-failed"));
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(eventId, "v2." + VALID_CODE.substring(3), "T-G01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "validation-failed"))
                .andExpect(jsonPath("$.errors[0].field").value("code"));
        mvc.perform(kioskPost("/api/kiosk/scan-claims", "{\"code\":\"" + VALID_CODE + "\",\"gateId\":\"T-G01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("eventId"));
    }

    /** C9: logout luôn 204, kể cả khi chưa đăng nhập (CSRF vẫn bắt buộc). */
    @Test
    void logoutAlwaysReturns204() throws Exception {
        mvc.perform(post("/api/auth/logout").with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/logout").with(csrf()).session(adminSession())).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/logout").session(adminSession()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "forbidden"));
    }

    /** Nghiệm thu T43 (C4): sai kiểu JSON ở một sự kiện chỉ đưa sự kiện đó vào rejected[]. */
    @Test
    void wrongJsonTypeInOneEventIsRejectedNotWholeBatch() throws Exception {
        mvc.perform(kioskPost("/api/kiosk/events:batch",
                        "{\"events\":[{\"eventId\":\"0b7f7c8e-6a59-4c55-9d43-8a2f0c3e1d12\",\"employeeId\":\"abc\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejected[0].eventId").value("0b7f7c8e-6a59-4c55-9d43-8a2f0c3e1d12"))
                .andExpect(jsonPath("$.rejected[0].type").value(PROBLEM + "validation-failed"));
    }

    /** C10: /api/kiosk/** chỉ nhận X-Kiosk-Key; session cookie hợp lệ của admin bị bỏ qua. */
    @Test
    void kioskApiIgnoresSessionCookie() throws Exception {
        MockHttpSession session = adminSession();
        mvc.perform(post("/api/admin/kiosks/NO-SUCH/revoke").with(csrf()).session(session))
                .andExpect(status().isNotFound());   // session đúng là của admin
        mvc.perform(get("/api/kiosk/keys").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value(PROBLEM + "kiosk-unauthenticated"));
        mvc.perform(get("/api/kiosk/keys").session(session).header("X-Kiosk-Key", REVOKED_KEY))
                .andExpect(status().isForbidden());
    }

    /**
     * B2: database core tạo lại thì version chạy lại từ đầu. Edge đang giữ epoch khác với version rất lớn
     * vẫn phải áp ảnh chụp mới (version nhỏ hơn).
     */
    @Test
    void snapshotWithNewEpochAndLowerVersionIsApplied() {
        long stale = 999_999_999L;
        jdbc.sql("""
                INSERT INTO edge.config_state (id, epoch, version, issued_at) VALUES (1, gen_random_uuid(), :v, now())
                ON CONFLICT (id) DO UPDATE SET epoch = EXCLUDED.epoch, version = EXCLUDED.version
                """).param("v", stale).update();
        jdbc.sql("INSERT INTO core.kiosk (id, gate_id, api_key_hash) VALUES ('T-K-EPOCH', 'T-G01', repeat('e', 64))")
                .update();

        var sent = publisher.publishNow();
        assertThat(sent.version()).isLessThan(stale);

        String coreEpoch = jdbc.sql("SELECT epoch::text FROM core.edge_config_epoch").query(String.class).single();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(jdbc.sql("SELECT epoch::text FROM edge.config_state").query(String.class).single())
                    .isEqualTo(coreEpoch);
            assertThat(jdbc.sql("SELECT version FROM edge.config_state").query(Long.class).single())
                    .isLessThan(stale);
            assertThat(jdbc.sql("SELECT count(*) FROM edge.kiosk WHERE id = 'T-K-EPOCH'").query(Integer.class).single())
                    .isEqualTo(1);
        });
    }

    /**
     * B4: kiosk được tạo lại ở core với id mới nhưng cùng API key. Bản sao ở edge không được vỡ vì
     * UNIQUE(api_key_hash): kiosk cũ REVOKED với hash tombstone, key xác thực cho kiosk mới.
     */
    @Test
    void kioskRecreatedUnderNewIdWithSameKeyDoesNotBreakSnapshot() throws Exception {
        String key = "test-key-recreated";
        for (String table : new String[] {"core.kiosk", "edge.kiosk"}) {
            jdbc.sql("INSERT INTO " + table + " (id, gate_id, api_key_hash) VALUES"
                            + " ('T-K-OLD', 'T-G01', encode(sha256(convert_to(:key, 'UTF8')), 'hex'))")
                    .param("key", key)
                    .update();
        }
        jdbc.sql("DELETE FROM core.kiosk WHERE id = 'T-K-OLD'").update();
        jdbc.sql("INSERT INTO core.kiosk (id, gate_id, api_key_hash) VALUES"
                        + " ('T-K-NEW', 'T-G02', encode(sha256(convert_to(:key, 'UTF8')), 'hex'))")
                .param("key", key)
                .update();

        long version = publisher.publishNow().version();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(
                jdbc.sql("SELECT version FROM edge.config_state").query(Long.class).single())
                .isGreaterThanOrEqualTo(version));
        assertThat(jdbc.sql("SELECT status || ' ' || api_key_hash FROM edge.kiosk WHERE id = 'T-K-OLD'")
                .query(String.class).single()).isEqualTo("REVOKED revoked:T-K-OLD");
        assertThat(jdbc.sql("SELECT status FROM edge.kiosk WHERE id = 'T-K-NEW'").query(String.class).single())
                .isEqualTo("ACTIVE");
        mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", key))
                .andExpect(status().isOk());   // xác thực được, là kiosk mới
    }

    /**
     * T43 nghiệm thu: lô hỗn hợp xử lý từng sự kiện; gửi lại cùng lô không tạo trùng ở edge lẫn core;
     * relay outbox đưa sự kiện lên core.attendance_event kèm kiosk_id lấy từ API key.
     */
    @Test
    void eventBatchIsIdempotentAndReachesCore() throws Exception {
        String granted = UUID.randomUUID().toString();
        String deniedTampered = UUID.randomUUID().toString();
        String grantedTampered = UUID.randomUUID().toString();
        String forgedFields = UUID.randomUUID().toString();
        String otherGate = UUID.randomUUID().toString();
        String batch = "{\"events\":["
                + event(granted, "T-G01", 100042, VALID_CODE, "GRANTED", null) + ","
                + event(deniedTampered, "T-G01", 100043, TAMPERED_CODE, "DENIED", "signature-invalid") + ","
                + event(grantedTampered, "T-G01", 100043, TAMPERED_CODE, "GRANTED", null) + ","
                + event(forgedFields, "T-G01", 100099, VALID_CODE, "GRANTED", null) + ","
                + event(otherGate, "X-G99", 100042, VALID_CODE, "GRANTED", null) + "]}";

        mvc.perform(kioskPost("/api/kiosk/events:batch", batch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted.length()").value(2))
                .andExpect(jsonPath("$.accepted[0]").value(granted))
                .andExpect(jsonPath("$.accepted[1]").value(deniedTampered))
                .andExpect(jsonPath("$.duplicates.length()").value(0))
                .andExpect(jsonPath("$.rejected.length()").value(3))
                .andExpect(jsonPath("$.rejected[0].eventId").value(grantedTampered))
                .andExpect(jsonPath("$.rejected[0].type").value(PROBLEM + "signature-invalid"))
                .andExpect(jsonPath("$.rejected[1].eventId").value(forgedFields))
                .andExpect(jsonPath("$.rejected[1].type").value(PROBLEM + "validation-failed"))
                .andExpect(jsonPath("$.rejected[2].eventId").value(otherGate))
                .andExpect(jsonPath("$.rejected[2].type").value(PROBLEM + "validation-failed"));

        // Gửi lại y hệt (kiosk mất response): hai sự kiện đã nhận thành duplicates, không ghi thêm.
        mvc.perform(kioskPost("/api/kiosk/events:batch", batch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted.length()").value(0))
                .andExpect(jsonPath("$.duplicates.length()").value(2));

        assertThat(countWhere("edge.edge_event", granted, deniedTampered)).isEqualTo(2);
        assertThat(countWhere("edge.outbox", granted, deniedTampered)).isEqualTo(2);
        await().atMost(Duration.ofSeconds(20)).until(() -> countWhere("core.attendance_event", granted, deniedTampered) == 2);
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql(
                        "SELECT count(*) FROM edge.outbox WHERE event_id IN (CAST(:a AS uuid), CAST(:b AS uuid)) AND published_at IS NULL")
                .param("a", granted).param("b", deniedTampered).query(Integer.class).single() == 0);
        assertThat(jdbc.sql("SELECT kiosk_id || '/' || result FROM core.attendance_event WHERE event_id = CAST(:id AS uuid)")
                .param("id", granted).query(String.class).single()).isEqualTo("T-K01/GRANTED");
    }

    /** Relay gửi lại (mất confirm, edge khởi động lại) thì core vẫn chỉ có một dòng. */
    @Test
    void republishedOutboxRowIsNotDuplicatedAtCore() throws Exception {
        String id = UUID.randomUUID().toString();
        mvc.perform(kioskPost("/api/kiosk/events:batch",
                        "{\"events\":[" + event(id, "T-G01", 100042, VALID_CODE, "GRANTED", null) + "]}"))
                .andExpect(jsonPath("$.accepted[0]").value(id));
        await().atMost(Duration.ofSeconds(20)).until(() -> countWhere("core.attendance_event", id, id) == 1);

        jdbc.sql("UPDATE edge.outbox SET published_at = NULL WHERE event_id = CAST(:id AS uuid)").param("id", id).update();
        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.sql(
                        "SELECT count(*) FROM edge.outbox WHERE event_id = CAST(:id AS uuid) AND published_at IS NOT NULL")
                .param("id", id).query(Integer.class).single() == 1);
        assertThat(countWhere("core.attendance_event", id, id)).isEqualTo(1);
    }

    /**
     * T48 điểm đứt (c), chặng edge → trung tâm: broker không phản hồi (container RabbitMQ bị pause) trong lúc
     * edge vẫn nhận lô từ kiosk. Edge vẫn trả 200 và giữ sự kiện trong edge.outbox; core không nhận gì. Broker
     * trở lại thì relay tự gửi hết (có thể gửi lại các message đã ra socket nhưng chưa có confirm), core có
     * đúng một dòng cho mỗi eventId: 0 mất, 0 trùng.
     */
    @Test
    void brokerOutageKeepsEventsInEdgeOutboxAndRelaysEachOnceAfterRecovery() throws Exception {
        int n = 20;
        List<String> ids = new java.util.ArrayList<>();
        StringBuilder batch = new StringBuilder("{\"events\":[");
        for (int i = 0; i < n; i++) {
            String id = UUID.randomUUID().toString();
            ids.add(id);
            String code = freshCode(100042, 1);
            long step = vn.edu.hcmut.tmc.qr.domain.QrCodec.decode(code).payload().timeStep();
            batch.append(i == 0 ? "" : ",").append(i % 4 == 3
                    ? event(id, "T-G01", 100042, code, "DENIED", "qr-expired")
                            .replace("\"qrTimeStep\":59811960", "\"qrTimeStep\":" + step)
                    : eventAt(id, 100042, code, step));
        }
        String body = batch.append("]}").toString();
        var docker = rabbit.getDockerClient();

        docker.pauseContainerCmd(rabbit.getContainerId()).exec();
        try {
            mvc.perform(kioskPost("/api/kiosk/events:batch", body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accepted.length()").value(n))
                    .andExpect(jsonPath("$.rejected.length()").value(0));
            // Nhiều lượt relay (2 s/lượt, chờ confirm 5 s) trôi qua mà không dòng nào được đánh dấu đã gửi.
            await().during(Duration.ofSeconds(8)).atMost(Duration.ofSeconds(12))
                    .until(() -> countIn("edge.outbox", ids, "published_at IS NULL") == n);
            assertThat(countIn("core.attendance_event", ids, "true")).isZero();
        } finally {
            docker.unpauseContainerCmd(rabbit.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(60))
                .until(() -> countIn("edge.outbox", ids, "published_at IS NULL") == 0
                        && countIn("core.attendance_event", ids, "true") == n);
        // Kiosk gửi lại cả lô (mất ack ở điểm đứt b) sau khi mọi thứ đã về: chỉ thành duplicates.
        mvc.perform(kioskPost("/api/kiosk/events:batch", body))
                .andExpect(jsonPath("$.accepted.length()").value(0))
                .andExpect(jsonPath("$.duplicates.length()").value(n));
        await().during(Duration.ofSeconds(5)).atMost(Duration.ofSeconds(8))
                .until(() -> countIn("core.attendance_event", ids, "true") == n);
        assertThat(countIn("edge.edge_event", ids, "true")).isEqualTo(n);
        assertThat(jdbc.sql("SELECT count(DISTINCT event_id) FROM core.attendance_event WHERE event_id::text IN (:ids)")
                .param("ids", ids).query(Integer.class).single()).isEqualTo(n);
    }

    private int countIn(String table, List<String> ids, String condition) {
        return jdbc.sql("SELECT count(*) FROM " + table + " WHERE event_id::text IN (:ids) AND " + condition)
                .param("ids", ids).query(Integer.class).single();
    }

    /** T43: claim mới 201; cùng kiosk + cùng eventId 201 claim gốc; khác eventId hoặc khác kiosk 409. */
    @Test
    void scanClaimIsSingleUseAcrossKiosks() throws Exception {
        String code = freshCode(100042, 1);
        String eventId = UUID.randomUUID().toString();

        String first = mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(eventId, code, "T-G01")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kioskId").value("T-K01"))
                .andExpect(jsonPath("$.gateId").value("T-G01"))
                .andReturn().getResponse().getContentAsString();
        // Kiosk thử lại sau timeout: cùng eventId -> 201, đúng claim gốc
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(eventId, code, "T-G01")))
                .andExpect(status().isCreated())
                .andExpect(content().json(first));
        // Cùng kiosk nhưng lượt quét khác (eventId khác) -> mã đã dùng
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(UUID.randomUUID().toString(), code, "T-G01")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(PROBLEM + "code-already-used"))
                .andExpect(jsonPath("$.firstKioskId").value("T-K01"))
                .andExpect(jsonPath("$.firstClaimedAt").isNotEmpty());
        // Kiosk khác, kể cả gửi đúng eventId của claim gốc -> 409
        mvc.perform(kioskPostAs(SECOND_KEY, "/api/kiosk/scan-claims", scanClaim(eventId, code, "T-G01")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.firstKioskId").value("T-K01"));
    }

    @Test
    void scanClaimRejectsBadCodesWithExactSlug() throws Exception {
        String id = UUID.randomUUID().toString();
        String good = freshCode(100042, 1);
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(id, TAMPERED_CODE, "T-G01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "signature-invalid"));
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(id, freshCode(100042, 9), "T-G01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "key-unknown"));
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(id, freshCode(100042, 2), "T-G01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "key-unknown"));   // khóa 2 REVOKED
        // Ký tự cuối của chữ ký chỉ mang 2 bit (luôn là A, Q, g hoặc w); đổi sang ký tự kế tiếp thì bit đệm
        // khác 0: qua regex nhưng base64url không chuẩn tắc.
        char last = good.charAt(good.length() - 1);
        String noncanonical = good.substring(0, good.length() - 1) + (char) (last + 1);
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(id, noncanonical, "T-G01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "qr-malformed"));
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(id, good, "OTHER-GATE")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "validation-failed"));
        assertThat(jdbc.sql("SELECT count(*) FROM edge.scan_claim WHERE event_id = CAST(:id AS uuid)")
                .param("id", id).query(Integer.class).single()).isZero();
    }

    @Test
    void revokedEmployeeGets403ButKioskKeepsWorking() throws Exception {
        jdbc.sql("INSERT INTO edge.revoked_employee (employee_id) VALUES (100099) ON CONFLICT DO NOTHING").update();
        try {
            mvc.perform(kioskPost("/api/kiosk/scan-claims",
                            scanClaim(UUID.randomUUID().toString(), freshCode(100099, 1), "T-G01")))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.type").value(PROBLEM + "employee-revoked"));
            mvc.perform(get("/api/kiosk/revocations").header("X-Kiosk-Key", ACTIVE_KEY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.version").isNumber())
                    .andExpect(jsonPath("$.generatedAt").isNotEmpty())
                    .andExpect(jsonPath("$.revokedEmployeeIds[0]").value(100099))
                    .andExpect(jsonPath("$.revokedKeyVersions[0]").value(2));
        } finally {
            jdbc.sql("DELETE FROM edge.revoked_employee WHERE employee_id = 100099").update();
        }
    }

    /** Hai claim cùng mã chạy đồng thời: đúng một 201, còn lại 409, không bao giờ 5xx. */
    @Test
    void concurrentClaimsNeverReturn5xx() throws Exception {
        String code = freshCode(100042, 1);
        int n = 8;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(n);
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                String key = i % 2 == 0 ? ACTIVE_KEY : SECOND_KEY;
                results.add(pool.submit(() -> {
                    start.await();
                    return mvc.perform(kioskPostAs(key, "/api/kiosk/scan-claims",
                            scanClaim(UUID.randomUUID().toString(), code, "T-G01"))).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new java.util.ArrayList<>();
            for (var f : results) {
                statuses.add(f.get(30, java.util.concurrent.TimeUnit.SECONDS));
            }
            assertThat(statuses).containsOnly(201, 409);
            assertThat(statuses).filteredOn(st -> st == 201).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    /** Hai kiosk offline cùng cho qua một mã: core ghi audit ATTENDANCE_CODE_REUSED khi đồng bộ (UC-21). */
    @Test
    void sameCodeGrantedAtTwoKiosksIsAudited() throws Exception {
        String code = freshCode(100042, 1);
        String nonce = nonceOf(code);
        long step = vn.edu.hcmut.tmc.qr.domain.QrCodec.decode(code).payload().timeStep();
        String e1 = UUID.randomUUID().toString();
        String e2 = UUID.randomUUID().toString();
        mvc.perform(kioskPost("/api/kiosk/events:batch",
                        "{\"events\":[" + eventAt(e1, 100042, code, step) + "]}"))
                .andExpect(jsonPath("$.accepted[0]").value(e1));
        mvc.perform(kioskPostAs(SECOND_KEY, "/api/kiosk/events:batch",
                        "{\"events\":[" + eventAt(e2, 100042, code, step) + "]}"))
                .andExpect(jsonPath("$.accepted[0]").value(e2));

        await().atMost(Duration.ofSeconds(20)).until(() -> countWhere("core.attendance_event", e1, e2) == 2);
        String detail = jdbc.sql("SELECT detail::text FROM core.audit_log"
                        + " WHERE action = 'ATTENDANCE_CODE_REUSED' AND detail->>'nonce' = :nonce")
                .param("nonce", nonce).query(String.class).single();
        assertThat(detail).contains("T-K01").contains("T-K04").contains(e1).contains(e2);
    }

    /** Mã QR v1 hợp lệ cho bước thời gian hiện tại, nonce ngẫu nhiên, ký bằng khóa test keyVersion 1. */
    private static String freshCode(long employeeId, int keyVersion) throws Exception {
        byte[] nonce = new byte[8];
        new java.security.SecureRandom().nextBytes(nonce);
        var payload = new vn.edu.hcmut.tmc.qr.domain.QrPayload(employeeId,
                java.time.Instant.now().getEpochSecond() / 30, keyVersion, nonce);
        byte[] seed = java.util.Base64.getUrlDecoder().decode(TEST_PRIVATE_SEED);
        byte[] pkcs8 = new byte[16 + 32];
        System.arraycopy(java.util.HexFormat.of().parseHex("302e020100300506032b657004220420"), 0, pkcs8, 0, 16);
        System.arraycopy(seed, 0, pkcs8, 16, 32);
        var key = java.security.KeyFactory.getInstance("Ed25519")
                .generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pkcs8));
        var signer = java.security.Signature.getInstance("Ed25519");
        signer.initSign(key);
        signer.update(vn.edu.hcmut.tmc.qr.domain.QrCodec.signingInput(payload));
        return vn.edu.hcmut.tmc.qr.domain.QrCodec.encode(payload, signer.sign());
    }

    private static String eventAt(String eventId, long employeeId, String code, long step) {
        return event(eventId, "T-G01", employeeId, code, "GRANTED", null)
                .replace("\"qrTimeStep\":59811960", "\"qrTimeStep\":" + step);
    }

    private int countWhere(String table, String id1, String id2) {
        return jdbc.sql("SELECT count(*) FROM " + table + " WHERE event_id IN (CAST(:a AS uuid), CAST(:b AS uuid))")
                .param("a", id1).param("b", id2).query(Integer.class).single();
    }

    private static String event(String eventId, String gateId, long employeeId, String code, String result,
            String denyReason) {
        return "{\"eventId\":\"" + eventId + "\",\"gateId\":\"" + gateId + "\",\"employeeId\":" + employeeId
                + ",\"direction\":\"IN\",\"scannedAt\":\"2026-11-11T08:00:07.300+07:00\",\"code\":\"" + code
                + "\",\"qrTimeStep\":59811960,\"keyVersion\":1,\"nonce\":\"" + nonceOf(code)
                + "\",\"result\":\"" + result + "\",\"denyReason\":"
                + (denyReason == null ? "null" : "\"" + denyReason + "\"") + ",\"recordedOffline\":true}";
    }

    /** nonce = base64url của byte 10..17 trong payload. */
    private static String nonceOf(String code) {
        byte[] payload = java.util.Base64.getUrlDecoder().decode(code.split("\\.")[1]);
        return java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(java.util.Arrays.copyOfRange(payload, 10, 18));
    }

    private static MockHttpServletRequestBuilder kioskPost(String path, String body) {
        return kioskPostAs(ACTIVE_KEY, path, body);
    }

    private static MockHttpServletRequestBuilder kioskPostAs(String kioskKey, String path, String body) {
        return post(path).header("X-Kiosk-Key", kioskKey).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String scanClaim(String eventId, String code, String gateId) {
        return "{\"eventId\":\"" + eventId + "\",\"code\":\"" + code + "\",\"gateId\":\"" + gateId + "\"}";
    }

    /** Session như sau khi admin đăng nhập: SecurityContext lưu trong HttpSession. */
    private static MockHttpSession adminSession() {
        var auth = UsernamePasswordAuthenticationToken.authenticated("A001", null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(auth));
        return session;
    }

    private MockHttpSession loginEmployee() throws Exception {
        var result = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeCode\":\"E001\",\"password\":\"dev-password\"}"))
                .andExpect(status().isNoContent())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
