package vn.edu.hcmut.tmc.turnstile.config;

import java.util.concurrent.atomic.AtomicReference;

import org.springframework.stereotype.Component;

/** Giữ cấu hình runtime hiện tại; request {@code open} chụp giá trị lúc bắt đầu và giữ nó đến khi xong. */
@Component
public class GateConfigStore {

    private final GateConfig defaults;
    private final AtomicReference<GateConfig> current;

    public GateConfigStore(MockProperties props) {
        this.defaults = new GateConfig(props.defaultLatencyMs(), props.defaultFailureRate());
        this.current = new AtomicReference<>(defaults);
    }

    public GateConfig current() {
        return current.get();
    }

    /** Thay cấu hình; trả giá trị cũ để ghi log. */
    public GateConfig replace(GateConfig next) {
        return current.getAndSet(next);
    }

    /** Giá trị lúc khởi động (nút "Về mặc định" của panel gửi lại đúng giá trị này). */
    public GateConfig defaults() {
        return defaults;
    }
}
