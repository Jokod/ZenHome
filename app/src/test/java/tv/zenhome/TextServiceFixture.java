package tv.zenhome;

import android.view.accessibility.AccessibilityNodeInfo;

import org.robolectric.Robolectric;

/** Accessibility service "plugged in" for tests, with or without an active input field. */
public final class TextServiceFixture {

    private TextServiceFixture() { }

    /** The real TextService, but its active field is supplied by the test (findFocus does not exist under Robolectric). */
    public static final class Fake extends TextService {
        public AccessibilityNodeInfo field;

        @Override
        AccessibilityNodeInfo focusedInput() {
            return field;
        }
    }

    public static Fake connect(boolean withFocusedField) {
        Fake s = Robolectric.setupService(Fake.class);
        s.onServiceConnected();                        // protected: accessible because this fixture is in the same package
        if (withFocusedField) {
            AccessibilityNodeInfo field = AccessibilityNodeInfo.obtain();
            field.setEditable(true);
            field.setFocused(true);
            field.setText("avant ");
            seal(field);
            s.field = field;
        }
        return s;
    }

    /** Android refuses performAction on an "unsealed" node (the normal state of nodes received from the system). */
    private static void seal(AccessibilityNodeInfo node) {
        try {
            AccessibilityNodeInfo.class.getDeclaredMethod("setSealed", boolean.class).invoke(node, true);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static void disconnect(TextService s) {
        s.onUnbind(null);
    }
}
