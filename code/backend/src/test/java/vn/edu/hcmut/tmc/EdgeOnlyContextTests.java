package vn.edu.hcmut.tmc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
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
import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/**
 * Vai edge chạy một mình (nhà máy tách khỏi trung tâm, ADR-06): không có đăng nhập, không bean nào của
 * core, vẫn phục vụ {@code /api/kiosk/**} và {@code /actuator/health}. Mã nhà máy riêng để queue cấu hình
 * không tranh message với context core,edge.
 */
@SpringBootTest(properties = "tmc.edge.site-id=T-EDGE-ONLY")
@ActiveProfiles("edge")
@Import(TestcontainersConfiguration.class)
class EdgeOnlyContextTests {

    private static final String KEY = "test-key-edge-only";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Test
    void startsWithoutCoreBeansAndServesKioskApi() throws Exception {
        ApplicationContext ctx = context;
        assertThat(ctx.getBeanNamesForType(UserDetailsService.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(AuthenticationManager.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(EdgeConfigPublisher.class)).isEmpty();

        // Container dùng chung với context có core: ghi cả sổ gốc để ảnh chụp của core không thu hồi kiosk này.
        for (String table : new String[] {"core.kiosk", "edge.kiosk"}) {
            jdbc.sql("INSERT INTO " + table + " (id, gate_id, api_key_hash) VALUES"
                            + " ('T-EO-K01', 'T-G01', encode(sha256(convert_to(:key, 'UTF8')), 'hex'))"
                            + " ON CONFLICT (id) DO NOTHING")
                    .param("key", KEY)
                    .update();
        }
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
