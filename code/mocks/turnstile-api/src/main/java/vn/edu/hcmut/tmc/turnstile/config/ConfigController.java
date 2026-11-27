package vn.edu.hcmut.tmc.turnstile.config;

import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;
import vn.edu.hcmut.tmc.turnstile.shared.StrictJson;

/**
 * {@code GET} / {@code PUT /gates/config}: đọc và chỉnh độ trễ, tỉ lệ lỗi để demo cổng chậm/hỏng.
 * Không xác thực (TV6 chốt 19/11, ghi trong README); mỗi lần đổi đều log INFO kèm địa chỉ người gọi.
 */
@RestController
public class ConfigController {

    private static final Logger log = LoggerFactory.getLogger(ConfigController.class);
    private static final Set<String> FIELDS = Set.of("latencyMs", "failureRate");

    private final GateConfigStore store;

    public ConfigController(GateConfigStore store) {
        this.store = store;
    }

    @GetMapping("/gates/config")
    public GateConfig get() {
        return store.current();
    }

    @PutMapping("/gates/config")
    public ResponseEntity<Void> put(@RequestBody JsonNode body, HttpServletRequest request) {
        JsonNode obj = StrictJson.object(body, FIELDS);
        var next = new GateConfig(
                StrictJson.integer(obj, "latencyMs", 0, GateConfig.MAX_LATENCY_MS),
                StrictJson.number(obj, "failureRate", 0, 1));
        GateConfig previous = store.replace(next);
        log.info("đổi cấu hình {} → {} bởi {}", previous, next, caller(request));
        return ResponseEntity.noContent().build();
    }

    /** Phần tử đầu của {@code X-Forwarded-For} nếu đi qua proxy, không thì địa chỉ socket. */
    private static String caller(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",", 2)[0].strip();
            // Chỉ log khi giống địa chỉ IP, để header giả không chèn được dòng log.
            if (first.matches("[0-9A-Fa-f.:]{1,45}")) {
                return first;
            }
        }
        return request.getRemoteAddr();
    }
}
