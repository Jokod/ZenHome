package tv.zenhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageInstaller;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowToast;

@RunWith(RobolectricTestRunner.class)
public class ApkInstallReceiverTest {

    private final Application app = RuntimeEnvironment.getApplication();
    private final ApkInstallReceiver receiver = new ApkInstallReceiver();

    private Intent status(int status, String message) {
        Intent i = new Intent(ApkInstallReceiver.ACTION).putExtra(PackageInstaller.EXTRA_STATUS, status);
        if (message != null) i.putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, message);
        return i;
    }

    private String toastFor(int status, String message) {
        ShadowToast.reset();
        receiver.onReceive(app, status(status, message));
        return ShadowToast.getTextOfLatestToast();
    }

    @Test
    public void ignoresNullIntentsAndForeignActions() {
        ShadowToast.reset();
        receiver.onReceive(app, null);
        receiver.onReceive(app, new Intent("autre.action"));
        receiver.onReceive(app, new Intent());
        assertNull(ShadowToast.getLatestToast());
    }

    @Test
    public void everyStatusHasItsMessage() {
        assertEquals("App installed", toastFor(PackageInstaller.STATUS_SUCCESS, null));
        assertEquals("Installation cancelled", toastFor(PackageInstaller.STATUS_FAILURE_ABORTED, null));
        assertEquals("Conflict: incompatible signature or version", toastFor(PackageInstaller.STATUS_FAILURE_CONFLICT, null));
        assertEquals("APK not compatible with this TV", toastFor(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, null));
        assertEquals("Invalid APK", toastFor(PackageInstaller.STATUS_FAILURE_INVALID, null));
        assertEquals("Invalid APK", toastFor(PackageInstaller.STATUS_FAILURE_INVALID, "INSTALL_FAILED_INVALID_APK"));
        assertEquals("Older than the installed version: refused by Android",
                toastFor(PackageInstaller.STATUS_FAILURE_INVALID, "INSTALL_FAILED_VERSION_DOWNGRADE: Downgrade detected"));
        assertEquals("Not enough storage space", toastFor(PackageInstaller.STATUS_FAILURE_STORAGE, null));
    }

    @Test
    public void otherFailuresShowTheSystemMessageOrAGenericOne() {
        assertEquals("Raison du système", toastFor(PackageInstaller.STATUS_FAILURE, "Raison du système"));
        assertEquals("Installation failed", toastFor(PackageInstaller.STATUS_FAILURE, null));
        assertEquals("Installation failed", toastFor(PackageInstaller.STATUS_FAILURE, ""));
        ShadowToast.reset();
        receiver.onReceive(app, new Intent(ApkInstallReceiver.ACTION));       // no status: failure
        assertEquals("Installation failed", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void aToastFailureNeverEscapes() {
        receiver.onReceive(null, status(PackageInstaller.STATUS_SUCCESS, null));
    }

    @Test
    public void showsTheSystemConfirmationWhenItLooksSafe() {
        Intent confirm = new Intent("android.content.pm.action.CONFIRM_INSTALL").setPackage("com.google.android.packageinstaller");
        receiver.onReceive(app, status(PackageInstaller.STATUS_PENDING_USER_ACTION, null).putExtra(Intent.EXTRA_INTENT, confirm));
        Intent started = Shadows.shadowOf(app).getNextStartedActivity();
        assertEquals("com.google.android.packageinstaller", started.getPackage());
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void tellsTheUserWhenTheConfirmationCannotBeShown() {
        Context failing = new ContextWrapper(app) {
            @Override public void startActivity(Intent intent) { throw new SecurityException("denied"); }
        };
        Intent confirm = new Intent().setPackage("com.android.packageinstaller");
        ShadowToast.reset();
        receiver.onReceive(failing, status(PackageInstaller.STATUS_PENDING_USER_ACTION, null).putExtra(Intent.EXTRA_INTENT, confirm));
        assertEquals("Open the install confirmation on the TV", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void refusesASuspiciousOrMissingConfirmation() {
        Intent evil = new Intent(Intent.ACTION_VIEW).setPackage("com.evil");
        for (Intent extra : new Intent[] {evil, null}) {
            ShadowToast.reset();
            Intent i = status(PackageInstaller.STATUS_PENDING_USER_ACTION, null);
            if (extra != null) i.putExtra(Intent.EXTRA_INTENT, extra);
            receiver.onReceive(app, i);
            assertEquals("Install confirmation refused (suspicious intent)", ShadowToast.getTextOfLatestToast());
            assertNull(Shadows.shadowOf(app).getNextStartedActivity());
        }
    }

    private static Intent pkg(String p, String action) {
        Intent i = new Intent().setPackage(p);
        if (action != null) i.setAction(action);
        return i;
    }

    @Test
    public void safeConfirmationRules() {
        assertFalse(ApkInstallReceiver.isSafeInstallConfirm(null));
        // our own app, by package or by component
        assertFalse(ApkInstallReceiver.isSafeInstallConfirm(pkg("tv.zenhome", null)));
        assertFalse(ApkInstallReceiver.isSafeInstallConfirm(new Intent().setComponent(new ComponentName("tv.zenhome", "x.Y"))));
        // actions that open something else
        for (String a : new String[] {Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SENDTO}) {
            assertFalse(a, ApkInstallReceiver.isSafeInstallConfirm(pkg("com.android.packageinstaller", a)));
        }
        // known installers
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.google.android.PackageInstaller", null)));
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.google.android.permissioncontroller", null)));
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.android.systemui", null)));
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(
                new Intent().setComponent(new ComponentName("com.android.packageinstaller", "x.Y"))));
        // other component: an install action is enough
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.oem.thing", "oem.action.INSTALL_APP")));
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.oem.thing", "oem.action.PACKAGE_STUFF")));
        assertFalse(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.oem.thing", "oem.action.OTHER")));
        assertFalse(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.oem.thing", null)));
        // no action: only Android / Google packages pass
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(pkg("android.thing", null)));
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.android.thing", null)));
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(pkg("com.google.android.thing", null)));
        // no package nor component
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(new Intent("x.INSTALL")));
        assertTrue(ApkInstallReceiver.isSafeInstallConfirm(new Intent("x.package.y")));
        assertFalse(ApkInstallReceiver.isSafeInstallConfirm(new Intent("x.OTHER")));
        assertFalse(ApkInstallReceiver.isSafeInstallConfirm(new Intent()));
    }
}
