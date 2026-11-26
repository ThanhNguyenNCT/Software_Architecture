package vn.edu.hcmut.tmc.turnstile.stream;

/** Nơi nhận sự kiện cổng/kiosk. Bản thật là {@link GateEventBroadcaster}; test thay bằng bản ghi lại. */
public interface GateEventSink {

    /** Phát sự kiện; không bao giờ ném lỗi vì một client đã đóng. */
    void publish(GateEvent event);
}
