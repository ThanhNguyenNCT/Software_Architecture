package vn.edu.hcmut.tmc.turnstile.shared;

/** Cổng giả lập lỗi (theo {@code failureRate}) hoặc bị ngắt khi chờ; trả 503 {@code gate-unavailable}. */
public class GateUnavailableException extends RuntimeException {

    private final String gateId;
    private final long latencyMs;

    public GateUnavailableException(String gateId, long latencyMs) {
        super("Cổng " + gateId + " không phản hồi sau " + latencyMs + " ms.", null, false, false);
        this.gateId = gateId;
        this.latencyMs = latencyMs;
    }

    public String gateId() {
        return gateId;
    }

    public long latencyMs() {
        return latencyMs;
    }
}
