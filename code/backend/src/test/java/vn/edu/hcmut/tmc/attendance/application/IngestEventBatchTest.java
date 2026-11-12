package vn.edu.hcmut.tmc.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.Direction;
import vn.edu.hcmut.tmc.attendance.domain.EventPublisher;
import vn.edu.hcmut.tmc.attendance.domain.EventStore;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.attendance.domain.ScanResult;
import vn.edu.hcmut.tmc.qr.QrCheck;
import vn.edu.hcmut.tmc.qr.QrCodeVerifier;

/** Unit test với store và verifier giả: quy tắc accepted / duplicates / rejected của events:batch. */
class IngestEventBatchTest {

    static final String PROBLEM = "https://tmc.example/problems/";
    static final String GOOD = "good-code";

    final FakeStore store = new FakeStore();
    final Map<String, QrCheck> qr = new HashMap<>(Map.of(
            GOOD, new QrCheck(null, 100042L, 59811960L, 1, "tlb7Y0pF_dM"),
            "expired", new QrCheck("qr-expired", 100042L, 59811960L, 1, "tlb7Y0pF_dM"),
            "tampered", new QrCheck("signature-invalid", 100043L, 59811960L, 1, "tlb7Y0pF_dM"),
            "unknown-key", new QrCheck("key-unknown", 100042L, 59811960L, 9, "tlb7Y0pF_dM"),
            "malformed", new QrCheck("qr-malformed", null, null, null, null)));
    final QrCodeVerifier verifier = code -> qr.get(code);
    final IngestEventBatch ingest = new IngestEventBatch(store, verifier);

    static AttendanceEvent event(String code, ScanResult result, String gate) {
        return new AttendanceEvent(UUID.randomUUID(), gate, 100042, Direction.IN, Instant.now(), code, 59811960, 1,
                "tlb7Y0pF_dM", result, result == ScanResult.DENIED ? "signature-invalid" : null, true);
    }

    static IngestEventBatch.Item parsed(AttendanceEvent e) {
        return new IngestEventBatch.Item.Parsed(e);
    }

    @Test
    void grantedWithValidCodeIsAcceptedThenDuplicate() {
        AttendanceEvent e = event(GOOD, ScanResult.GRANTED, "G1");
        assertThat(ingest.ingest(List.of(parsed(e)), "K1", "G1").accepted()).containsExactly(e.eventId());
        IngestResult again = ingest.ingest(List.of(parsed(e)), "K1", "G1");
        assertThat(again.accepted()).isEmpty();
        assertThat(again.duplicates()).containsExactly(e.eventId());
        assertThat(store.events).hasSize(1);
        assertThat(store.events.values().iterator().next().kioskId()).isEqualTo("K1");
    }

    @Test
    void offlineEventWithExpiredButSignedCodeIsAccepted() {
        AttendanceEvent e = event("expired", ScanResult.GRANTED, "G1");
        assertThat(ingest.ingest(List.of(parsed(e)), "K1", "G1").accepted()).containsExactly(e.eventId());
    }

    @Test
    void grantedWithBadSignatureOrUnknownKeyIsSignatureInvalid() {
        for (String code : List.of("tampered", "unknown-key")) {
            AttendanceEvent e = event(code, ScanResult.GRANTED, "G1");
            IngestResult r = ingest.ingest(List.of(parsed(e)), "K1", "G1");
            assertThat(r.rejected()).singleElement().satisfies(rej -> {
                assertThat(rej.eventId()).isEqualTo(e.eventId().toString());
                assertThat(rej.type()).isEqualTo(PROBLEM + "signature-invalid");
            });
        }
        assertThat(store.events).isEmpty();
    }

    @Test
    void grantedWithFieldsDifferentFromCodeIsValidationFailed() {
        AttendanceEvent good = event(GOOD, ScanResult.GRANTED, "G1");
        AttendanceEvent forged = new AttendanceEvent(good.eventId(), "G1", 100099, Direction.IN, good.scannedAt(), GOOD,
                good.qrTimeStep(), good.keyVersion(), good.nonce(), ScanResult.GRANTED, null, false);
        IngestResult r = ingest.ingest(List.of(parsed(forged)), "K1", "G1");
        assertThat(r.rejected()).singleElement().extracting(IngestResult.Rejected::type)
                .isEqualTo(PROBLEM + "validation-failed");
    }

