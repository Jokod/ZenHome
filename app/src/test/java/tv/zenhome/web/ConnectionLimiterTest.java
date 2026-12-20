package tv.zenhome.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ConnectionLimiterTest {

    @Test
    public void admitsUpToTheQuotaPerKey() {
        ConnectionLimiter l = new ConnectionLimiter(2);
        assertTrue(l.acquire("a"));
        assertTrue(l.acquire("a"));
        assertFalse(l.acquire("a"));
        assertTrue(l.acquire("b"));
        assertEquals(2, l.size());
    }

    @Test
    public void releaseFreesASlotAndForgetsEmptyKeys() {
        ConnectionLimiter l = new ConnectionLimiter(2);
        l.acquire("a"); l.acquire("a");
        l.release("a");
        assertEquals(1, l.size());
        assertTrue(l.acquire("a"));
        l.release("a"); l.release("a");
        assertEquals(0, l.size());
        l.release("a");                  // unknown key: no effect
        l.release("never");
        assertEquals(0, l.size());
    }
}
