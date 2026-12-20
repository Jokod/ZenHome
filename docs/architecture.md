# Zen Home and kit architecture

This document describes how the repository is laid out, how the app is split into packages, how it is tested, and how it is shipped to a TV without any risk of making it unusable.

## Overview

The repository contains two things:

- **the kit** (`toolkit/`, `install/`): scripts that run on the PC and drive the TV with `adb`;
- **Zen Home** (`app/`): the Android TV home screen, written in dependency-free Java, with a web panel (Vite) served by the TV itself.

```
install/{windows,macos,linux}/   launchers to double-click
install/remote/                  one-command installers (install.sh, install.ps1), repo.txt; the public signing key is added by make release-keygen
toolkit/                         unbloat.sh, unbloat.ps1, adb-pins.txt (adb version and SHA-256), lists/
dist/ZenHome.apk                 ready-to-install APK (signed)
app/
  src/main/java/tv/zenhome/      Java code (packages below)
  src/main/res/                  strings (values = English, values-fr = French), icons
  src/main/assets/               fonts/, walls/ (bundled photos), web/ (compiled panel, generated)
  src/test/java/                 JUnit + Robolectric tests
  web/                           web panel: src/ (JS), test/ (Vitest), vite.config.js
  test/                          pom.xml and coverage-scope.txt (test tooling, never in the APK)
  key.sha256                     public fingerprint of the signing key
dev/build/                       build-apk.sh, env.sh, lock.sh: compile and sign the APK
dev/release/                     deploy, release-check, rollback, signing key, release package, adb pin
dev/test/                        Java tests and coverage, kit and installer tests, test tooling
dev/check/                       lint and cited-paths check (Linux / macOS)
docs/                            this documentation
.github/workflows/ci.yml         continuous integration
Makefile                         entry point for build, test and release targets
backups/, .local/                created at run time, ignored by git
```

File and folder names are English, lowercase, with hyphens. The scripts and the app are bilingual (French and English): the language follows the system or browser language.

## The Android app

Four components are declared in the manifest. Their names never change: the kit and TVs that are already set up refer to them.

| Component | Role |
|---|---|
| `tv.zenhome.Home` | the home screen (photo, clock, dock) |
| `tv.zenhome.WebServerService` | local HTTP server (port 8080), started before anything else |
| `tv.zenhome.ApkInstallReceiver` | result of the installs requested from the panel |
| `tv.zenhome.TextService` | accessibility service: remote keyboard, Home and Back keys |

`BootReceiver` (starts the server at boot and after an update) and `safe.SafeHome` (safe mode activity) complete the list.

The manifest keeps `READ_EXTERNAL_STORAGE` and `WRITE_EXTERNAL_STORAGE` only for the legacy `ZenHome/` wallpaper folder (`WallStore`), where kit option 4 pushes photos with `adb`. Removing them would change the manifest, so they stay and the manifest remains identical to the version already on the TVs.

Packages under `app/src/main/java/tv/zenhome/`:

| Package | Contents |
|---|---|
| `safe/` | `CrashGuard` (detects a crash loop), `SafeHome` (minimal screen) |
| `config/` | settings and state: `Prefs`, `GlobalSettings` (settings sent by the kit), `PinStore`, `Validators`, `NetUtil`, `WallStore`, `SnapshotStore`, `DockConfig`, `MqttConfig`, `StatusJson`, `AppInfo` |
| `actions/` | what the app does on the TV: `AppLauncher`, `AppCatalog`, `KeyInjector`, `ApkInstaller` |
| `web/` | HTTP server (`MiniHttp`), router (`WebPanel`, `Routes`, `Route`), `Auth`, limiters (`RateLimiter`, `ConnectionLimiter`), `StaticAssets`, `Json`, helpers (`Reply`, `Mime`, `Bytes`), and `api/` (one handler per domain: apps, config, wallpapers, snapshots, MQTT, remote) |
| `mqtt/` | `MqttBridge` (connection and reconnection), `MqttClient` (client interface), `MqttLite` (MQTT 3.1.1 client), `MqttCommands`, `HaDiscovery` |
| `ui/` | the home screen: `DockView`, `DockModel`, `DockGeometry`, `WallpaperController`, `Overlays`, `AppGrid`, `GridIcon`, `Editor`, `OkGesture`, `Ui`, `Fonts`, `Str` |
| `util/` | small helpers (`Io`) |

Code rules:

- Java 8, `android.jar` API 23, minSdk 21. No `java.util.function`, streams or `Optional` (API 24 and above).
- The `Settings.Global` keys (`zenhome_*`) and the `zenhome` preferences file do not change: the kit and TVs that are already installed use them.
- HTTP routes and their JSON responses do not change without a reason: the web panel, Home Assistant and MQTT depend on them.
- Anything that depends on the system (network, clock, threads, command execution) goes through a small interface that the tests replace (`Env`, `Runner`, `Source`, `Assets`, `Connector`…).
- UI texts are in `res/values/strings.xml` and `res/values-fr/strings.xml`, with the same keys. A test checks that both files define the same keys and that every key used in the code exists.

