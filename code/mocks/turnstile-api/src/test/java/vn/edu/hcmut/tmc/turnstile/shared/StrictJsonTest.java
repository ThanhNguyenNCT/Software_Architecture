package vn.edu.hcmut.tmc.turnstile.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class StrictJsonTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final Set<String> F = Set.of("a", "b");

    static JsonNode j(String s) {
        return JSON.readTree(s);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "\"x\"", "1"})
    void bodyMustBeObject(String body) { // Review Focus 3
        assertThatThrownBy(() -> StrictJson.object(j(body), F))
                .isInstanceOf(ValidationFailedException.class).hasMessage("body phải là object JSON");
    }

    @Test
    void unknownFieldRejected() {
        assertThatThrownBy(() -> StrictJson.object(j("{\"a\":1,\"z\":2}"), F)).hasMessage("trường lạ: z");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"a\":\"100042\"}", "{\"a\":1.5}", "{\"a\":9223372036854775808}", "{\"a\":0}", "{}"})
    void integerIsStrict(String body) { // Review Focus 3
        assertThatThrownBy(() -> StrictJson.integer(j(body), "a", 1, Long.MAX_VALUE))
                .isInstanceOf(ValidationFailedException.class);
    }

    @Test
    void integerInRange() {
        assertThat(StrictJson.integer(j("{\"a\":100042}"), "a", 1, Long.MAX_VALUE)).isEqualTo(100042L);
        assertThatThrownBy(() -> StrictJson.integer(j("{\"a\":10001}"), "a", 0, 10000))
                .hasMessage("a ngoài khoảng [0, 10000]");
    }

    @Test
    void numberAcceptsJsonIntegers() { // Review Focus 4
        assertThat(StrictJson.number(j("{\"a\":1}"), "a", 0, 1)).isEqualTo(1.0);
        assertThat(StrictJson.number(j("{\"a\":0}"), "a", 0, 1)).isZero();
        assertThatThrownBy(() -> StrictJson.number(j("{\"a\":\"0.2\"}"), "a", 0, 1))
                .isInstanceOf(ValidationFailedException.class);
        assertThatThrownBy(() -> StrictJson.number(j("{\"a\":1.01}"), "a", 0, 1))
                .hasMessage("a ngoài khoảng [0.0, 1.0]");
    }

    @Test
    void boolMustBeBoolean() {
        assertThat(StrictJson.bool(j("{\"a\":false}"), "a")).isFalse();
        assertThatThrownBy(() -> StrictJson.bool(j("{\"a\":\"false\"}"), "a")).hasMessage("a phải là boolean");
        assertThatThrownBy(() -> StrictJson.bool(j("{}"), "a")).hasMessage("thiếu a");
    }

    @Test
    void nullableInstantNeedsKeyButAcceptsNull() {
        assertThat(StrictJson.nullableInstant(j("{\"a\":null}"), "a")).isEmpty();
        assertThat(StrictJson.nullableInstant(j("{\"a\":\"2026-11-11T07:58:40+07:00\"}"), "a"))
                .contains(Instant.parse("2026-11-11T00:58:40Z"));
        assertThatThrownBy(() -> StrictJson.nullableInstant(j("{}"), "a")).hasMessage("thiếu a");
        assertThatThrownBy(() -> StrictJson.nullableInstant(j("{\"a\":\"hôm qua\"}"), "a"))
                .isInstanceOf(ValidationFailedException.class);
    }

    @Test
    void optionalUuidAllowsMissingAndNull() {
        assertThat(StrictJson.optionalUuid(j("{}"), "a")).isEmpty();
        assertThat(StrictJson.optionalUuid(j("{\"a\":null}"), "a")).isEmpty();
        assertThatThrownBy(() -> StrictJson.optionalUuid(j("{\"a\":\"x\"}"), "a")).hasMessage("a không hợp lệ");
    }

    @Test
    void uuidIsCaseInsensitive() { // Review Focus 5
        assertThat(StrictJson.uuid(j("{\"a\":\"0B8F3C2E-6A1D-4E7B-9F10-2C5D8A7E4B31\"}"), "a"))
                .isEqualTo(UUID.fromString("0b8f3c2e-6a1d-4e7b-9f10-2c5d8a7e4b31"));
    }

    @Test
    void uuidRejectsLooseForms() {
        // UUID.fromString nhận cả "1-1-1-1-1"; hợp đồng đòi dạng chuẩn 8-4-4-4-12.
        assertThatThrownBy(() -> StrictJson.uuid(j("{\"a\":\"1-1-1-1-1\"}"), "a")).hasMessage("a không hợp lệ");
    }

    @Test
    void oneOfRequiresListedValue() {
        assertThat(StrictJson.oneOf(j("{\"a\":\"IN\"}"), "a", Set.of("IN", "OUT"))).isEqualTo("IN");
        assertThatThrownBy(() -> StrictJson.oneOf(j("{\"a\":\"in\"}"), "a", Set.of("IN", "OUT")))
                .isInstanceOf(ValidationFailedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a b", "BD/G01", "Ä"})
    void pathIdRejectsBadIds(String id) {
        assertThatThrownBy(() -> StrictJson.pathId(id, "gateId")).hasMessage("gateId không hợp lệ");
    }

    @Test
    void pathIdLengthLimit() {
        assertThat(StrictJson.pathId("G".repeat(64), "gateId")).hasSize(64);
        assertThatThrownBy(() -> StrictJson.pathId("G".repeat(65), "gateId"))
                .isInstanceOf(ValidationFailedException.class);
    }

    @Test
    void reasonPattern() {
        assertThat(StrictJson.text(j("{\"r\":\"http-503\"}"), "r", StrictJson.REASON)).isEqualTo("http-503");
        assertThatThrownBy(() -> StrictJson.text(j("{\"r\":\"Mã hết hạn\"}"), "r", StrictJson.REASON))
                .hasMessage("r không hợp lệ");
    }

    @Test
    void gateUnavailableMessage() {
        assertThat(new GateUnavailableException("BD-G01", 120)).hasMessage("Cổng BD-G01 không phản hồi sau 120 ms.");
    }
}
