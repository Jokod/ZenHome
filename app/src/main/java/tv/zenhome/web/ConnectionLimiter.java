package tv.zenhome.web;

import java.util.HashMap;
import java.util.Map;

/** Simultaneous connections per key (IP address): stops a single client from filling the whole pool. */
public final class ConnectionLimiter {

    private final int maxPerKey;
    private final Map<String, Integer> open = new HashMap<>();

    public ConnectionLimiter(int maxPerKey) {
        this.maxPerKey = maxPerKey;
    }

    /** true = connection admitted (give it back with {@link #release}); false = quota reached. */
    public synchronized boolean acquire(String key) {
        Integer n = open.get(key);
        int count = n == null ? 0 : n;
        if (count >= maxPerKey) return false;
        open.put(key, count + 1);
        return true;
    }

    public synchronized void release(String key) {
        Integer n = open.get(key);
        if (n == null) return;
        if (n <= 1) open.remove(key);
        else open.put(key, n - 1);
    }

    synchronized int size() {
        return open.size();
    }
}
