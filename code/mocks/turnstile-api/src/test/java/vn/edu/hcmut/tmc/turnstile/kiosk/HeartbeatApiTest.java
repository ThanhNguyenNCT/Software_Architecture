package vn.edu.hcmut.tmc.turnstile.kiosk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.turnstile.stream.KioskHeartbeat;
import vn.edu.hcmut.tmc.turnstile.support.MutableClock;
import vn.edu.hcmut.tmc.turnstile.support.RecordingSink;
import vn.edu.hcmut.tmc.turnstile.support.TestBeans;

@SpringBootTest
@Import(TestBeans.class)
class HeartbeatApiTest {

    @Autowired
    WebApplicationContext context;
    @Autowired
    MutableClock clock;
    @Autowired
    RecordingSink sink;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        clock.set(TestBeans.T0);
        sink.clear();
    }

    ResultActions hb(String kioskId, String body) throws Exception {
        return mvc.perform(post("/gates/kiosks/{kioskId}/heartbeat", kioskId)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static ResultMatcher problem400() {
        return result -> {
            status().isBadRequest().match(result);
            content().contentTypeCompatibleWith("application/problem+json").match(result);
            jsonPath("$.type").value(endsWith("validation-failed")).match(result);
        };
    }

    @Test
    void heartbeat204AndPublished() throws Exception {
        hb("BD-K01", "{\"online\":false,\"outboxSize\":12,\"lastSyncAt\":\"2026-11-11T07:58:40+07:00\"}")
                .andExpect(status().isNoContent());
        assertThat(sink.events()).singleElement().isEqualTo(
                new KioskHeartbeat("BD-K01", false, 12, Instant.parse("2026-11-11T00:58:40Z"), clock.instant()));
    }

    @Test
    void nullLastSyncAtAccepted() throws Exception {
        hb("BD-K01", "{\"online\":true,\"outboxSize\":0,\"lastSyncAt\":null}").andExpect(status().isNoContent());
        assertThat(sink.events()).singleElement()
                .isEqualTo(new KioskHeartbeat("BD-K01", true, 0, null, clock.instant()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"online\":true,\"outboxSize\":0}", "{\"outboxSize\":0,\"lastSyncAt\":null}",
            "{\"online\":\"false\",\"outboxSize\":0,\"lastSyncAt\":null}",
            "{\"online\":true,\"outboxSize\":-1,\"lastSyncAt\":null}",
            "{\"online\":true,\"outboxSize\":1.5,\"lastSyncAt\":null}",
            "{\"online\":true,\"lastSyncAt\":null}",
            "{\"online\":true,\"outboxSize\":0,\"lastSyncAt\":\"hôm qua\"}",
            "{\"online\":true,\"outboxSize\":0,\"lastSyncAt\":0}",
            "{\"online\":true,\"outboxSize\":0,\"lastSyncAt\":null,\"x\":1}", "null", "[]", "{"})
    void heartbeat400(String b) throws Exception {
        hb("BD-K01", b).andExpect(problem400());
        assertThat(sink.events()).isEmpty();
    }

    @Test
    void badKioskId400() throws Exception {
        hb("a b", "{\"online\":true,\"outboxSize\":0,\"lastSyncAt\":null}").andExpect(problem400());
        hb("K".repeat(65), "{\"online\":true,\"outboxSize\":0,\"lastSyncAt\":null}").andExpect(problem400());
        assertThat(sink.events()).isEmpty();
    }
}
