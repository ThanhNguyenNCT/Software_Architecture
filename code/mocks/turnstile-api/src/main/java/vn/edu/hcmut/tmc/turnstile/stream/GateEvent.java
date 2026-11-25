package vn.edu.hcmut.tmc.turnstile.stream;

/**
 * Sự kiện phát qua {@code GET /gates/stream}. Mỗi loại ánh xạ tới một schema trong {@code x-tmc-sse-events}
 * của docs/api/turnstile-mock.yaml; tên trường của record là tên trường JSON.
 */
public sealed interface GateEvent permits GateOpened, GateRejected, GateUnavailable, KioskHeartbeat {
}
