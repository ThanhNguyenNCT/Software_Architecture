package vn.edu.hcmut.tmc.turnstile.stream;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.http.MediaType;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

import vn.edu.hcmut.tmc.turnstile.config.MockProperties;

/**
 * Giữ danh sách client SSE và phát sự kiện tới tất cả. Gửi đồng bộ trên luồng của người gọi (spec mục 12:
 * tối đa khoảng 3 client trong LAN). Client đã đóng bị bỏ khỏi danh sách ở lần gửi lỗi đầu tiên.
 *
 * <p>Là {@link SmartLifecycle} ở phase mặc định nên dừng <em>trước</em> graceful shutdown của web server:
 * đóng mọi luồng để {@code docker compose stop} không phải chờ các request SSE đang mở.
 */
@Component
public class GateEventBroadcaster implements GateEventSink, SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(GateEventBroadcaster.class);
    private static final long RECONNECT_MS = 3000;

    private final MockProperties props;
    private final TaskScheduler scheduler;
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private volatile ScheduledFuture<?> pingTask;
    private volatile boolean running;

    public GateEventBroadcaster(MockProperties props, TaskScheduler scheduler) {
        this.props = props;
        this.scheduler = scheduler;
    }

    /** Tên sự kiện SSE theo hợp đồng. */
    public static String eventName(GateEvent e) {
        return switch (e) {
            case GateOpened o -> "gate-opened";
            case GateRejected r -> "gate-rejected";
            case GateUnavailable u -> "gate-unavailable";
            case KioskHeartbeat h -> "kiosk-heartbeat";
        };
    }

    /** Client mới: không timeout phía server, gửi ngay {@code retry: 3000} và comment {@code : connected}. */
    public SseEmitter subscribe() {
        var emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> drop(emitter));
        emitter.onTimeout(() -> drop(emitter));
        emitter.onError(t -> drop(emitter));
        emitters.add(emitter);
        send(emitter, SseEmitter.event().reconnectTime(RECONNECT_MS).comment("connected"));
        return emitter;
    }

    @Override
    public void publish(GateEvent event) {
        for (SseEmitter emitter : emitters) {
            send(emitter, SseEmitter.event().name(eventName(event)).data(event, MediaType.APPLICATION_JSON));
        }
    }

    public int subscriberCount() {
        return emitters.size();
    }

    void ping() {
        for (SseEmitter emitter : emitters) {
            send(emitter, SseEmitter.event().comment("ping"));
        }
    }

    /** Lỗi gửi (client đã đóng, emitter đã xong) thì bỏ client; exception khác là bug và được ném ra. */
    private void send(SseEmitter emitter, SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            drop(emitter);
        }
    }

    private void drop(SseEmitter emitter) {
        if (emitters.remove(emitter)) {
            log.debug("bỏ client SSE đã đóng, còn {}", emitters.size());
        }
    }

    @Override
    public void start() {
        pingTask = scheduler.scheduleWithFixedDelay(this::ping, props.ssePingInterval());
        running = true;
    }

    @Override
    public void stop() {
        running = false;
        var task = pingTask;
        if (task != null) {
            task.cancel(false);
        }
        for (SseEmitter emitter : emitters) {
            emitter.complete();
        }
        emitters.clear();
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
