package vn.edu.hcmut.tmc.attendance.api;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import vn.edu.hcmut.tmc.attendance.application.IngestEventBatch.Item;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.Direction;
import vn.edu.hcmut.tmc.attendance.domain.ScanResult;
import vn.edu.hcmut.tmc.shared.QrCodeFormat;

/**
 * Đọc một phần tử của {@code events[]} theo schema {@code AttendanceEvent} trong docs/api/openapi.yaml
 * ({@code additionalProperties: false}, mọi trường bắt buộc). Đọc từ {@link JsonNode} thay vì để Jackson
 * bind thẳng, để một sự kiện sai kiểu (ví dụ {@code "employeeId":"abc"}) chỉ vào {@code rejected[]} mà không
 * làm hỏng cả lô.
 */
final class EventParser {

    static final Set<String> FIELDS = Set.of("eventId", "gateId", "employeeId", "direction", "scannedAt", "code",
            "qrTimeStep", "keyVersion", "nonce", "result", "denyReason", "recordedOffline");

    /** ProblemSlug trong openapi.yaml. */
    static final Set<String> PROBLEM_SLUGS = Set.of("qr-malformed", "qr-expired", "signature-invalid", "key-unknown",
            "code-already-used", "employee-revoked", "kiosk-revoked", "kiosk-unauthenticated", "batch-too-large",
            "validation-failed", "unauthenticated", "forbidden");

    private static final Pattern UUID_TEXT =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final Pattern GATE_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final Pattern NONCE = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final Pattern QR_CODE = Pattern.compile(QrCodeFormat.PATTERN);
    private static final long U32_MAX = 0xFFFF_FFFFL;

    private EventParser() {
    }

    static Item parse(JsonNode node) {
        if (node == null || !node.isObject()) {
            return new Item.Invalid("", "sự kiện phải là object JSON");
        }
        String rawEventId = node.path("eventId").isString() ? node.path("eventId").stringValue() : "";
        try {
            for (String name : node.propertyNames()) {
                if (!FIELDS.contains(name)) {
                    throw new Invalid("trường lạ: " + name);
                }
            }
            UUID eventId = UUID.fromString(text(node, "eventId", UUID_TEXT));
            String gateId = text(node, "gateId", GATE_ID);
            long employeeId = integer(node, "employeeId", 1, U32_MAX);
            Direction direction = Direction.valueOf(oneOf(node, "direction", Set.of("IN", "OUT")));
            OffsetDateTime scannedAt = dateTime(node, "scannedAt");
            String code = text(node, "code", QR_CODE);
            long timeStep = integer(node, "qrTimeStep", 0, U32_MAX);
            int keyVersion = (int) integer(node, "keyVersion", 0, 0xFFFF);
            String nonce = text(node, "nonce", NONCE);
            ScanResult result = ScanResult.valueOf(oneOf(node, "result", Set.of("GRANTED", "DENIED")));
            String denyReason = denyReason(node, result);
            boolean offline = bool(node, "recordedOffline");
            return new Item.Parsed(new AttendanceEvent(eventId, gateId, employeeId, direction, scannedAt.toInstant(),
                    code, timeStep, keyVersion, nonce, result, denyReason, offline));
        } catch (Invalid e) {
            return new Item.Invalid(rawEventId, e.getMessage());
        }
    }

    private static JsonNode required(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null) {
            throw new Invalid("thiếu " + field);
        }
        return value;
    }

    private static String text(JsonNode node, String field, Pattern pattern) {
        JsonNode value = required(node, field);
        if (!value.isString() || !pattern.matcher(value.stringValue()).matches()) {
            throw new Invalid(field + " không hợp lệ");
        }
        return value.stringValue();
    }

    private static String oneOf(JsonNode node, String field, Set<String> allowed) {
        JsonNode value = required(node, field);
        if (!value.isString() || !allowed.contains(value.stringValue())) {
            throw new Invalid(field + " phải là một trong " + allowed);
        }
        return value.stringValue();
    }

    private static long integer(JsonNode node, String field, long min, long max) {
        JsonNode value = required(node, field);
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new Invalid(field + " phải là số nguyên");
        }
        long v = value.longValue();
        if (v < min || v > max) {
            throw new Invalid(field + " ngoài khoảng [" + min + ", " + max + "]");
        }
        return v;
    }

    private static boolean bool(JsonNode node, String field) {
        JsonNode value = required(node, field);
        if (!value.isBoolean()) {
            throw new Invalid(field + " phải là boolean");
        }
        return value.booleanValue();
    }

    private static OffsetDateTime dateTime(JsonNode node, String field) {
        JsonNode value = required(node, field);
        if (!value.isString()) {
            throw new Invalid(field + " phải là chuỗi RFC 3339");
        }
        try {
            return OffsetDateTime.parse(value.stringValue());
        } catch (DateTimeParseException e) {
            throw new Invalid(field + " phải là chuỗi RFC 3339");
        }
    }

    /** GRANTED → phải là null; DENIED → phải là một ProblemSlug. */
    private static String denyReason(JsonNode node, ScanResult result) {
        JsonNode value = required(node, "denyReason");
        if (result == ScanResult.GRANTED) {
            if (!value.isNull()) {
                throw new Invalid("denyReason phải là null khi result = GRANTED");
            }
            return null;
        }
        if (!value.isString() || !PROBLEM_SLUGS.contains(value.stringValue())) {
            throw new Invalid("denyReason phải là slug problem khi result = DENIED");
        }
        return value.stringValue();
    }

    /** Lỗi schema của một sự kiện; chỉ dùng nội bộ để thoát sớm. */
    private static final class Invalid extends RuntimeException {

        Invalid(String message) {
            super(message, null, false, false);
        }
    }
}
