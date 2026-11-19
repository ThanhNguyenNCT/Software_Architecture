package vn.edu.hcmut.tmc.turnstile.config;

import java.time.Duration;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Cấu hình lúc khởi động (tiền tố {@code turnstile}). Giá trị sai thì app dừng ngay,
 * không chạy với cấu hình hỏng (spec mục 10).
 *
 * @param defaultLatencyMs    độ trễ mặc định của {@code open}, 0–10 000 ms
 * @param defaultFailureRate  tỉ lệ lỗi mặc định, 0–1
 * @param openDuration        cổng được coi là {@code OPEN} bao lâu sau lần mở
 * @param ssePingInterval     chu kỳ gửi comment {@code : ping} cho client SSE
 * @param idempotencyCapacity số kết quả {@code open} được nhớ theo {@code eventId}
 */
@Validated
@ConfigurationProperties("turnstile")
public record MockProperties(
        @Min(0) @Max(10000) long defaultLatencyMs,
        @DecimalMin("0") @DecimalMax("1") double defaultFailureRate,
        @NotNull Duration openDuration,
        @NotNull Duration ssePingInterval,
        @Min(1) int idempotencyCapacity) {
}
