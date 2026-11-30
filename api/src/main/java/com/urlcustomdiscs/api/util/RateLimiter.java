package com.urlcustomdiscs.api.util;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** At most N actions per key within a sliding window (e.g. 6 jobs per minute per server). */
public final class RateLimiter {

    private final Map<String, Deque<Long>> history = new ConcurrentHashMap<>();
    private final Duration window;

    public RateLimiter(Duration window) {
        this.window = window;
    }

    /** Records the action and returns true if it is allowed. */
    public boolean tryAcquire(String key, int limit) {
        long now = System.nanoTime();
        long oldest = now - window.toNanos();
        Deque<Long> times = history.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst() - oldest < 0) {
                times.pollFirst();
            }
            if (times.size() >= limit) {
                return false;
            }
            times.addLast(now);
            return true;
        }
    }

    /** Forgets keys with no recent action. */
    public void cleanUp() {
        long oldest = System.nanoTime() - window.toNanos();
        history.entrySet().removeIf(entry -> {
            synchronized (entry.getValue()) {
                Long last = entry.getValue().peekLast();
                return last == null || last - oldest < 0;
            }
        });
    }
}
