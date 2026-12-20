package tv.zenhome.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class JsonTest {

    @Test
    public void readsStringsNumbersAndBooleansAsText() {
        Json j = Json.parse("{\"a\":\"x\\ny\",\"n\":12,\"f\":1.5,\"t\":true,\"z\":null,\"o\":{\"k\":1},\"l\":[1,2]}");
        assertEquals("x\ny", j.str("a"));
        assertEquals("12", j.str("n"));
        assertEquals("1.5", j.str("f"));
        assertEquals("true", j.str("t"));
        assertNull(j.str("z"));
        assertNull(j.str("missing"));
        assertEquals("{\"k\":1}", j.str("o"));
        assertEquals("[1,2]", j.str("l"));
    }

    @Test
    public void anythingUnusableGivesAnEmptyObject() {
        assertNull(Json.parse(null).str("a"));
        assertNull(Json.parse("").str("a"));
        assertNull(Json.parse("home").str("a"));
        assertNull(Json.parse("{broken").str("a"));
        assertNull(Json.parse("[{\"a\":1}]").str("a"));
    }

    @Test
    public void refusesInputNestedTooDeep() {
        StringBuilder ok = new StringBuilder();
        for (int i = 0; i < Json.MAX_DEPTH - 1; i++) ok.append("{\"a\":");
        ok.append("\"leaf\"");
        for (int i = 0; i < Json.MAX_DEPTH - 1; i++) ok.append('}');
        assertTrue(Json.parse(ok.toString()).str("a").startsWith("{"));

        StringBuilder deep = new StringBuilder("{\"a\":");
        for (int i = 0; i < 100000; i++) deep.append('[');
        assertNull(Json.parse(deep.toString()).str("a"));
    }

    @Test
    public void depthCounting() {
        assertFalse(Json.tooDeep(""));
        assertFalse(Json.tooDeep(repeat("[", Json.MAX_DEPTH)));
        assertTrue(Json.tooDeep(repeat("[", Json.MAX_DEPTH + 1)));
        // brackets inside a string do not count, even after an escaped quote
        assertFalse(Json.tooDeep("{\"a\":\"" + repeat("[", 100) + "\\\"" + repeat("{", 100) + "\"}"));
        // closing stays possible, and extra closers do not make the depth negative
        assertFalse(Json.tooDeep(repeat("[", Json.MAX_DEPTH) + repeat("]", Json.MAX_DEPTH) + repeat("[", Json.MAX_DEPTH)));
        assertFalse(Json.tooDeep("]]]]" + repeat("[", Json.MAX_DEPTH)));
    }

    private static String repeat(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    @Test
    public void quoteEscapes() {
        assertEquals("null", Json.quote(null));
        assertEquals("\"a\\\\b\\\"c\\n\\r\\td\\u0001é\"", Json.quote("a\\b\"c\n\r\td\u0001é"));
    }
}
