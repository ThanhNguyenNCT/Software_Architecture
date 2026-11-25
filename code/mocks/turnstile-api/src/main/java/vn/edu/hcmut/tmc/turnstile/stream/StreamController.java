package vn.edu.hcmut.tmc.turnstile.stream;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** {@code GET /gates/stream}: luồng SSE cho trang mô phỏng cổng và thanh điều khiển demo. */
@RestController
public class StreamController {

    private final GateEventBroadcaster broadcaster;

    public StreamController(GateEventBroadcaster broadcaster) {
        this.broadcaster = broadcaster;
    }

    @GetMapping(path = "/gates/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return broadcaster.subscribe();
    }
}
