package vn.edu.hcmut.tmc.turnstile.config;

/**
 * Cấu hình runtime của mock ({@code GateConfig} trong hợp đồng). Bất biến; đổi bằng cách thay nguyên khối.
 *
 * @param latencyMs   độ trễ mỗi lần {@code open}, 0–10 000 ms
 * @param failureRate xác suất {@code open} trả 503, 0–1
 */
public record GateConfig(long latencyMs, double failureRate) {

    public static final long MAX_LATENCY_MS = 10_000;

    public GateConfig {
        if (latencyMs < 0 || latencyMs > MAX_LATENCY_MS) {
            throw new IllegalArgumentException("latencyMs ngoài khoảng [0, " + MAX_LATENCY_MS + "]: " + latencyMs);
        }
        if (!(failureRate >= 0 && failureRate <= 1)) {
            throw new IllegalArgumentException("failureRate ngoài khoảng [0, 1]: " + failureRate);
        }
    }

    /** Cổng hỏng hẳn: mọi lần {@code open} đều lỗi, trạng thái cổng là {@code OFFLINE}. */
    public boolean alwaysFails() {
        return failureRate >= 1.0;
    }
}
