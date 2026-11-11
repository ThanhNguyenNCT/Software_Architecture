package vn.edu.hcmut.tmc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigPublisher;
import vn.edu.hcmut.tmc.edgesync.EdgeConfigSnapshot;
import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * Vai edge chạy một mình (nhà máy tách khỏi trung tâm, ADR-06): không có đăng nhập, không bean nào của
 * core, vẫn phục vụ {@code /api/kiosk/**} và {@code /actuator/health}. Mã nhà máy riêng để queue cấu hình
 * không tranh message với context core,edge.
 */
@SpringBootTest(properties = {"tmc.edge.site-id=T-EDGE-ONLY", "tmc.edge-config.republish-interval=1h"})
@ActiveProfiles("edge")
@Import(TestcontainersConfiguration.class)
class EdgeOnlyContextTests {

    private static final String KEY = "test-key-edge-only";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    RabbitTemplate rabbit;

    @Test
    void startsWithoutCoreBeansAndServesKioskApi() throws Exception {
        ApplicationContext ctx = context;
        assertThat(ctx.getBeanNamesForType(UserDetailsService.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(AuthenticationManager.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(EdgeConfigPublisher.class)).isEmpty();

        // Container dùng chung với context có core: ghi vào sổ gốc rồi tự gửi một ảnh chụp như core sẽ gửi
        // (version mới nhất), chờ edge áp. Ảnh chụp cũ hơn còn trên đường đi sẽ bị bỏ qua, nên không thể
        // chuyển T-EO-K01 sang REVOKED giữa chừng.
        jdbc.sql("INSERT INTO core.kiosk (id, gate_id, api_key_hash) VALUES"
                        + " ('T-EO-K01', 'T-G01', encode(sha256(convert_to(:key, 'UTF8')), 'hex'))"
                        + " ON CONFLICT (id) DO NOTHING")
                .param("key", KEY)
                .update();
        long version = jdbc.sql("SELECT nextval('core.edge_config_version')").query(Long.class).single();
        String epoch = jdbc.sql("SELECT epoch::text FROM core.edge_config_epoch").query(String.class).single();
        List<EdgeConfigSnapshot.KioskEntry> kiosks = jdbc
                .sql("SELECT id, gate_id, api_key_hash, status FROM core.kiosk ORDER BY id")
                .query(EdgeConfigSnapshot.KioskEntry.class).list();
        rabbit.convertAndSend("tmc.edge-config", "",
                new EdgeConfigSnapshot(epoch, version, Instant.now(), List.of(), kiosks, List.of()));
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc
                .sql("SELECT count(*) FROM edge.config_state WHERE epoch::text = :e AND version >= :v")
                .param("e", epoch).param("v", version).query(Integer.class).single() == 1);
        assertThat(jdbc.sql("SELECT status FROM edge.kiosk WHERE id = 'T-EO-K01'").query(String.class).single())
                .isEqualTo("ACTIVE");
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/api/kiosk/keys"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value("https://tmc.example/problems/kiosk-unauthenticated"));
        mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", KEY))
                .andExpect(status().isNotImplemented());
        // Không có đăng nhập ở edge: endpoint của core bị chặn.
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().is4xxClientError());
        mvc.perform(get("/api/me")).andExpect(status().is4xxClientError());
    }
}
