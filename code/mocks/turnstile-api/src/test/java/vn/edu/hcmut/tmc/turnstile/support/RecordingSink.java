package vn.edu.hcmut.tmc.turnstile.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import vn.edu.hcmut.tmc.turnstile.stream.GateEvent;
import vn.edu.hcmut.tmc.turnstile.stream.GateEventSink;

/** Sink cho test: ghi lại mọi sự kiện đã phát, an toàn đa luồng. */
public final class RecordingSink implements GateEventSink {

    private final List<GateEvent> events = new CopyOnWriteArrayList<>();

    @Override
    public void publish(GateEvent event) {
        events.add(event);
    }

    /** Bản sao các sự kiện đã phát, theo thứ tự. */
    public List<GateEvent> events() {
        return List.copyOf(events);
    }

    public void clear() {
        events.clear();
    }
}
