package tv.zenhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Restarts the web panel server without waiting for the home screen: at TV boot (which may land
 * directly on an HDMI input) and after a Zen Home update (which kills the process).
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)) {   // quick boot on some TVs
            WebServerService.ensure(context);
        }
    }
}
