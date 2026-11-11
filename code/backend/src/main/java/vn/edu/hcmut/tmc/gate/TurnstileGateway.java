package vn.edu.hcmut.tmc.gate;

import java.util.UUID;

/**
 * Cổng xoay nhìn từ backend (DIP): hiện thực bằng HTTP tới turnstile-mock (/gates, T41) hoặc SDK
 * của hãng khi triển khai thật, không phải sửa nơi gọi. Đường quét thường đi thẳng kiosk -> cổng
 * trong LAN; backend chỉ dùng interface này cho mở cổng thủ công. Chưa có bản hiện thực ở T40.
 */
public interface TurnstileGateway {

    /** Mở cổng; ném exception khi cổng không phản hồi (mock trả 503 gate-unavailable). */
    GateOpenResult open(String gateId, UUID eventId, long employeeId, String direction);

    /** Báo cổng từ chối (trình mô phỏng hiện đèn đỏ). */
    void reject(String gateId, UUID eventId, String reason);

    record GateOpenResult(boolean opened, long latencyMs) {
    }
}
