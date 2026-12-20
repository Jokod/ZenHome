package tv.zenhome.ui;

import android.graphics.Typeface;

import tv.zenhome.actions.ActionsTestBase;

/** Base of the UI tests: a simulated context with real strings (English by default) and a view factory. */
public abstract class UiTestBase extends ActionsTestBase {

    protected final Ui ui = new Ui(app, 1f, new Typeface[] {Typeface.SERIF, Typeface.SANS_SERIF, Typeface.MONOSPACE});

    protected void clearPrefs() {
        tv.zenhome.config.Prefs.of(app).edit().clear().commit();
    }
}
