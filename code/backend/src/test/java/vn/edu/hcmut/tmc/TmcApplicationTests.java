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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * Khởi động đủ hai vai (core,edge) trên PostgreSQL + RabbitMQ thật (Testcontainers), Flyway chạy
 * V1, và chuỗi security chặn đúng chỗ. Logic nghiệp vụ (T42–T44) chưa có nên endpoint trả 501.
 */
@SpringBootTest
@ActiveProfiles({"core", "edge"})
@Import(TestcontainersConfiguration.class)
class TmcApplicationTests {

    private static final String PROBLEM = "https://tmc.example/problems/";
    // Key gốc kiosk gửi qua X-Kiosk-Key; DB chỉ lưu SHA-256 (xem setUp)
    private static final String ACTIVE_KEY = "test-key-active";
    private static final String REVOKED_KEY = "test-key-revoked";
    private static final String TO_REVOKE_KEY = "test-key-to-revoke";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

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
    }

    @Test
    void flywayCreatedBothSchemas() {
        Integer applied = jdbc.sql("SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success")
                .query(Integer.class).single();
        assertThat(applied).isEqualTo(1);
        for (String table : new String[] {"core.employee", "core.app_user", "core.user_role", "core.signing_key",
                "core.kiosk", "core.attendance_event", "core.audit_log", "edge.config_state", "edge.kiosk",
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
        mvc.perform(post("/api/kiosk/events:batch").header("X-Kiosk-Key", ACTIVE_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(tooLarge))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "batch-too-large"));
        mvc.perform(post("/api/kiosk/events:batch").header("X-Kiosk-Key", ACTIVE_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"events\":[{}]}"))
                .andExpect(status().isNotImplemented());
    }

    @Test
    void scanClaimIsValidated() throws Exception {
        mvc.perform(post("/api/kiosk/scan-claims").header("X-Kiosk-Key", ACTIVE_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeId\":4294967296,\"timeStep\":1,\"keyVersion\":1,"
                                + "\"nonce\":\"AAAAAAAAAAA\",\"gateId\":\"T-G01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value(PROBLEM + "validation-failed"))
                .andExpect(jsonPath("$.errors[0].field").value("employeeId"));
    }
}
