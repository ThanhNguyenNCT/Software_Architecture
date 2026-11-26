package vn.edu.hcmut.tmc.turnstile.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.turnstile.config.GateConfig;
import vn.edu.hcmut.tmc.turnstile.config.GateConfigStore;
import vn.edu.hcmut.tmc.turnstile.stream.GateOpened;
import vn.edu.hcmut.tmc.turnstile.stream.GateRejected;
import vn.edu.hcmut.tmc.turnstile.support.MutableClock;
import vn.edu.hcmut.tmc.turnstile.support.RecordingSink;
import vn.edu.hcmut.tmc.turnstile.support.TestBeans;

@SpringBootTest
@Import(TestBeans.class)
class GateApiTest {

    /** Chỉ dùng trong các body 400 (không bao giờ mở được). */
    static final String ID = "0b8f3c2e-6a1d-4e7b-9f10-2c5d8a7e4b31";

    @Autowired
    WebApplicationContext context;
    @Autowired
    GateConfigStore store;
    @Autowired
    MutableClock clock;
    @Autowired
    RecordingSink sink;
    MockMvc mvc;
    String id;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        clock.set(TestBeans.T0);
        store.replace(store.defaults());
        sink.clear();
        id = UUID.randomUUID().toString();
    }

    static String body(String id) {
        return "{\"eventId\":\"" + id + "\",\"employeeId\":100042,\"direction\":\"IN\"}";
    }

    ResultActions open(String gateId, String body) throws Exception {
        return mvc.perform(post("/gates/{gateId}/open", gateId).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    ResultActions reject(String gateId, String body) throws Exception {
        return mvc.perform(post("/gates/{gateId}/reject", gateId).contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    static ResultMatcher problem400() {
        return result -> {
            status().isBadRequest().match(result);
            content().contentTypeCompatibleWith("application/problem+json").match(result);
            jsonPath("$.type").value(endsWith("validation-failed")).match(result);
        };
    }

    @Test
    void open200() throws Exception {
        open("BD-G01", body(id)).andExpect(status().isOk())
                .andExpect(content().json("{\"opened\":true,\"latencyMs\":120}", JsonCompareMode.STRICT));
        assertThat(sink.events()).singleElement().isInstanceOf(GateOpened.class);
    }

    @Test
    void sameEventIdDifferentCaseIsReplay() throws Exception { // Review Focus 5
        open("BD-G01", body(id)).andExpect(status().isOk());
        open("BD-G01", body(id.toUpperCase())).andExpect(status().isOk())
                .andExpect(jsonPath("$.latencyMs").value(120));
        assertThat(sink.events()).hasSize(1);
    }

    @Test
    void open503Problem() throws Exception {
        store.replace(new GateConfig(0, 1));
        open("BD-G01", body(id)).andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.type").value("https://tmc.example/problems/gate-unavailable"))
                .andExpect(jsonPath("$.title").value("Cổng không phản hồi"))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.detail").value("Cổng BD-G01 không phản hồi sau 0 ms."));
    }

    @Test
    void retryAfter503CanOpen() throws Exception {
        store.replace(new GateConfig(0, 1));
        open("BD-G01", body(id)).andExpect(status().isServiceUnavailable());
        store.replace(new GateConfig(0, 0));
        open("BD-G01", body(id)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", "[]", "{", "\"x\"",
            "{\"eventId\":\"x\",\"employeeId\":1,\"direction\":\"IN\"}",
            "{\"eventId\":null,\"employeeId\":1,\"direction\":\"IN\"}",
            "{\"eventId\":\"" + ID + "\",\"employeeId\":0,\"direction\":\"IN\"}",
            "{\"eventId\":\"" + ID + "\",\"employeeId\":\"100042\",\"direction\":\"IN\"}",
            "{\"eventId\":\"" + ID + "\",\"employeeId\":1.5,\"direction\":\"IN\"}",
            "{\"eventId\":\"" + ID + "\",\"employeeId\":9223372036854775808,\"direction\":\"IN\"}",
            "{\"eventId\":\"" + ID + "\",\"employeeId\":1,\"direction\":\"SIDEWAYS\"}",
            "{\"eventId\":\"" + ID + "\",\"employeeId\":1}",
            "{\"eventId\":\"" + ID + "\",\"employeeId\":1,\"direction\":\"IN\",\"x\":1}"})
    void open400(String b) throws Exception {
        open("BD-G01", b).andExpect(problem400());
        assertThat(sink.events()).isEmpty();
    }

    @Test
    void badGateIdInPath400() throws Exception {
        open("a b", body(id)).andExpect(problem400());
        open("G".repeat(65), body(id)).andExpect(problem400());
        mvc.perform(get("/gates/{gateId}/status", "a b")).andExpect(problem400());
        reject("a b", "{\"reason\":\"qr-expired\"}").andExpect(problem400());
        assertThat(sink.events()).isEmpty();
    }

    @Test
    void reject204WithNullEventId() throws Exception {
        reject("BD-G01", "{\"reason\":\"qr-malformed\"}").andExpect(status().isNoContent());
        assertThat(sink.events()).singleElement()
                .isEqualTo(new GateRejected("BD-G01", null, "qr-malformed", clock.instant()));
    }

    @Test
    void reject204WithEventId() throws Exception {
        reject("BD-G01", "{\"eventId\":\"" + id + "\",\"reason\":\"qr-expired\"}").andExpect(status().isNoContent());
        assertThat(sink.events()).singleElement()
                .isEqualTo(new GateRejected("BD-G01", UUID.fromString(id), "qr-expired", clock.instant()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"reason\":\"Mã hết hạn\"}", "{\"reason\":\"\"}",
            "{\"reason\":\"qr-expired\",\"x\":1}", "{\"reason\":\"qr-expired\",\"eventId\":\"x\"}",
            "{\"reason\":null}", "{\"reason\":1}", "null"})
    void reject400(String b) throws Exception {
        reject("BD-G01", b).andExpect(problem400());
        assertThat(sink.events()).isEmpty();
    }

    @Test
    void reject400TooLongReason() throws Exception {
        reject("BD-G01", "{\"reason\":\"" + "a".repeat(65) + "\"}").andExpect(problem400());
    }

    @Test
    void statusShapeKeepsNullKey() throws Exception {
        mvc.perform(get("/gates/BD-G99/status")).andExpect(status().isOk())
                .andExpect(content().json("{\"gateId\":\"BD-G99\",\"state\":\"CLOSED\",\"lastEventAt\":null}",
                        JsonCompareMode.STRICT));
    }

    @Test
    void statusAfterOpenIsOpenWithIsoTime() throws Exception {
        open("T-STATUS", body(id)); // gateId riêng của test này
        mvc.perform(get("/gates/T-STATUS/status")).andExpect(jsonPath("$.state").value("OPEN"))
                .andExpect(jsonPath("$.lastEventAt").value("2026-11-11T01:00:00.120Z"));
    }
}
