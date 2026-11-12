package vn.edu.hcmut.tmc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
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
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigPublisher;
import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * Khởi động đủ hai vai (core,edge) trên PostgreSQL + RabbitMQ thật (Testcontainers), Flyway chạy
 * V1, và chuỗi security chặn đúng chỗ. Endpoint chưa hiện thực (T42) trả 501.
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
    // Vector valid-current-step trong docs/api/test-vectors/qr-v1.json
    private static final String VALID_CODE = "v1.AAGGygOQqHgAAbZW-2NKRf3T."
            + "jJsFG-qjfT1ONbZkr_CUFUNaNkjkpuCtUF6K6FOwUu1BZxeBFjWkxZf4WGb6ujG_g7Q9cFhpeJhrAmvbacMcDA";
    // Vector tampered-payload: employeeId đổi 100042 -> 100043 sau khi ký
    private static final String TAMPERED_CODE = "v1.AAGGywOQqHgAAaKggOHW5abe."
            + "L8rkV1eP2GuudYSIE3THqZgKrOFgJqxRzTRkTBC9k-tvumAnIC__Rok7EhX6SJ-XUNTrMcFHifJ_QkTgrk7nDw";
    // Public key của keyVersion 1 trong file vector (TEST ONLY)
    private static final String TEST_PUBLIC_KEY = "ZA94wMdYBwrC0BhEcsbXEFZFmnc1qQTfPEUSa_rBBmM";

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
        // core.kiosk là sổ gốc; edge.kiosk là bản sao. Ghi cả hai để ảnh chụp định kỳ không ghi đè.
        for (String table : new String[] {"core.kiosk", "edge.kiosk"}) {
            jdbc.sql("INSERT INTO " + table + " (id, gate_id, api_key_hash, status) VALUES"
                            + " ('T-K01', 'T-G01', encode(sha256(convert_to(:active, 'UTF8')), 'hex'), 'ACTIVE'),"
                            + " ('T-K02', 'T-G01', encode(sha256(convert_to(:revoked, 'UTF8')), 'hex'), 'REVOKED'),"
                            + " ('T-K03', 'T-G01', encode(sha256(convert_to(:toRevoke, 'UTF8')), 'hex'), 'ACTIVE')"
                            + " ON CONFLICT (id) DO NOTHING")
                    .param("active", ACTIVE_KEY)
                    .param("revoked", REVOKED_KEY)
                    .param("toRevoke", TO_REVOKE_KEY)
                    .update();
        }
        // Khóa test của file vector, để edge xác minh lại được sự kiện GRANTED (đi qua ảnh chụp như thật).
        jdbc.sql("""
                INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after)
                VALUES (1, :pk, 'ACTIVE', '2026-11-01T00:00:00Z', '2027-11-01T00:00:00Z')
                ON CONFLICT (key_version) DO NOTHING
                """)
                .param("pk", java.util.Base64.getUrlDecoder().decode(TEST_PUBLIC_KEY))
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
        String body = "{\"employeeCode\":\"E001\",\"password\":\"x\"}";
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(PROBLEM + "forbidden"));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotImplemented());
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
                .andExpect(status().isNotImplemented());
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
        mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", ACTIVE_KEY))
                .andExpect(status().isNotImplemented());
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
        mvc.perform(kioskPost("/api/kiosk/scan-claims", scanClaim(eventId, VALID_CODE, "T-G01")))
                .andExpect(status().isNotImplemented());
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
                .andExpect(status().isNotImplemented());   // xác thực được, là kiosk mới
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
        return post(path).header("X-Kiosk-Key", ACTIVE_KEY).contentType(MediaType.APPLICATION_JSON).content(body);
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
}
