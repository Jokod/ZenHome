package tv.zenhome.web;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Fixed-window counter per key (an IP address, or a single key for a global cap).
 * A key is limited once it reaches {@code max} hits within the window opened by its first hit.
 * The table never exceeds {@code maxKeys} entries: expired keys are purged first, then the oldest is evicted.
 */
public final class RateLimiter {

    /** Injectable clock (tests). */
    public interface Clock {
        long now();
    }

    public static final Clock SYSTEM = new Clock() {
        public long now() { return System.currentTimeMillis(); }
    };

    private final int max;
    private final long windowMs;
    private final int maxKeys;
    private final Clock clock;
    /** key to {window start, hit count}. */
    private final Map<String, long[]> state = new HashMap<>();

    public RateLimiter(int max, long windowMs, int maxKeys, Clock clock) {
        this.max = max;
        this.windowMs = windowMs;
        this.maxKeys = maxKeys;
        this.clock = clock;
    }

    public synchronized boolean isLimited(String key) {
        long[] st = state.get(key);
        if (st == null) return false;
        if (clock.now() - st[0] > windowMs) {
            state.remove(key);
            return false;
        }
        return st[1] >= max;
    }

    public synchronized void hit(String key) {
        long now = clock.now();
        long[] st = state.get(key);
        if (st != null && now - st[0] <= windowMs) {
            st[1]++;
            return;
        }
        if (st == null && state.size() >= maxKeys) makeRoom(now);
        state.put(key, new long[] {now, 1});
    }

    public synchronized void clear(String key) {
        state.remove(key);
    }

    /** Milliseconds until the key is unblocked; 0 if it is not blocked. */
    public synchronized long retryAfterMs(String key) {
        long[] st = state.get(key);
        if (st == null || st[1] < max) return 0;
        long left = st[0] + windowMs - clock.now();
        return left > 0 ? left : 0;
    }

    synchronized int size() {
        return state.size();
    }

    private void makeRoom(long now) {
        for (Iterator<long[]> it = state.values().iterator(); it.hasNext(); ) {
            if (now - it.next()[0] > windowMs) it.remove();
        }
        if (state.size() < maxKeys) return;
        String oldest = null;
        long oldestStart = Long.MAX_VALUE;
        for (Map.Entry<String, long[]> e : state.entrySet()) {
            if (e.getValue()[0] < oldestStart) {
                oldestStart = e.getValue()[0];
                oldest = e.getKey();
            }
        }
        state.remove(oldest);
    }
}
