package vn.edu.hcmut.tmc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.support.TestcontainersConfiguration;

/** Vai core chạy một mình: không có Device API, không listener cấu hình edge; đăng nhập/CSRF vẫn chạy. */
@SpringBootTest(properties = "tmc.edge-config.republish-interval=1h")
@ActiveProfiles("core")
@Import(TestcontainersConfiguration.class)
class CoreOnlyContextTests {

    @Autowired
    WebApplicationContext context;

    @Test
    void startsWithoutEdgeBeans() throws Exception {
        assertThat(context.containsBean("kioskChain")).isFalse();
        assertThat(context.containsBean("edgeConfigQueue")).isFalse();
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized()).andExpect(cookie().exists("XSRF-TOKEN"));
        mvc.perform(get("/api/kiosk/keys").header("X-Kiosk-Key", "any")).andExpect(status().is4xxClientError());
    }
}
