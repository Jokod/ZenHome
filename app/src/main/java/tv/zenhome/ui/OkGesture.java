package tv.zenhome.ui;

import android.view.KeyEvent;
import android.view.View;

/**
 * Long press on OK = tile menu. Some remotes (infrared Sony) send a held press as a burst of short presses:
 * BURST_PRESSES presses less than BURST_GAP_MS apart count as a long press.
 */
public final class OkGesture {

    public static final int BURST_PRESSES = 3;

    private final DockView dockView;
    private final DockView.Actions actions;
    private boolean swallowOkUp = false;
    private View burstView;
    private int okBurst = 0;
    private long lastOkUp = 0, lastOkEvent = 0;
    private boolean burstSwallow = false;     // burst already turned into a long press: swallow the rest

    public OkGesture(DockView dockView, DockView.Actions actions) {
        this.dockView = dockView;
        this.actions = actions;
    }

    public static boolean isOk(int c) {
        return c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    /** True if the event (an OK key) is consumed; otherwise it proceeds normally. */
    public boolean handle(KeyEvent e, View focus, boolean overlaysEmpty) {
        long t = e.getEventTime();
        if (burstSwallow) {
            if (t - lastOkEvent < DockView.BURST_GAP_MS) {
                lastOkEvent = t;
                return true;
            }
            burstSwallow = false;
        }
        lastOkEvent = t;
        boolean inDock = focus != null && dockView.isInDock(focus);
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && overlaysEmpty && inDock) {
            okBurst = (focus == burstView && t - lastOkUp < DockView.BURST_GAP_MS) ? okBurst + 1 : 1;
            burstView = focus;
            if (okBurst >= 2) dockView.cancelPendingClick();
            if (okBurst >= BURST_PRESSES) {
                okBurst = 0;
                burstSwallow = true;
                openMenu(focus);
                return true;
            }
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            lastOkUp = t;
            if (swallowOkUp) {
                swallowOkUp = false;
                return true;
            }
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN && overlaysEmpty && (e.getRepeatCount() >= 1 || e.isLongPress())
                && inDock) {
            swallowOkUp = true;
            openMenu(focus);
            return true;
        }
        return swallowOkUp && e.getAction() == KeyEvent.ACTION_DOWN;
    }

    private void openMenu(View focus) {
        focus.cancelLongPress();
        focus.setPressed(false);
        actions.showTileMenu(dockView.indexOf(focus));
    }
}
