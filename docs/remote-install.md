# One-command install

This page describes the install that does not require downloading the repository: one command downloads the kit, checks that it really comes from its author, then runs it. It also explains how a release is published and what the verification does and does not protect.

## Use

Replace `192.168.1.50` with the TV's IP address (Settings > Network). Network ADB debugging must be enabled on the TV (see the README).

**Linux and macOS**

```bash
curl --proto '=https' --tlsv1.2 -fsSL https://github.com/Jokod/ZenHome/releases/latest/download/install.sh | bash -s -- 192.168.1.50
```

**Windows** (PowerShell)

```powershell
& ([scriptblock]::Create((irm https://github.com/Jokod/ZenHome/releases/latest/download/install.ps1))) 192.168.1.50
```

An address alone installs or updates Zen Home. For another action, put the command before the address, for example `restore 192.168.1.50` or `status 192.168.1.50`. The full list is shown by `--help`:

| Command | Effect |
|---|---|
| `install` | installs or updates Zen Home (wizard) |
| `update` | updates the APK only, settings kept |
| `backup` | diagnosis and backup, changes nothing |
| `slim` | slims the TV down: ads, telemetry, useless apps (reversible) |
| `photos` | sends the photos from the `photos/` folder |
| `screenshot` | takes a screenshot of the TV |
| `restore` | puts everything back as before |
| `safe-mode on\|off\|status` | forces, lifts or shows Zen Home's safe mode |
| `status` | state of the TV and of Zen Home, changes nothing |
| `pair IP:PORT CODE` | pairing for Android 11 and later (Wireless debugging) |
| `version`, `help` | kit version, help |

Options: `-y` / `--yes` (ask nothing, use the default answers), `--lang fr|en`, `--allow-public-ip`, `-h` / `--help`. Without an address, the last TV chosen is reused. Without `--yes`, questions are asked on the terminal, even when the command arrives through a pipe.

The address must be a local-network IPv4 (10.x, 172.16 to 31.x, 192.168.x, 169.254.x, 127.x). A public address is refused: a TV is always at home, and a typo must not target a stranger's device. `--allow-public-ip` lifts this limit.

To pin a version, replace `latest/download` with `download/v2.7` in the address.

### Where the files go

The verified kit is kept in its own folder, mixed with none of your data:

| | Linux and macOS | Windows |
|---|---|---|
| Downloaded kits | `~/.zenhome/kits/<version>/` | `%LOCALAPPDATA%\ZenHome\kits\<version>\` |
| Your data (backups, photos, adb, chosen TV) | `~/.zenhome/{backups,photos,.local}/` | `%LOCALAPPDATA%\ZenHome\{backups,photos,.local}\` |

`ZEN_DATA` changes the base folder. To remove everything, delete that folder: the kit installs nothing else on the computer.

## What is verified

1. `manifest.txt` gives the version, the repository, the tag, the size and the SHA-256 of the kit. It is signed offline with an ECDSA P-256 key whose public part is written into the installer.
2. The installer verifies the signature (with `openssl` on Linux and macOS, with .NET on Windows: nothing to install). If it is wrong, it stops before any other download.
3. The kit is downloaded, then its size and SHA-256 are compared with those of the signed manifest.
4. The list of files in the archive is checked before extraction: only files and folders under `zenhome-kit-<version>/`, no absolute path, no `..`, no link, at most 500 entries.
5. The manifest must match the installer (same version, same repository, same tag). A `versionCode` older than the one already used is refused (`ZEN_ALLOW_DOWNGRADE=1` to force).
6. Only after all of this, `toolkit/unbloat.sh` (or `unbloat.ps1`) is run.

Downloads use HTTPS only, with bounded size and duration. The installer is written as a function called on the last line: if the download is cut short, nothing runs.

The APK is inside the kit, so it is covered by the signed SHA-256. It is also signed with the app key, which the TV verifies on every update. `adb` (platform-tools) is downloaded from Google at a specific version, with a verified SHA-256 (`toolkit/adb-pins.txt`).

### What this does not protect

- **The first link.** `curl | bash` runs the installer before it can be verified: that first file is protected only by HTTPS and by the author's GitHub account. The public key it contains is therefore the one to cross-check. To avoid trusting that first link, download and verify the installer by hand (below), then run it.
- **A stolen signing key.** It is encrypted with a passphrase and kept outside the repository and the CI, but anyone who holds it can sign. See "If the key leaks or is lost".
- **An already compromised computer**, and a TV that is not yours.

### Verify the installer by hand

Download `install.sh`, `install.sh.sig` and the public key (`install/remote/release-key.pem` in the repository), then:

```bash
openssl dgst -sha256 -verify release-key.pem -signature install.sh.sig install.sh
```

The expected answer is `Verified OK`. Also compare the key's fingerprint with the one in this document:

```bash
openssl pkey -pubin -in release-key.pem -outform DER | openssl dgst -sha256
```

SHA-256 fingerprint of the public signing key: `81fcada19f3ed5ca1226779c06408dbd8f8e5b1b8dd7f97b4d9f932284d6627e`

Then run `bash install.sh 192.168.1.50`. On Windows, verify `install.ps1` the same way with `openssl` (Git for Windows ships one) or compare its SHA-256 (`Get-FileHash`) with the one announced in the release.

## Publish a release

Prerequisite, once: `make release-keygen` creates the key (private in `~/.zenhome-release/`, outside the repository, encrypted with a passphrase; public in `install/remote/release-key.pem`). **Back up the private key offline.** Put the GitHub account and repository in `install/remote/repo.txt` and the key fingerprint in this document, then commit.

For each version:

1. Raise `android:versionCode` (and `versionName` if needed) in the manifest, then run `make release-check`.
2. `make release-package`: builds and signs `dist/release/` (asks for the passphrase).
3. Commit, tag `vX.Y`, push it.
4. Create the GitHub release for the tag and attach **all** the files of `dist/release/`:

   ```bash
   gh release create vX.Y dist/release/* --title "Zen Home X.Y" --notes "..."
   ```

The archives are reproducible: rebuilt from the same version of the code, they have the same bytes.

## If the key leaks or is lost

- **Lost**: no release can be signed with that key anymore. Create another one (delete the old public key, run `make release-keygen`), update the fingerprint in this document and in the README, and publish a release. Old installers, which contain the old key, keep verifying old releases but will refuse the new ones: announce the change.
- **Stolen**: same procedure, and also remove the releases signed with that key and tell users not to use the installers published before the change.

## Tests

`make test-cli` (the kit's command line with a fake adb) and `make test-install` (the bash installer end to end: throwaway key, local HTTPS server, tampered manifest, tampered kit, wrong key, downgrade, signed booby-trapped archives, interrupted download). Both are part of `make release-check` and of the CI.

The PowerShell installer (`install.ps1`) is tested by the CI on a Windows runner, under Windows PowerShell 5.1 and PowerShell 7: `dev/test/make-test-release-set.sh` builds test releases on Linux (throwaway keys, booby-trapped zip archives), then `dev/test/test-install.ps1` serves them over local HTTPS and checks the same refusals as `make test-install`. The `unbloat.ps1` command line has no automated test: try it on a Windows machine before publishing.
