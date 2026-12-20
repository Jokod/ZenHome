package tv.zenhome;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.util.Log;
import android.widget.Toast;

import java.util.Locale;

/**
 * Follow-up of a PackageInstaller session: shows the system confirmation on the TV
 * (STATUS_PENDING_USER_ACTION) or a success / failure message.
 * Not exported: only the system's explicit PendingIntent reaches us.
 */
public class ApkInstallReceiver extends BroadcastReceiver {

    public static final String ACTION = "tv.zenhome.APK_INSTALL";
    private static final String TAG = "ZenApk";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        // Ignore open broadcasts: only react to the PackageInstaller PendingIntent
        if (!ACTION.equals(intent.getAction())) return;

        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION:
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null && isSafeInstallConfirm(confirm)) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        context.startActivity(confirm);
                    } catch (Exception e) {
                        Log.w(TAG, "cannot show install confirm", e);
                        toast(context, "Open the install confirmation on the TV");
                    }
                } else {
                    Log.w(TAG, "refused suspicious install confirm intent");
                    toast(context, "Install confirmation refused (suspicious intent)");
                }
                break;
            case PackageInstaller.STATUS_SUCCESS:
                toast(context, "App installed");
                break;
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                toast(context, "Installation cancelled");
                break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                toast(context, "Conflict: incompatible signature or version");
                break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                toast(context, "APK not compatible with this TV");
                break;
            case PackageInstaller.STATUS_FAILURE_INVALID:
                // Android also files the refusal of an older version under "invalid"
                boolean downgrade = msg != null && msg.toUpperCase(Locale.ROOT).contains("DOWNGRADE");
                toast(context, downgrade ? "Older than the installed version: refused by Android"
                        : "Invalid APK");
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                toast(context, "Not enough storage space");
                break;
            default:
                Log.w(TAG, "install failed status=" + status + " " + msg);
                toast(context, msg != null && msg.length() > 0 ? msg : "Installation failed");
                break;
        }
    }

    /**
     * Guards against intent redirection (the receiver is already not exported).
     * TV OEMs use package installers with varied names: mainly refuse dangerous
     * targets rather than enforce an allowlist that is too strict.
     */
    static boolean isSafeInstallConfirm(Intent confirm) {
        if (confirm == null) return false;
        ComponentName cn = confirm.getComponent();
        String pkg = confirm.getPackage();
        if (pkg == null && cn != null) pkg = cn.getPackageName();
        // Never relaunch our own app through this extra
        if ("tv.zenhome".equals(pkg)) return false;
        String action = confirm.getAction();
        if (Intent.ACTION_VIEW.equals(action) || Intent.ACTION_SEND.equals(action)
                || Intent.ACTION_SENDTO.equals(action)) {
            return false;
        }
        // No package nor component: require an install action
        if (pkg == null) return isInstallAction(action);
        String p = pkg.toLowerCase(Locale.ROOT);
        // Loose allowlist of known installers + permissioncontroller
        if (p.contains("packageinstaller") || p.contains("permissioncontroller")
                || "com.android.systemui".equals(p)) {
            return true;
        }
        // Other system / OEM component: OK if the action is install-related
        if (isInstallAction(action)) return true;
        // No clear action: accept android.* / com.android.* / com.google.android.* packages
        return p.startsWith("android.") || p.startsWith("com.android.") || p.startsWith("com.google.android.");
    }

    private static boolean isInstallAction(String action) {
        if (action == null) return false;
        String a = action.toLowerCase(Locale.ROOT);
        return a.contains("install") || a.contains("package");
    }

    private static void toast(Context c, String text) {
        try {
            Toast.makeText(c.getApplicationContext(), text, Toast.LENGTH_LONG).show();
        } catch (Exception ignored) { }
    }
}