    @Test
    void grantedWithMalformedCodeIsValidationFailed() {
        IngestResult r = ingest.ingest(List.of(parsed(event("malformed", ScanResult.GRANTED, "G1"))), "K1", "G1");
        assertThat(r.rejected()).singleElement().extracting(IngestResult.Rejected::type)
                .isEqualTo(PROBLEM + "validation-failed");
    }

    @Test
    void deniedIsNotReverifiedAndAccepted() {
        AttendanceEvent e = event("tampered", ScanResult.DENIED, "G1");
        assertThat(ingest.ingest(List.of(parsed(e)), "K1", "G1").accepted()).containsExactly(e.eventId());
    }

    @Test
    void eventForAnotherGateIsRejected() {
        AttendanceEvent e = event(GOOD, ScanResult.GRANTED, "OTHER-GATE");
        IngestResult r = ingest.ingest(List.of(parsed(e)), "K1", "G1");
        assertThat(r.rejected()).singleElement().extracting(IngestResult.Rejected::type)
                .isEqualTo(PROBLEM + "validation-failed");
        assertThat(store.events).isEmpty();
    }

    @Test
    void mixedBatchKeepsGoingAfterBadEvents() {
        AttendanceEvent ok1 = event(GOOD, ScanResult.GRANTED, "G1");
        AttendanceEvent ok2 = event(GOOD, ScanResult.DENIED, "G1");
        IngestResult r = ingest.ingest(List.of(
                new IngestEventBatch.Item.Invalid("x", "direction phải là một trong [IN, OUT]"),
                parsed(ok1),
                parsed(event("tampered", ScanResult.GRANTED, "G1")),
                parsed(ok1),
                parsed(ok2)), "K1", "G1");
        assertThat(r.accepted()).containsExactly(ok1.eventId(), ok2.eventId());
        assertThat(r.duplicates()).containsExactly(ok1.eventId());
        assertThat(r.rejected()).extracting(IngestResult.Rejected::eventId).first().isEqualTo("x");
        assertThat(r.rejected()).hasSize(2);
    }

    @Test
    void relayPublishesInOrderAndStopsAtFirstFailure() {
        for (int i = 0; i < 3; i++) {
            ingest.ingest(List.of(parsed(event(GOOD, ScanResult.GRANTED, "G1"))), "K1", "G1");
        }
        List<UUID> sent = new ArrayList<>();
        EventPublisher failSecond = r -> {
            if (sent.size() == 1) {
                sent.add(null);
                throw new IllegalStateException("broker down");
            }
            sent.add(r.event().eventId());
        };
        RelayOutbox relay = new RelayOutbox(store, failSecond);
        assertThat(relay.relay(100)).isEqualTo(1);
        assertThat(store.pendingOutbox(100)).hasSize(2);

        EventPublisher ok = r -> sent.add(r.event().eventId());
        assertThat(new RelayOutbox(store, ok).relay(100)).isEqualTo(2);
        assertThat(store.pendingOutbox(100)).isEmpty();
    }

    /** Store trong bộ nhớ, giữ thứ tự ghi như edge.outbox. */
    static final class FakeStore implements EventStore {

        final Map<UUID, RecordedEvent> events = new LinkedHashMap<>();
        final Map<Long, RecordedEvent> outbox = new LinkedHashMap<>();
        long nextId = 1;

        @Override
        public boolean appendWithOutbox(RecordedEvent recorded) {
            if (events.putIfAbsent(recorded.event().eventId(), recorded) != null) {
                return false;
            }
            outbox.put(nextId++, recorded);
            return true;
        }

        @Override
        public List<PendingOutbox> pendingOutbox(int limit) {
            return outbox.entrySet().stream().limit(limit)
                    .map(en -> new PendingOutbox(en.getKey(), en.getValue())).toList();
        }

        @Override
        public void markPublished(long outboxId) {
            outbox.remove(outboxId);
        }
    }
}
