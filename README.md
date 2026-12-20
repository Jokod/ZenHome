<div align="center">

# Zen Home

**Make your Android TV fast and beautiful: reversible slimming + a minimalist photo home screen.**

[![CI](https://img.shields.io/github/actions/workflow/status/Jokod/ZenHome/ci.yml?branch=main&label=CI&logo=github)](https://github.com/Jokod/ZenHome/actions/workflows/ci.yml)
[![Coverage](https://img.shields.io/badge/coverage-100%25-brightgreen?logo=jacoco)](#quality-and-tests)
[![Release](https://img.shields.io/github/v/release/Jokod/ZenHome?logo=github)](https://github.com/Jokod/ZenHome/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Jokod/ZenHome/total?logo=github&label=downloads)](https://github.com/Jokod/ZenHome/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Android 5.0+](https://img.shields.io/badge/Android%20TV-5.0%2B-3DDC84?logo=android&logoColor=white)](#compatibility)
[![Platforms](https://img.shields.io/badge/PC-Windows%20%7C%20macOS%20%7C%20Linux-lightgrey)](#how-to-use-it)
[![Languages](https://img.shields.io/badge/UI-English%20%7C%20Fran%C3%A7ais-orange)](#how-to-use-it)

[Download](https://github.com/Jokod/ZenHome/releases/latest) ·
[Quick start](#quick-start) ·
[One-command install](#without-downloading-the-repository-one-command) ·
[Troubleshooting](#troubleshooting) ·
[Architecture](docs/architecture.md)

</div>

Is your Android TV laggy, full of ads, with audio drifting out of sync during movies? This kit slims it down in a few minutes from a Windows PC, a Mac or a Linux PC. It also installs **Zen Home**, a minimalist Apple TV-style home screen.

> [!WARNING]
> **A personal project shared as is, without any warranty.** I am not responsible for any problem its use may cause to your TV, your devices or your data. Every TV is different: read the [Before using the kit on your TV](#before-using-the-kit-on-your-tv) section.

---

## Highlights

- **Reversible slimming.** Ads, telemetry and bloat are *disabled*, never uninstalled. One menu option puts everything back.
- **Zen Home.** A fast home screen (about 25 MB in memory against 187 MB for Google TV on the test TV): rotating photos, clock, a dock of 4, 6 or 8 apps, editable from the remote.
- **Web panel and remote.** From a phone or PC on the same Wi-Fi (PIN protected): change the title and dock, import wallpapers, use a remote pad and keyboard, install or update APKs, restore checkpoints.
- **Home Assistant.** MQTT with auto discovery, plus a REST fallback.
- **Cannot brick the TV.** Same signing key on every release, increasing `versionCode`, a crash guard that falls back to a minimal safe mode, and a web server that survives crashes so a fix can always be sent. See [docs/recovery.md](docs/recovery.md).
- **Safe by design.** Identity lock on the TV's serial number, protected system apps, LAN-only access, PIN with rate limiting, signed one-command installer.
- **Tested.** 100 % line and branch coverage on the Java app and the web panel, enforced in CI. See [Quality and tests](#quality-and-tests).
- **Bilingual.** The kit, the TV screens and the web panel speak English or French automatically.

---

## Contents

1. [Highlights](#highlights)
2. [Quick start](#quick-start)
3. [What the kit does](#what-the-kit-does)
4. [Compatibility](#compatibility)
5. [Before using the kit on your TV](#before-using-the-kit-on-your-tv)
6. [Prepare the TV (5 minutes)](#prepare-the-tv-5-minutes)
7. [How to use it](#how-to-use-it)
8. [Customising Zen Home](#customising-zen-home)
9. [Safety and undo](#safety-and-undo)
10. [Troubleshooting](#troubleshooting)
11. [Quality and tests](#quality-and-tests)
12. [Folder contents](#folder-contents)
13. [Contributing](#contributing)
14. [Disclaimer](#disclaimer)
15. [Credits and license](#credits-and-license)

---

## Quick start

1. Enable developer mode and debugging on the TV ([see how](#prepare-the-tv-5-minutes)).
2. Open the `install/` folder, then your system's folder, and double-click **`install/windows/start.bat`** (Windows) or **`install/macos/start.command`** (macOS), or run **`./install/linux/start.sh`** (Linux), then type the TV's IP address.
3. Accept "Allow debugging" on the TV.
4. Run options **1** (backup), **2** (slimming) and **3** (home screen), in that order.
5. If you don't like something, option **6** puts everything back as before.

## What the kit does

| Menu option | What it does | Changes the TV? |
|---|---|---|
| **1. Diagnosis + backup (changes nothing)** | Reads the Android version, memory, CPU and Wi-Fi. Backs up the list of apps and settings, with a screenshot. | No |
| **2. Slim down: ads, telemetry, useless apps** | Disables known ads, telemetry and useless services (Google, TCL, Sony, Xiaomi…). For features you may use (Chromecast, Assistant…), the kit asks you first. | Yes, reversible |
| **3. Install / update Zen Home** | Installs or updates the home screen. If Zen Home is already there: **1 = APK only** (keeps title, dock, wallpapers, MQTT, PIN) · **2 = wizard** (reconfigures). First install: title, 4/6/8 apps, dock; option to disable the original home screen. | Yes, reversible |
| **4. Use my own photos** | Replaces the bundled photos with your own. | Yes, reversible |
| **5. Take a TV screenshot** | Captures what the TV is showing. | No |
| **6. Restore everything as before** | Re-enables everything the kit disabled, puts back the original home screen and animations, and uninstalls Zen Home. | Back to original |
| **7. Choose another TV** | Changes the target TV. | No |
| **0. Quit** | Leaves the menu. | No |

**Nothing is ever uninstalled**, except Zen Home if you ask. Apps are only *disabled* and can be turned back on in one click.

**Real example** on a 2019 TCL (Android 9, 2 GB RAM):

| | Before | After |
|---|---|---|
| CPU at idle | 61 % | 12 % |
| Available RAM | 451 MB | 720 MB |
| Home screen | 187 MB (Google TV) | 25 MB (Zen Home) |
| Disabled services (ads, telemetry, bloat) | 0 | 32 |

These figures come from a single TV. Your results will differ.

## Compatibility

| Device | Slimming | Zen Home |
|---|---|---|
| **Android TV / Google TV** sets: TCL, Sony, Philips, Xiaomi, Hisense (Android models), Sharp, Toshiba… | ✅ | ✅ |
| Boxes: Nvidia Shield, Chromecast with Google TV, Xiaomi Mi Box, Google TV Streamer | ✅ | ✅ |
| Android TV / Google TV projectors: XGIMI… | ✅ | ✅ |
| **Amazon Fire TV / Fire Stick** (Fire OS) | ✅ | ❌ Use a dedicated tool ([see below](#fire-tv--fire-stick-changing-the-home-screen)) |
| Fire TV running **Vega OS** (Fire TV Stick 4K Select and models released since late 2025) | ❌ Not Android | ❌ |
| Samsung (Tizen), LG (webOS), Hisense VIDAA, Roku, Apple TV | ❌ Not Android | ❌ |

**Tested for real on:** a TCL BeyondTV (Android 9). Also tested by users: a TCL BeyondTV2 (Android 9) and an XGIMI MoGo 3 Pro projector (Google TV, Android 11). The other devices in this table should work, since they use the same Android commands, but they have not all been tested.

### Fire TV / Fire Stick: changing the home screen

Amazon protects its home screen: without root, it can't be disabled or replaced the way the kit does on other TVs. Use the kit for **slimming** (options 1, 2 and 6), then one of these dedicated tools for the home screen. They redirect the Home button to the launcher of your choice through an accessibility service, without root, on Fire OS 7 and 8:

- **[Projectivy Launcher](https://play.google.com/store/apps/details?id=com.spocky.projengmenu)**: a full launcher, with an "Override current launcher" option in its settings.
- **[FireStick Fixer](https://github.com/Hornet34/firestick-fixer)** (open source) or **[Home on Fire](https://xdaforums.com/t/app-firetv-noroot-home-on-fire-use-any-launcher-as-your-fire-tv-home-home-button-boot-fire-os-8-7.4791567/)**: send the Home button to the launcher of your choice.
- **[Launcher Manager](https://xdaforums.com/t/app-firetv-noroot-launcher-manager-change-launcher-without-root.4176349/)**: same idea, and can also remap the remote's app buttons.

The Amazon home screen stays installed and may show up for a split second. After a Fire OS update, you sometimes need to re-enable the tool. Avoid the "system user" methods found on forums: they can leave the Fire TV stuck at boot.

### Brands covered by the slimming lists

On top of the Google part shared by every Android TV, the kit includes specific lists for each major brand:

| Brand | Disabled by default | Asked first |
|---|---|---|
| **All (Google)** | Reports to Google, Android ad services, legacy home recommendations | Chromecast, Assistant, Ambient mode, recommendations, Play Movies/Music/Games |
| **TCL** (and TCL-built Thomson) | Telemetry, boot ads, promo messages, demo mode | TCL Channel, screen mirroring, Media Center, Alexa, TCL app store |
| **Sony Bravia** | Samba TV (viewing analysis), Sony Select, recommendation bars, demo mode, telemetry | Screen mirroring, AirPlay, Alexa, Sony voice search, BRAVIA CORE |
| **Philips** | TP Vision analytics, "Top Picks" row, app gallery, Inscape | Alexa, DLNA, Play-Fi, Mimi |
| **Xiaomi** | MIUI telemetry, ad rows, ad engine, Alphonso | Xiaomi TV+, Mi Cast, screen mirroring, Mi Music, Alexa |
| **Hisense** (Android) | Demo mode, viewing analysis, telemetry | VIDAA channels, Alexa, RemoteNOW, Miracast |
| **Sharp, Toshiba, Thomson, Philco** (Android) | Demo mode, Anoki, Vestel telemetry, Skyworth recommendations | Free channels, screen mirroring |
| **Nvidia Shield** | Nvidia telemetry and diagnostics | GeForce NOW, GameStream, game overlay |
| **Amazon Fire TV** | Viewing analysis, ad ID, promos, metrics | Alexa, Amazon Photos/Music, games, Amazon Kids, Silk |
| **XGIMI** (projectors) | Bug reports sent to XGIMI | Douban FM (Chinese radio) |

These lists were built in October 2026 from several community sources (Universal Android Debloater, CleanYourTV per-model lists, shield_optimizer, dumbtv, forums). Packages known to break something (HDMI inputs, remote, updates, settings) were deliberately left out.

**The kit only offers what exists on your TV.** A Sony will only see the Google and Sony lines, for example. If a package is missing or the TV refuses to disable it (some are locked, especially on Fire TV), it is simply skipped and the kit carries on.

**You need:** a **Windows 10 or 11**, **macOS** or **Linux** computer on the **same network** as the TV. On Linux, `curl` (or `wget`) and `unzip` must be installed. ADB, Google's official tool to talk to Android, is downloaded automatically on first launch (about 7 MB).

## Before using the kit on your TV

Every manufacturer ships its own apps, with names that differ between brands, models and Android versions. The kit was designed to be careful, but it cannot know every TV on the market.

**You may need to adapt the kit to your TV.** For example:

- add or remove lines in `toolkit/lists/ads-telemetry.txt` and `toolkit/lists/optional.txt`;
- add your brand's "TV inputs" app to the Zen Home code if it isn't recognised;
- tweak a command if your Android version behaves differently.

**Have the kit reviewed before using it.** If you're not comfortable with code, open the kit folder in a coding assistant such as **[Claude Code](https://claude.com/claude-code)** and ask, for example:

> "Review this kit before I use it on my TV [brand and model, Android version]. Check that the package lists and commands suit my TV, flag anything that could cause problems and suggest the changes needed."

You can give it the `backups/<serial-number>/backup_…/packages_all.txt` file created by option 1 (which changes nothing). That way it knows the exact list of apps on your TV.

**In any case, run option 1 first.** Read what option 2 offers to disable before confirming, and answer "no" to anything you don't understand.

## Prepare the TV (5 minutes)

### 1. Enable developer mode

1. Open **Settings → System → About** (or **Device Preferences → About**).
2. Scroll to **Build** (or **Android TV OS build**) and **press it 7 times** with the remote's OK button.
3. The message "You are now a developer" appears.

### 2. Enable debugging

1. Open **Settings → System → Developer options**.
2. Turn on **USB debugging**. If they exist, also turn on **Network ADB debugging** or **Wireless debugging**.

### 3. Note the TV's IP address

In **Settings → Network & Internet → (your Wi-Fi)**, or **About → Status**, note the address like `192.168.1.50`.

> [!TIP]
> Reserve this IP address for the TV in your router ("static DHCP lease") so it never changes.

## How to use it

1. Double-click **`install/windows/start.bat`** (Windows) or **`install/macos/start.command`** (macOS). On Linux, open a terminal in the kit folder and type `./install/linux/start.sh`.
2. Pick a menu option. The first time, the kit asks for the TV's IP address.
3. **Look at the TV**: an "Allow USB debugging?" prompt appears. Tick **"Always allow from this computer"**, then **OK**.
4. The kit shows the brand and model it found. Check it's your TV before confirming.

**Recommended order: 1, then 2, then 3.** The kit makes an automatic backup before the first change anyway.

The kit speaks French if the system (Windows, macOS or Linux) is in French, otherwise English.

The Windows (`toolkit/unbloat.ps1`) and macOS/Linux (`toolkit/unbloat.sh`) versions do exactly the same thing and share the same lists and the same `backups/` folder: you can start on one computer and restore from another.

### Without downloading the repository: one command

All you need is the TV's IP address. The command downloads the kit, **verifies its signature**, then runs it. Nothing else is installed on your computer.

Linux and macOS:

```bash
curl --proto '=https' --tlsv1.2 -fsSL https://github.com/Jokod/ZenHome/releases/latest/download/install.sh | bash -s -- 192.168.1.50
```

Windows (PowerShell):

```powershell
& ([scriptblock]::Create((irm https://github.com/Jokod/ZenHome/releases/latest/download/install.ps1))) 192.168.1.50
```

An address alone installs Zen Home. For another action, add a command: `restore 192.168.1.50`, `status 192.168.1.50`, `safe-mode on 192.168.1.50`, `slim`, `backup`, `photos`…; `--help` lists them and `--yes` skips every question. What the signature does and does not protect, how to verify by hand and how a release is published are in [docs/remote-install.md](docs/remote-install.md).

## Customising Zen Home

| What | How |
|---|---|
| **Title** ("Living room", "Emma's room"…) | Menu option 3. Type your title, leave it empty to show the TV's name (the one in the Android settings), or type `-` to show nothing. |
| **Layout** | Option 3: **4 apps** (large tiles), **6 apps** in one row, or **8 apps** in two rows. |
| **Dock apps** | Option 3: the kit lists the streaming apps it found; pick the numbers in the order you want. Without a choice, Zen Home automatically picks the first ones among Netflix, YouTube, Prime Video, Disney+, myCANAL, Max, Apple TV… |
| **Your photos** | Copy your `.jpg`, `.png` or `.webp` files (landscape, ideally 1920×1080) into the **`photos`** folder, then run option 4. To go back to the bundled photos, empty the folder and run option 4 again. |
| **Rotation speed** | Option 4: number of seconds between photos (60 by default). |
| **Web panel** | On the same Wi‑Fi, open `http://TV_IP:8080` (URL + PIN at the bottom left of Zen Home). Title, dock, wallpapers, remote, apps, MQTT, restore. |
| **Home Assistant** | MQTT + auto discovery (web panel MQTT tab) — [`docs/mqtt.md`](docs/mqtt.md). REST fallback: [`docs/home-assistant.yaml`](docs/home-assistant.yaml). |
| **Build and tests** | `make build` (or `make tools` then `make build`). Web panel is Vite-based: sources in `app/web/`, output `app/src/main/assets/web/` (`make web` / `make web-dev` with `ZEN_TV=http://IP:8080`). Tests: `make test` (Java, 100 % required) and `make test-web` (JS, 100 % required). Before shipping an APK: `make release-check`. Architecture and conventions: [`docs/architecture.md`](docs/architecture.md). |
| **What gets disabled** | Edit `toolkit/lists/ads-telemetry.txt` (disabled after a single confirmation) and `toolkit/lists/optional.txt` (the kit asks for each line). One line = `package.name | French description | English description`. To group several packages of one feature under a single question: `package1,package2 | ... | ...`. |

### Local web panel (port 8080)

Once Zen Home is the home screen, a small HTTP server runs **on the local network only**:

1. Read the address and **4-digit PIN** at the bottom left of the TV.
2. From a PC or phone on the same Wi‑Fi: `http://192.168.x.x:8080`
3. Enter the PIN. You can change the title, layout, dock, import/delete wallpapers, use a remote pad (arrows, volume, Home…), launch an app, **install or update an APK**, or open HDMI inputs / settings.

The PIN is never exposed without authentication. Clients outside private IP ranges are rejected, and wrong PINs are rate-limited (12 failures per minute per address, 60 per 10 minutes overall, then HTTP 429). The panel is bilingual and follows the browser language (French or English).

In the panel: **Apps** tab to upload an `.apk` or `.apkm` file (APKMirror bundle; max 300 MB; the TV needs twice the file size plus 64 MB free) — a confirmation then appears **on the TV** (remote). On some TVs, allow Zen Home to install unknown apps in settings. APK upload requires the PIN header (not cookie alone), LAN-only access, a rate limit (3 uploads / 15 min), and file validation before install. Wallpapers uploaded from the panel are limited to 8 MB each (`.jpg`, `.png` or `.webp`).

**Updates.** Google has no official API to tell whether an app has a newer version; only the TV's Play Store (already signed in) knows. The **Apps** tab therefore shows each app's installed version and opens the TV's Play Store page for it in one tap (store button), or the Play Store itself, which does the update. No Google credentials ever go through Zen Home.

**Remote keyboard.** In the **Remote** tab, type on your phone or PC and the text is written into the text field selected on the TV. It uses a Zen Home accessibility service ("Zen Home: remote keyboard"), which the kit offers to enable at install (default: no) or which you enable in Settings → Accessibility. It listens to no events, reads a field only when the panel asks (LAN + PIN), never shows the content of a password field, and sends nothing to the Internet. To turn it off, disable it in the accessibility settings. "Send + Enter" submits the field only on Android 11 and later.

In the panel: **System** tab to save/restore a checkpoint or the initial state; **MQTT** tab for Home Assistant (auto discovery). See [`docs/mqtt.md`](docs/mqtt.md).

With the remote, in Zen Home:

- **Arrows and OK** to open an app.
- **All apps** to see every installed app.
- **TV inputs** for channels and HDMI ports, if the brand is recognised.

### Edit the home screen right on the TV

No PC needed to change the dock. On a dock app, **long-press OK** (or press the remote's **Menu** key):

| Action | What it does |
|---|---|
| **Move** | The app gets a blue outline: move it with the arrows, then press **OK** to confirm. |
| **Replace with another app** | Opens your app list: the one you pick takes its place. |
| **Remove from dock** | Takes the app off the dock (it stays installed). |
| **Add an app** | When there's room left. The dock's **+** tile does the same. |
| **Layout** | Switches to the 4, 6 or 8 app layout. |
| **Change the title** | Your own text, empty for the TV's name, or "No title". |

In **All apps**, long-pressing an app also lets you **add it to the dock**.

These settings are saved on the TV. In option 3, choose **update the APK only** so they are not overwritten; the wizard (choice 2) rewrites title / dock / layout.

## Safety and undo

- **Identity lock.** The kit records your TV's serial number. Before every action, it checks that the device at that address is the same one. Another TV, a box or a Fire Stick that gets that IP will never be modified.
- **Protected apps.** Play Store, Google services, settings, keyboard, WebView… are never disabled, even if added to a list.
- **Option 2 never turns off the current home screen.** Only option 3 can disable it, once Zen Home is installed.
- **Backups and screenshots.** Everything is stored in `backups/<TV-serial-number>/`, with a log of each session.
- **Undo:** option 6. If the PC isn't available anymore, on the TV: **Settings → Apps → See all apps → Show system apps →** pick the app → **Enable**.
- **The permanent notification shows the panel address and the PIN.** This is deliberate: the PIN is also on the TV screen. You can regenerate it from the panel.
- **TV system updates** stay enabled. After a big update, some apps may be re-enabled: just run option 2 again. This happens often on Fire TV.
- **Philips:** wait about ten seconds after slimming before turning the TV off, so it can save the changes. The kit already waits a bit, but don't unplug the TV right away.

As a last resort, a factory reset always brings the TV back to new. It also erases your accounts and apps.

## Troubleshooting

| Problem | Fix |
|---|---|
| "Could not connect" | Make sure the TV is on (not in standby), on the same network as the PC, and that **USB debugging** is enabled. Double-check the IP address. |
| No "Allow debugging" prompt | Turn USB debugging off and on again, then restart the kit. Some TVs also need **Network ADB debugging**. |
| Android 11 or newer TV with a "Wireless debugging" screen | Choose "Pair with code" on the TV. When the kit offers it, answer **yes** and type the IP:port and code shown. |
| Long-pressing OK does nothing | Hold OK for at least half a second: Zen Home also recognises remotes that send a long press as a burst of short presses (Sony, for example). Otherwise, use the **Menu** (or ☰) key on the app. |
| The Home button doesn't show Zen Home | Press Home: if a chooser appears, pick **Zen Home** then **Always**. Otherwise run option 3 again and accept disabling the original home screen. |
| The remote's Source button no longer works | On some TVs (especially Google TV), the original home screen handles this button. Run option 6 to re-enable it, then run option 3 again and answer **no** when the kit offers to disable it. |
| Google TV logo looping after option 3 | A Google fallback screen took the home screen's place. Press Home and pick **Zen Home** then **Always**. Otherwise, run option 6 from the PC, restart the TV, then run option 3 again with the latest version of the kit. |
| The old home screen comes back (Google TV) | On Google TV, the original home screen can re-enable itself a few minutes after option 3, or after an update. Zen Home usually stays the home screen (option 1 reports what was re-enabled). If the old one takes over, run option 3 again. |
| No "TV inputs" tile | The brand isn't recognised: use the remote's Source or Input button, or add your brand to the code (see [Before using the kit](#before-using-the-kit-on-your-tv)). |
| "skipped (cannot be changed on this TV)" is shown | That's normal: the TV protects this package or doesn't have it. Nothing was changed for it. |
| A TV feature stopped working | Run option 6 to restore everything, then run option 2 again and answer "yes" for that feature. |
| Movies still stutter | Switch the TV to **5 GHz** Wi-Fi or an Ethernet cable. Turn off motion smoothing (MEMC, Motion) in the picture settings. If that's not enough, the TV lacks power: an external streaming box will be smoother. |
| Windows blocks `start.bat` | Right-click the file → **Properties** → tick **Unblock**. Or "More info" → **Run anyway**. |
| macOS won't open `start.command` | Right-click (or Ctrl+click) the file → **Open** → **Open**. If "permission denied" shows up, open Terminal in the kit folder and type `bash install/macos/start.command`. |
| Linux: "Permission denied" on `start.sh` | Run `chmod +x install/linux/start.sh` once, or start it with `bash install/linux/start.sh`. |

## Quality and tests

| Check | Command | Gate |
|---|---|---|
| Java app (Robolectric + JaCoCo) | `make test` | 100 % lines and branches on every `tv.zenhome` class |
| Web panel (Vitest) | `make test-web` | 100 % lines, branches, functions and statements |
| Kit command line (fake `adb`) | `make test-cli` | all cases pass |
| One-command installer (local HTTPS server, signed test releases, booby-trapped archives) | `make test-install` | all cases pass |
| Lint (`javac -Xlint:all -Werror`, `bash -n`, shellcheck, PSScriptAnalyzer) | `make lint` | no warning |
| Paths cited in docs, scripts and CI exist | `make check-paths` | no missing path |
| Release gate | `make release-check` | valid signature with the TV's key, higher `versionCode`, unchanged frozen components, web build up to date, all of the above |

The CI workflow ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs these checks on every push and pull request, and also runs the PowerShell installer on Windows PowerShell 5.1 and PowerShell 7. The coverage badge above states the enforced threshold: a build under 100 % fails.

## Folder contents

```
unbloat-android-tv/
├── install/                ← launchers
│   ├── windows/start.bat   ← Windows: double-click here
│   ├── macos/start.command ← macOS: double-click here
│   ├── linux/start.sh      ← Linux: ./install/linux/start.sh
│   └── remote/             ← one-command installers (install.sh, install.ps1)
├── toolkit/
│   ├── unbloat.ps1         ← the program (PowerShell, Windows)
│   ├── unbloat.sh          ← the same program (bash, macOS/Linux)
│   └── lists/              ← what gets disabled (editable)
├── dist/ZenHome.apk        ← the ready-to-install home screen
├── photos/                 ← your photos for Zen Home (option 4)
├── app/                    ← Zen Home source code (Java + web panel)
├── dev/                    ← developer scripts (Linux / macOS): build/, release/, test/, check/
├── docs/                   ← documentation (architecture, one-command install, recovery, MQTT, Home Assistant)
├── backups/                ← created automatically: one backup per TV
├── .local/                 ← created automatically: ADB, this machine's settings
├── README.md
├── CREDITS.md              ← photo authors and licenses
└── LICENSE                 ← MIT license
```

> [!NOTE]
> If you share the kit, don't share `backups/` or `.local/`: they contain information about your TV.

## Contributing

Issues and pull requests are welcome, especially package lists for TV brands and models you have tested.

1. Read [docs/architecture.md](docs/architecture.md) (layout, conventions, how the app is tested and shipped).
2. `make tools test-tools` once, then `make lint test test-web test-cli test-install` before opening a pull request.
3. Keep the frozen names untouched: the components `tv.zenhome.Home`, `WebServerService`, `ApkInstallReceiver`, `TextService`, and the `zenhome_*` settings keys.
4. Documentation and code comments are in English. The bilingual runtime UI lives in `app/src/main/res/values-fr/`, the `T "fr" "en"` pairs of the kit scripts and `app/web/src/i18n.js`.

## Disclaimer

This kit is a personal project, shared for free **as is, without any warranty**. By using it, you accept that:

- **I am not responsible** for any problem, failure, data loss, malfunction or voided warranty that its use may cause, directly or indirectly;
- you use it **at your own risk**, on a device that you own;
- it is up to you to check that the kit suits your TV before using it, and to adapt it if needed (see [Before using the kit on your TV](#before-using-the-kit-on-your-tv)).

The kit is not affiliated with or endorsed by Google, TCL, Sony, Philips, Xiaomi, Amazon or any other manufacturer. Brand names mentioned belong to their owners.

## Credits and license

- **Photos:** 19 Wikimedia Commons "Featured pictures", CC BY-SA licensed. Authors and links are in [CREDITS.md](CREDITS.md).
- **Slimming lists:** built from [Universal Android Debloater NG](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation), [CleanYourTV](https://github.com/Gathin23/cleanyourtv), [shield_optimizer](https://github.com/bryanroscoe/shield_optimizer), [dumbtv](https://github.com/humblemuzzu/dumbtv) and community guides. Thanks to their authors.
- **Font:** Poppins, SIL Open Font License.
- **Icons (web panel):** Font Awesome Free, fonts under SIL OFL 1.1, icons under CC BY 4.0.
- **ADB:** Google's Android SDK Platform-Tools, downloaded from the official site on first launch.
- **Kit and Zen Home code:** MIT license, see [LICENSE](LICENSE). You can use, modify and share it freely.
