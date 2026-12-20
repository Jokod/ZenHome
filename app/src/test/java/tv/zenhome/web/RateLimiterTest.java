package tv.zenhome.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RateLimiterTest {

    private static final class FakeClock implements RateLimiter.Clock {
        long t = 1_000_000L;
        public long now() { return t; }
    }

    @Test
    public void limitsAfterMaxHitsAndReleasesWhenWindowEnds() {
        FakeClock c = new FakeClock();
        RateLimiter r = new RateLimiter(3, 1000, 10, c);
        assertFalse(r.isLimited("a"));
        r.hit("a"); r.hit("a");
        assertFalse(r.isLimited("a"));
        r.hit("a");
        assertTrue(r.isLimited("a"));
        assertFalse(r.isLimited("b"));
        c.t += 1000;                      // the window still lasts exactly 1000 ms
        assertTrue(r.isLimited("a"));
        c.t += 1;
        assertFalse(r.isLimited("a"));
        assertEquals(0, r.size());        // the expired entry was removed
    }

    @Test
    public void hitAfterWindowStartsANewWindow() {
        FakeClock c = new FakeClock();
        RateLimiter r = new RateLimiter(2, 1000, 10, c);
        r.hit("a"); r.hit("a");
        assertTrue(r.isLimited("a"));
        c.t += 1500;
        r.hit("a");
        assertFalse(r.isLimited("a"));
        r.hit("a");
        assertTrue(r.isLimited("a"));
        assertEquals(1, r.size());
    }

    @Test
    public void clearForgetsTheKey() {
        RateLimiter r = new RateLimiter(1, 1000, 10, new FakeClock());
        r.hit("a");
        assertTrue(r.isLimited("a"));
        r.clear("a");
        assertFalse(r.isLimited("a"));
        r.clear("never-seen");
    }

    @Test
    public void retryAfterReportsTheRemainingBlock() {
        FakeClock c = new FakeClock();
        RateLimiter r = new RateLimiter(2, 1000, 10, c);
        assertEquals(0, r.retryAfterMs("a"));          // unknown
        r.hit("a");
        assertEquals(0, r.retryAfterMs("a"));          // not blocked yet
        r.hit("a");
        assertEquals(1000, r.retryAfterMs("a"));
        c.t += 400;
        assertEquals(600, r.retryAfterMs("a"));
        c.t += 700;
        assertEquals(0, r.retryAfterMs("a"));          // window over, entry not purged yet
    }

    @Test
    public void fullTablePurgesExpiredKeysFirst() {
        FakeClock c = new FakeClock();
        RateLimiter r = new RateLimiter(5, 1000, 3, c);
        r.hit("old1"); r.hit("old2");
        c.t += 600;
        r.hit("fresh");
        c.t += 600;                                    // old1 and old2 expired, fresh did not
        r.hit("new");
        assertEquals(2, r.size());
        r.hit("fresh");                                // still known
        assertFalse(r.isLimited("fresh"));
    }

    @Test
    public void fullTableOfLiveKeysEvictsTheOldest() {
        FakeClock c = new FakeClock();
        RateLimiter r = new RateLimiter(1, 10_000, 3, c);
        r.hit("first");
        c.t += 10;
        r.hit("second");
        c.t += 10;
        r.hit("third");
        c.t += 10;
        r.hit("fourth");                               // evicts "first"
        assertEquals(3, r.size());
        assertFalse(r.isLimited("first"));
        assertTrue(r.isLimited("second"));
        assertTrue(r.isLimited("fourth"));
    }

    @Test
    public void evictionKeepsTheOldestWhateverTheIterationOrder() {
        FakeClock c = new FakeClock();
        RateLimiter r = new RateLimiter(1, 10_000, 2, c);
        r.hit("newer");
        c.t -= 5;                                      // "older" starts before "newer"
        r.hit("older");
        c.t += 5;
        r.hit("x");
        assertFalse(r.isLimited("older"));
        assertTrue(r.isLimited("newer"));
    }

    @Test
    public void systemClockIsUsable() {
        RateLimiter r = new RateLimiter(1, 60_000, 2, RateLimiter.SYSTEM);
        r.hit("a");
        assertTrue(r.isLimited("a"));
    }
}
