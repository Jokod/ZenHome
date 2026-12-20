# Zen Home troubleshooting and recovery

**Principle: a fix can always be sent to the TV.** Network adb debugging is an Android service: a Zen Home crash does not turn it off. A refused install leaves the old version in place. Nothing below "bricks" the TV.

In the commands below, replace `TV_IP` with the TV's address (for example `192.168.1.25`).

```
adb connect TV_IP:5555
adb install -r dist/ZenHome.apk
```

## What Zen Home does on its own

- **Safe mode.** If the home screen crashes 3 times in a row at startup (within 2 minutes), the next start shows a minimal screen: the list of your apps, the web panel address and the PIN. Your settings are not touched. The web server still runs: you can send a fixed APK from the **Apps** tab of the panel.
- **Leaving safe mode.** Automatic when a new version is installed. Otherwise: the "Try normal mode again" button on the screen (it overrides a `zenhome_safe = 1` that is still set; to force safe mode again, first set `0`, restart the home screen, then set `1` again), or `adb shell settings put global zenhome_safe 0`.
- **Forcing safe mode** (to try it or to troubleshoot): `adb shell settings put global zenhome_safe 1`. To go back: `adb shell settings put global zenhome_safe 0`, then `adb shell settings delete global zenhome_safe`.

## After every install by the kit

The kit waits for Zen Home to start and looks for a recent crash (`logcat -b crash`). If it finds one, it prints it and reminds you what to do. Nothing to do if the message is green.

## Failures

| Symptom | What to do |
|---|---|
| **"Safe mode" screen** | Zen Home crashed several times. Install a fix: web panel (Apps tab) or `adb install -r dist/ZenHome.apk`. To understand why: `adb logcat -b crash -d \| grep tv.zenhome`. |
| **Install refused: `INSTALL_FAILED_VERSION_DOWNGRADE`** | The TV has a newer version. Android does not allow going back. Rebuild the old version with a higher number: `make rollback TAG=v2.7 INSTALLED=<installed versionCode>`, then `adb install -r` the file it names (in `.local/rollback/`). |
| **`INSTALL_FAILED_UPDATE_INCOMPATIBLE` or a signature error** | The APK is not signed with the same key as the Zen Home on the TV. Get the right key back (see "Lost key"). `make release-check` already refuses to ship an APK whose fingerprint is not the one in `app/key.sha256`. |
| **`INSTALL_FAILED_INSUFFICIENT_STORAGE`** | Free up space on the TV (uninstall unused apps, clear an app's cache). A 300 MB APK needs about 660 MB free. |
| **Black screen / no home screen** | `adb connect TV_IP:5555`, then kit option 6 ("Restore everything as before"), which re-enables the original home screen. By hand: `adb shell pm list packages -d` to see what is disabled, `adb shell pm enable <package>` to re-enable the original home screen, then `adb shell input keyevent KEYCODE_HOME`. |
| **The web panel does not answer** | The address and PIN are at the bottom left of Zen Home (or on the safe mode screen). Same Wi-Fi network as the TV, port 8080. After a restart, wait a minute. Also check `adb shell dumpsys activity services tv.zenhome`. |
| **`adb connect` refuses** | On the TV: Settings → Device Preferences → Developer options → USB / network debugging on. The TV's IP address may have changed. |
| **Zen Home crashes in a loop without entering safe mode** | Force it: `adb shell settings put global zenhome_safe 1`, then install the fix. |

## Signing key

The TV only accepts an update if the APK is signed with **the same key** as the installed version. That key is the file `.local/key.jks` (never committed); its public fingerprint is in `app/key.sha256`.

- **Back up `.local/key.jks`** somewhere safe, outside the repository (password manager, USB stick). Without it, no update on top of the installed app is possible anymore.
- The build refuses to create a new key silently (`NEW_KEY=1` is required).
- Check an APK's fingerprint: `apksigner verify --print-certs dist/ZenHome.apk`.

### Lost key

The TV will work again, but Zen Home must be reinstalled, which loses its settings (title, dock, custom wallpapers, MQTT, PIN):

1. `adb uninstall tv.zenhome`
2. `NEW_KEY=1 make build`, then update `app/key.sha256` with the new fingerprint.
3. Kit option 3 (full wizard) to reinstall and reconfigure.
4. Back up the new `.local/key.jks` right away.

## Ship a version safely (developers)

1. Raise `android:versionCode` in `app/src/main/AndroidManifest.xml` (mandatory: Android refuses any lower or equal number).
2. `make release-check`: build, signature, key fingerprint, `versionCode`, manifest, web build, tests. If it fails, **do not install the APK**.
3. Put a git tag (for example `v2.7`) on what is shipped: that is what makes `make rollback TAG=v2.7` possible later.
4. Install on the TV, let the kit run its check, look at the home screen.

## Useful logs

```
adb logcat -b crash -d | grep tv.zenhome        # crashes
adb logcat -d -s ZenGuard ZenHttp ZenWeb ZenHome # crash guard, web server, home screen
```
