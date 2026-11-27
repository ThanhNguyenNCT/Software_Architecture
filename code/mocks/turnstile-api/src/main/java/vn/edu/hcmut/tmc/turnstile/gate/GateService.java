package vn.edu.hcmut.tmc.turnstile.gate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.turnstile.config.GateConfig;
import vn.edu.hcmut.tmc.turnstile.config.GateConfigStore;
import vn.edu.hcmut.tmc.turnstile.config.MockProperties;
import vn.edu.hcmut.tmc.turnstile.shared.GateUnavailableException;
import vn.edu.hcmut.tmc.turnstile.stream.GateEventSink;
import vn.edu.hcmut.tmc.turnstile.stream.GateOpened;
import vn.edu.hcmut.tmc.turnstile.stream.GateRejected;
import vn.edu.hcmut.tmc.turnstile.stream.GateUnavailable;

/**
 * Logic cổng giả lập (spec mục 6.1–6.3): mở cổng có độ trễ và tỉ lệ lỗi, idempotent theo {@code eventId};
 * từ chối; trạng thái. Log theo spec mục 12a, không log {@code employeeId}.
 */
@Service
public class GateService {

    private static final Logger log = LoggerFactory.getLogger(GateService.class);

    private final GateConfigStore store;
    private final OpenRegistry registry;
    private final GateStates states;
    private final GateEventSink sink;
    private final FailureRoll roll;
    private final Sleeper sleeper;
    private final Clock clock;
    private final Duration openDuration;

    public GateService(GateConfigStore store, OpenRegistry registry, GateStates states, GateEventSink sink,
            FailureRoll roll, Sleeper sleeper, Clock clock, MockProperties props) {
        this.store = store;
        this.registry = registry;
        this.states = states;
        this.sink = sink;
        this.roll = roll;
        this.sleeper = sleeper;
        this.clock = clock;
        this.openDuration = props.openDuration();
    }

    /**
     * Mở cổng. Gọi lại cùng {@code eventId} sau khi đã mở trả kết quả cũ (không chờ, không phát SSE); request
     * trùng đang chạy thì chờ và nhận cùng kết quả.
     *
     * @throws GateUnavailableException cổng giả lập lỗi hoặc bị ngắt khi chờ (503)
     */
    public OpenResult open(OpenCommand cmd) {
        boolean[] attempted = {false};
        OpenOutcome outcome = registry.openOnce(cmd.eventId(), () -> {
            attempted[0] = true;
            return attempt(cmd);
        });
        return switch (outcome) {
            case OpenOutcome.Opened opened -> {
                if (!attempted[0]) {
                    if (!opened.command().equals(cmd)) {
                        log.warn("gọi lại open với eventId={} nhưng body khác lần đầu (gateId={}); trả kết quả cũ",
                                cmd.eventId(), cmd.gateId());
                    } else {
                        log.debug("gọi lại open gateId={} eventId={} replay=true", cmd.gateId(), cmd.eventId());
                    }
                }
                yield opened.result();
            }
            case OpenOutcome.Unavailable unavailable ->
                    throw new GateUnavailableException(cmd.gateId(), unavailable.latencyMs());
        };
    }

    /** Một lần thử thật: chụp config, chờ, quay số. Chỉ chạy bởi request đầu tiên của mỗi {@code eventId}. */
    private OpenOutcome attempt(OpenCommand cmd) {
        GateConfig cfg = store.current();
        Instant start = clock.instant();
        try {
            sleeper.sleep(Duration.ofMillis(cfg.latencyMs()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            long latency = Duration.between(start, clock.instant()).toMillis();
            log.info("open bị ngắt khi chờ gateId={} eventId={} latencyMs={}", cmd.gateId(), cmd.eventId(), latency);
            return new OpenOutcome.Unavailable(latency);
        }
        Instant now = clock.instant();
        long latency = Duration.between(start, now).toMillis();
        if (roll.fails(cfg.failureRate())) {
            log.info("open gateId={} eventId={} kết quả=gate-unavailable latencyMs={}", cmd.gateId(),
                    cmd.eventId(), latency);
            sink.publish(new GateUnavailable(cmd.gateId(), cmd.eventId(), latency, now));
            return new OpenOutcome.Unavailable(latency);
        }
        states.markOpened(cmd.gateId(), now);
        log.info("open gateId={} eventId={} kết quả=opened latencyMs={} replay=false", cmd.gateId(),
                cmd.eventId(), latency);
        sink.publish(new GateOpened(cmd.gateId(), cmd.eventId(), cmd.employeeId(), cmd.direction(), latency, now));
        return new OpenOutcome.Opened(cmd, new OpenResult(true, latency));
    }

    /** Từ chối: không mở cổng, cập nhật {@code lastEventAt}, phát {@code gate-rejected}. Không idempotent. */
    public void reject(String gateId, UUID eventIdOrNull, String reason) {
        Instant now = clock.instant();
        states.markEvent(gateId, now);
        log.info("reject gateId={} eventId={} reason={}", gateId, eventIdOrNull, reason);
        sink.publish(new GateRejected(gateId, eventIdOrNull, reason, now));
    }

    public GateStatus status(String gateId) {
        return states.status(gateId, store.current().alwaysFails(), openDuration, clock.instant());
    }
}