HTTP limits (see `MiniHttp`, `Auth`, `AppsApi`, `WallsApi`): 8 simultaneous connections per client, 8 MB for JSON bodies and wallpapers, 300 MB for APK uploads (free space of twice the size plus 64 MB required), 3 APK uploads per 15 minutes per client, and 12 wrong PINs per minute per client (60 per 10 minutes overall) before HTTP 429.

The permanent notification of `WebServerService` shows the panel address and the PIN, on purpose: the PIN is also on the TV screen.

## The web panel

`app/web/src/`: `main.js` (startup), `api.js` (HTTP client, session PIN), `i18n.js` (French or English from the browser language), `views/` (login, shell with the tabs), `panels/` (home, wallpapers, remote, apps, MQTT, system), `ui/` (DOM and toast helpers) and `styles/`. `make web` compiles everything into `app/src/main/assets/web/` with stable file names (`assets/index.js`, `assets/style.css`), so the cache is revalidated on every load (see `StaticAssets`). The compiled panel is committed so the APK can be built without Node.js.

## Tests

| Command | What it checks |
|---|---|
| `make test` | Java tests (JUnit + Robolectric) and JaCoCo coverage: **100 % of lines and branches** of all `tv.zenhome.*` |
| `make test-web` | JS tests (Vitest): **100 %** of lines, branches, functions and statements of `app/web/src/` |
| `make lint` | `javac -Xlint:all`, `bash -n`, `shellcheck`, PSScriptAnalyzer (when installed) |
| `make check-paths` | every repository path cited in the docs, a script or the CI exists |
| `make test-cli` | command line of `toolkit/unbloat.sh` (arguments, addresses, a TV simulated by a fake adb) |
| `make test-install` | `install/remote/install.sh` end to end: throwaway key, local HTTPS server, tampered manifest or kit, wrong key, booby-trapped archives |

For the Java tests, `dev/test/test-resources.sh` compiles the real manifest, strings and assets with `aapt`, so the tests use the same resources as the APK. `app/test/coverage-scope.txt` lists the classes subject to the gate; today, that is all of the code.

100 % coverage proves that every line and branch runs under test. It does not replace a trial on the TV: Robolectric simulates Android, but not manufacturer quirks (TV inputs, system installer, `input keyevent`).

The kit scripts (`toolkit/unbloat.sh`, `toolkit/unbloat.ps1`) are not in the 100 % gate: the command line of `unbloat.sh` has its own tests, `install.ps1` is tested by the CI on Windows (`dev/test/test-install.ps1`), and `unbloat.ps1` has no automated test. They pass lint, not coverage tests.

## Recovery guarantees

A TV whose home screen crashes must never become unusable. What ensures it:

1. **Same signing key for every version.** `app/key.sha256` holds the expected fingerprint; `make release-check` refuses an APK signed differently. The key itself (`.local/key.jks`) is never committed: back it up.
2. **`versionCode` always increases.** Android refuses a downgrade. Going back means publishing a *new* version: `make rollback TAG=v2.7` rebuilds the code of a tag with a higher `versionCode`.
3. **Safe mode.** `CrashGuard` counts failed starts; after three within two minutes, `Home` opens `SafeHome` (app list, panel address, PIN). The mode is lifted when the `versionCode` changes. It can be forced or lifted over adb: `make safe-mode TV=IP MODE=on|off|status`.
4. **An update channel that survives crashes.** `WebServerService` starts first in `Home.onCreate`, and also when the TV boots (`BootReceiver`). Background threads catch their errors and carry on.
5. **Tolerant settings.** A missing or corrupted configuration falls back to the defaults.

`docs/recovery.md` gives the procedure for each failure, with the adb commands.

## Shipping a version

1. Raise `android:versionCode` in `app/src/main/AndroidManifest.xml`.
2. `make release-check`: lint, Java and JS tests at 100 %, up-to-date panel build, APK built and signed with the right key, `versionCode` above that of the previous tag, manifest unchanged (or changes announced with `ALLOW_MANIFEST_CHANGES=1`), cited paths present.
3. Install on the TV (`make install-tv TV=IP` or the panel's APK upload) and try it: home screen, dock, long-press OK, wallpapers, panel, MQTT.
4. Commit and tag the version (`git tag v2.7`). The tag is the reference for the next `release-check` and for `make rollback`.
5. For the one-command install: `make release-package` signs the kit, then attach `dist/release/` to the GitHub release. See `docs/remote-install.md`.
