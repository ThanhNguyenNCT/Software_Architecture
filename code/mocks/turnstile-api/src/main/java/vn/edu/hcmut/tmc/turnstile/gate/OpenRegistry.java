package vn.edu.hcmut.tmc.turnstile.gate;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Idempotency của {@code open} theo {@code eventId} (spec mục 6.1):
 * <ul>
 *   <li>Kết quả {@link OpenOutcome.Opened} được nhớ; gọi lại trả nguyên kết quả cũ, không chạy lại.</li>
 *   <li>Request trùng đến khi request đầu chưa xong thì chờ và nhận cùng kết quả (single-flight). Nhờ vậy
 *       kiosk gọi lại sau timeout 1 s không làm cổng mở hai lần.</li>
 *   <li>{@link OpenOutcome.Unavailable} không được nhớ, để lần gọi lại có cơ hội mở được.</li>
 * </ul>
 * Bộ nhớ có giới hạn {@code capacity} mục, bỏ mục cũ nhất khi đầy. Một khóa bảo vệ cả hai map; không
 * ngủ hay chờ trong lúc giữ khóa.
 */
public final class OpenRegistry {

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<UUID, OpenOutcome> done;
    private final Map<UUID, CompletableFuture<OpenOutcome>> inFlight = new HashMap<>();

    public OpenRegistry(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity phải ≥ 1");
        }
        this.done = new LinkedHashMap<>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, OpenOutcome> eldest) {
                return size() > capacity;
            }
        };
    }

    /** Chạy {@code attempt} tối đa một lần cho mỗi {@code eventId} đang chạy hoặc đã mở thành công. */
    public OpenOutcome openOnce(UUID eventId, Supplier<OpenOutcome> attempt) {
        CompletableFuture<OpenOutcome> future;
        boolean owner = false;
        lock.lock();
        try {
            OpenOutcome remembered = done.get(eventId);
            if (remembered != null) {
                return remembered;
            }
            future = inFlight.get(eventId);
            if (future == null) {
                future = new CompletableFuture<>();
                inFlight.put(eventId, future);
                owner = true;
            }
        } finally {
            lock.unlock();
        }
        return owner ? runAsOwner(eventId, future, attempt) : awaitOwner(future);
    }

    public int rememberedCount() {
        lock.lock();
        try {
            return done.size();
        } finally {
            lock.unlock();
        }
    }

    private OpenOutcome runAsOwner(UUID eventId, CompletableFuture<OpenOutcome> future,
            Supplier<OpenOutcome> attempt) {
        OpenOutcome outcome = null;
        try {
            outcome = attempt.get();
            future.complete(outcome);
            return outcome;
        } catch (RuntimeException | Error t) {
            future.completeExceptionally(t);
            throw t;
        } finally {
            lock.lock();
            try {
                if (outcome instanceof OpenOutcome.Opened) {
                    done.put(eventId, outcome);
                }
                inFlight.remove(eventId); // cùng lần giữ khóa với done.put: không có khe hở
            } finally {
                lock.unlock();
            }
        }
    }

    private static OpenOutcome awaitOwner(CompletableFuture<OpenOutcome> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            // Bị ngắt khi chờ (tắt app): coi như cổng không phản hồi (503), giống request đầu bị ngắt.
            Thread.currentThread().interrupt();
            return new OpenOutcome.Unavailable(0);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException(cause);
        }
    }
}
