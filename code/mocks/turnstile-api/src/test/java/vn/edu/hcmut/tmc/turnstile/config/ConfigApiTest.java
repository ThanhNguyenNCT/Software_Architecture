package vn.edu.hcmut.tmc.turnstile.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.turnstile.support.MutableClock;
import vn.edu.hcmut.tmc.turnstile.support.RecordingSink;
import vn.edu.hcmut.tmc.turnstile.support.TestBeans;

@SpringBootTest
@Import({TestBeans.class, BoomController.class})
class ConfigApiTest {

    @Autowired
    WebApplicationContext context;
    @Autowired
    GateConfigStore store;
    @Autowired
    MutableClock clock;
    @Autowired
    RecordingSink sink;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        clock.set(TestBeans.T0);
        store.replace(store.defaults());
        sink.clear();
    }

    ResultActions put(String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.put("/gates/config")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void getReturnsDefaults() throws Exception {
        mvc.perform(get("/gates/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.latencyMs").value(120)).andExpect(jsonPath("$.failureRate").value(0.0));
    }

    @Test
    void putThenGet() throws Exception {
        put("{\"latencyMs\":1500,\"failureRate\":0.2}").andExpect(status().isNoContent());
        mvc.perform(get("/gates/config")).andExpect(jsonPath("$.latencyMs").value(1500))
                .andExpect(jsonPath("$.failureRate").value(0.2));
    }

    @Test
    void integerFailureRateAccepted() throws Exception { // Review Focus 4
        put("{\"latencyMs\":0,\"failureRate\":1}").andExpect(status().isNoContent());
        assertThat(store.current()).isEqualTo(new GateConfig(0, 1.0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"latencyMs\":10001,\"failureRate\":0}", "{\"latencyMs\":-1,\"failureRate\":0}",
            "{\"latencyMs\":1.5,\"failureRate\":0}", "{\"latencyMs\":\"120\",\"failureRate\":0}",
            "{\"latencyMs\":0,\"failureRate\":1.5}", "{\"latencyMs\":0,\"failureRate\":-0.1}",
            "{\"latencyMs\":0,\"failureRate\":\"0.2\"}", "{\"latencyMs\":0}", "{\"failureRate\":0}",
            "{\"latencyMs\":0,\"failureRate\":0,\"x\":1}", "null", "{", "[]", ""})
    void invalidConfigIs400Problem(String body) throws Exception {
        put(body).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.type").value("https://tmc.example/problems/validation-failed"))
                .andExpect(jsonPath("$.title").value("Dữ liệu không hợp lệ"))
                .andExpect(jsonPath("$.status").value(400));
        assertThat(store.current()).isEqualTo(store.defaults());
    }

    @Test
    void wrongContentTypeStillProblemJson() throws Exception {
        mvc.perform(MockMvcRequestBuilders.put("/gates/config").contentType("text/plain").content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void unexpectedErrorIsGeneric500WithoutLeak() throws Exception {
        mvc.perform(get("/test/boom")).andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("Lỗi nội bộ của turnstile-mock."))
                .andExpect(content().string(not(containsString("bí mật nội bộ"))));
    }
}
