package vn.edu.hcmut.tmc.attendance.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import vn.edu.hcmut.tmc.attendance.application.IngestEventBatch.Item;
import vn.edu.hcmut.tmc.attendance.domain.Direction;
import vn.edu.hcmut.tmc.attendance.domain.ScanResult;

class EventParserTest {

    static final String CODE = "v1.AAGGygOQqHgAAbZW-2NKRf3T."
            + "jJsFG-qjfT1ONbZkr_CUFUNaNkjkpuCtUF6K6FOwUu1BZxeBFjWkxZf4WGb6ujG_g7Q9cFhpeJhrAmvbacMcDA";
    static final String EVENT_ID = "0b8f3c2e-6a1d-4e7b-9f10-2c5d8a7e4b31";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    static ObjectNode valid() {
        ObjectNode n = JSON.createObjectNode();
        n.put("eventId", EVENT_ID);
        n.put("gateId", "BD-G01");
        n.put("employeeId", 100042);
        n.put("direction", "IN");
        n.put("scannedAt", "2026-11-11T08:00:07.300+07:00");
        n.put("code", CODE);
        n.put("qrTimeStep", 59811960);
        n.put("keyVersion", 1);
        n.put("nonce", "tlb7Y0pF_dM");
        n.put("result", "GRANTED");
        n.putNull("denyReason");
        n.put("recordedOffline", false);
        return n;
    }

    @Test
    void validEventIsParsed() {
        Item item = EventParser.parse(valid());
        assertThat(item).isInstanceOf(Item.Parsed.class);
        var e = ((Item.Parsed) item).event();
        assertThat(e.eventId()).isEqualTo(UUID.fromString(EVENT_ID));
        assertThat(e.direction()).isEqualTo(Direction.IN);
        assertThat(e.scannedAt()).isEqualTo(Instant.parse("2026-11-11T01:00:07.300Z"));
        assertThat(e.result()).isEqualTo(ScanResult.GRANTED);
        assertThat(e.denyReason()).isNull();
    }

    @Test
    void deniedNeedsProblemSlug() {
        ObjectNode n = valid().put("result", "DENIED").put("denyReason", "employee-revoked");
        assertThat(EventParser.parse(n)).isInstanceOf(Item.Parsed.class);
        assertThat(EventParser.parse(valid().put("result", "DENIED"))).isInstanceOf(Item.Invalid.class);
        assertThat(EventParser.parse(valid().put("result", "DENIED").put("denyReason", "bad-slug")))
                .isInstanceOf(Item.Invalid.class);
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', value = {
        "employeeId|\"abc\"", "employeeId|0", "employeeId|4294967296", "employeeId|1.5",
        "direction|\"SIDEWAYS\"", "eventId|\"not-a-uuid\"", "eventId|\"1-1-1-1-1\"", "gateId|\"a b\"",
        "scannedAt|\"hôm qua\"", "scannedAt|\"2026-11-11T08:00:07\"", "code|\"v2.abc\"", "qrTimeStep|-1",
        "keyVersion|65536", "nonce|\"short\"", "result|\"MAYBE\"", "denyReason|\"qr-expired\"",
        "recordedOffline|\"false\"", "eventId|null"})
    void wrongFieldIsRejectedWithEventId(String field, String rawJson) {
        ObjectNode n = valid();
        n.set(field, JSON.readTree(rawJson));
        Item item = EventParser.parse(n);
        assertThat(item).isInstanceOf(Item.Invalid.class);
        // eventId sai thì trả lại đúng chuỗi kiosk gửi; không phải chuỗi (null) thì trả chuỗi rỗng
        String expectedId = !field.equals("eventId") ? EVENT_ID
                : rawJson.equals("null") ? "" : rawJson.replace("\"", "");
        assertThat(((Item.Invalid) item).eventId()).isEqualTo(expectedId);
    }

    @Test
    void missingOrUnknownFieldIsRejected() {
        ObjectNode missing = valid();
        missing.remove("code");
        assertThat(EventParser.parse(missing)).isInstanceOf(Item.Invalid.class);
        assertThat(EventParser.parse(valid().put("extra", 1))).isInstanceOf(Item.Invalid.class);
    }

    @Test
    void nonObjectIsRejectedWithEmptyEventId() {
        JsonNode array = JSON.createArrayNode();
        assertThat(EventParser.parse(array)).isEqualTo(new Item.Invalid("", "sự kiện phải là object JSON"));
        assertThat(EventParser.parse(null)).isInstanceOf(Item.Invalid.class);
    }
}
