package vn.edu.hcmut.tmc.turnstile.shared;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;

/**
 * Đọc body JSON theo đúng schema của hợp đồng ({@code additionalProperties: false}, kiểu chặt), theo mẫu
 * {@code EventParser} của backend. Đọc từ {@link JsonNode} thay vì để Jackson bind thẳng vào record, vì
 * Jackson coi thiếu trường và {@code null} như nhau, bỏ qua trường lạ và tự đổi {@code "1"} thành số.
 * Mọi hàm ném {@link ValidationFailedException} với thông báo tiếng Việt chỉ ra trường sai.
 */
public final class StrictJson {

    /** Id cổng/kiosk ({@code GateId}, {@code KioskId} trong hợp đồng). */
    public static final Pattern ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    /** {@code RejectRequest.reason}: slug của backend hoặc kiosk. */
    public static final Pattern REASON = Pattern.compile("^[a-z0-9-]{1,64}$");

    private static final Pattern UUID_TEXT =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private StrictJson() {
    }

    /** {@code body} phải là object và chỉ có các trường trong {@code allowedFields}. */
    public static JsonNode object(JsonNode body, Set<String> allowedFields) {
        if (body == null || !body.isObject()) {
            throw new ValidationFailedException("body phải là object JSON");
        }
        for (String name : body.propertyNames()) {
            if (!allowedFields.contains(name)) {
                throw new ValidationFailedException("trường lạ: " + name);
            }
        }
        return body;
    }

    public static String text(JsonNode obj, String field, Pattern pattern) {
        JsonNode value = required(obj, field);
        if (!value.isString() || !pattern.matcher(value.stringValue()).matches()) {
            throw new ValidationFailedException(field + " không hợp lệ");
        }
        return value.stringValue();
    }

    public static String oneOf(JsonNode obj, String field, Set<String> allowed) {
        JsonNode value = required(obj, field);
        if (!value.isString() || !allowed.contains(value.stringValue())) {
            throw new ValidationFailedException(field + " phải là một trong " + allowed);
        }
        return value.stringValue();
    }

    /** UUID dạng chuẩn 8-4-4-4-12, không phân biệt hoa/thường. */
    public static UUID uuid(JsonNode obj, String field) {
        return UUID.fromString(text(obj, field, UUID_TEXT));
    }

    /** Thiếu key hoặc {@code null} → rỗng; có giá trị thì phải là UUID. */
    public static Optional<UUID> optionalUuid(JsonNode obj, String field) {
        JsonNode value = obj.get(field);
        if (value == null || value.isNull()) {
            return Optional.empty();
        }
        return Optional.of(uuid(obj, field));
    }

    public static long integer(JsonNode obj, String field, long min, long max) {
        JsonNode value = required(obj, field);
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new ValidationFailedException(field + " phải là số nguyên");
        }
        long v = value.longValue();
        if (v < min || v > max) {
            throw new ValidationFailedException(field + " ngoài khoảng [" + min + ", " + max + "]");
        }
        return v;
    }

    /** Nhận cả số nguyên lẫn số thực JSON (panel có thể gửi {@code "failureRate":1}). */
    public static double number(JsonNode obj, String field, double min, double max) {
        JsonNode value = required(obj, field);
        if (!value.isNumber()) {
            throw new ValidationFailedException(field + " phải là số");
        }
        double v = value.doubleValue();
        if (!(v >= min && v <= max)) {
            throw new ValidationFailedException(field + " ngoài khoảng [" + min + ", " + max + "]");
        }
        return v;
    }

    public static boolean bool(JsonNode obj, String field) {
        JsonNode value = required(obj, field);
        if (!value.isBoolean()) {
            throw new ValidationFailedException(field + " phải là boolean");
        }
        return value.booleanValue();
    }

    /** Bắt buộc có key; {@code null} → rỗng; chuỗi thì phải là RFC 3339. */
    public static Optional<Instant> nullableInstant(JsonNode obj, String field) {
        JsonNode value = required(obj, field);
        if (value.isNull()) {
            return Optional.empty();
        }
        if (!value.isString()) {
            throw new ValidationFailedException(field + " phải là chuỗi RFC 3339 hoặc null");
        }
        try {
            return Optional.of(OffsetDateTime.parse(value.stringValue()).toInstant());
        } catch (DateTimeParseException e) {
            throw new ValidationFailedException(field + " phải là chuỗi RFC 3339 hoặc null");
        }
    }

    /** Id trong path ({@code gateId}, {@code kioskId}). */
    public static String pathId(String value, String name) {
        if (value == null || !ID.matcher(value).matches()) {
            throw new ValidationFailedException(name + " không hợp lệ");
        }
        return value;
    }

    private static JsonNode required(JsonNode obj, String field) {
        JsonNode value = obj.get(field);
        if (value == null) {
            throw new ValidationFailedException("thiếu " + field);
        }
        return value;
    }
}
