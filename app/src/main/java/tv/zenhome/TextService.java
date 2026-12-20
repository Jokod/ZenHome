package tv.zenhome;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import tv.zenhome.web.Json;

/**
 * Remote keyboard: writes into the focused input field on request from the web panel.
 * The service listens to no event (empty onAccessibilityEvent), reads the screen only on an
 * explicit call to {@link #setText} / {@link #state}, and never logs the text.
 * It is reachable only from this process (no intent, no exposed binder).
 */
public class TextService extends AccessibilityService {

    private static volatile TextService instance;
    public static final int MAX_TEXT = 2000;

    @Override
    protected void onServiceConnected() {
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (instance == this) instance = null;
        return super.onUnbind(intent);
    }

    public static boolean isRunning() {
        return instance != null;
    }

    /**
     * Home and Back without going through "input keyevent" (which many TVs refuse to an ordinary app).
     * @return true if the service is active and the system performed the action; false: do it another way
     */
    public static boolean globalAction(String key) {
        TextService s = instance;
        if (s == null) return false;
        if ("home".equals(key)) return s.performGlobalAction(GLOBAL_ACTION_HOME);
        if ("back".equals(key)) return s.performGlobalAction(GLOBAL_ACTION_BACK);
        return false;
    }

    /** The focused input field (package-visible: tests replace it). */
    AccessibilityNodeInfo focusedInput() {
        AccessibilityNodeInfo root = rootNode();
        return root == null ? null : editable(root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT));
    }

    /** The active window (package-visible: tests replace it). */
    AccessibilityNodeInfo rootNode() {
        return getRootInActiveWindow();
    }

    /** The node if it exists and accepts text, otherwise null. */
    static AccessibilityNodeInfo editable(AccessibilityNodeInfo f) {
        return f != null && f.isEditable() ? f : null;
    }

    /** Reads isShowingHintText() (API 26) by reflection, because the build android.jar is API 23 (tests replace it). */
    interface HintProbe {
        boolean showing(AccessibilityNodeInfo f) throws Exception;
    }

    static HintProbe hintProbe = new HintProbe() {
        @Override public boolean showing(AccessibilityNodeInfo f) throws Exception {
            return ((Boolean) AccessibilityNodeInfo.class.getMethod("isShowingHintText").invoke(f)).booleanValue();
        }
    };

    private static boolean showingHint(AccessibilityNodeInfo f) {
        if (Build.VERSION.SDK_INT < 26) return false;
        try {
            return hintProbe.showing(f);
        } catch (Exception e) {
            return false;
        }
    }

    /** JSON: service active?, input field active?, current text (never for a password). */
    public static String state() {
        TextService s = instance;
        if (s == null) return "{\"ok\":true,\"enabled\":false,\"field\":false}";
        AccessibilityNodeInfo f = s.focusedInput();
        if (f == null) return "{\"ok\":true,\"enabled\":true,\"field\":false}";
        boolean pwd = f.isPassword();
        CharSequence t = f.getText();
        boolean hint = showingHint(f);
        String text = (pwd || hint || t == null) ? "" : t.toString();
        return "{\"ok\":true,\"enabled\":true,\"field\":true,\"password\":" + pwd
                + ",\"text\":" + Json.quote(text) + "}";
    }

    /**
     * @param append true: appends to the existing text; false: replaces the whole field
     * @param enter  true: then submits (keyboard Enter key, Android 11+ only)
     * @return "ok", or "enter-unsupported" if Enter is impossible; the text is never echoed
     */
    public static String setText(String text, boolean append, boolean enter) throws Exception {
        TextService s = instance;
        if (s == null) throw new IllegalStateException("accessibility service not enabled");
        if (text == null) text = "";
        if (text.length() > MAX_TEXT) throw new IllegalArgumentException("text too long (max " + MAX_TEXT + ")");
        AccessibilityNodeInfo f = s.focusedInput();
        if (f == null) throw new IllegalStateException("no active text field on the TV");
        String out = text;
        if (append) {
            CharSequence cur = f.getText();
            boolean hint = showingHint(f);
            if (cur != null && !hint) out = cur.toString() + text;
        }
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, out);
        if (!f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            throw new IllegalStateException("the field refused the text");
        }
        Bundle sel = new Bundle();
        sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, out.length());
        sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, out.length());
        f.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
        if (enter) return pressEnter(f) ? "ok" : "enter-unsupported";
        return "ok";
    }

    /** Id of ACTION_IME_ENTER (android.R.id.accessibilityActionImeEnter, API 30). */
    static final int ACTION_IME_ENTER_ID = 0x01020054;

    private static boolean pressEnter(AccessibilityNodeInfo f) {
        return Build.VERSION.SDK_INT >= 30 && f.performAction(ACTION_IME_ENTER_ID);
    }
}
