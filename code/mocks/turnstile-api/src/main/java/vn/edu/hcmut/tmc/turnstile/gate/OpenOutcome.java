package vn.edu.hcmut.tmc.turnstile.gate;

/** Kết quả một lần thử mở cổng. Chỉ {@link Opened} được ghi nhớ theo {@code eventId}. */
public sealed interface OpenOutcome {

    /** Cổng đã mở; giữ cả lệnh gốc để phát hiện lần gọi lại có body khác. */
    record Opened(OpenCommand command, OpenResult result) implements OpenOutcome {
    }

    /** Cổng không phản hồi (503); không ghi nhớ, gọi lại cùng {@code eventId} được thử lại. */
    record Unavailable(long latencyMs) implements OpenOutcome {
    }
}
