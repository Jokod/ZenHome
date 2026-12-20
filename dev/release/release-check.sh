#!/bin/bash
# Gate before shipping an APK to the TV. Exits non-zero at the slightest doubt.
#   bash dev/release/release-check.sh            (or: make release-check)
#
# Checks:
#   1. full build (web + signed APK)
#   2. valid signature AND same key as the TV's (fingerprint in app/key.sha256)
#   3. versionCode strictly greater than the previous version's (last tag, otherwise HEAD)
#   4. manifest components / permissions identical to the previous version
#      (ALLOW_MANIFEST_CHANGES=1 to accept an intended change)
#   5. committed web build identical to the one built from the sources
#   6. lint, JS tests, Java tests and coverage, when the test tooling is installed (make test-tools)
set -u
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT" || exit 1
. "$ROOT/dev/build/env.sh"
APK="$ROOT/dist/ZenHome.apk"
MANIFEST="app/src/main/AndroidManifest.xml"
FAIL=0
ok()   { printf '  \033[32m✔\033[0m %s\n' "$1"; }
bad()  { printf '  \033[31m✖\033[0m %s\n' "$1"; FAIL=1; }
warn() { printf '  \033[33m!\033[0m %s\n' "$1"; }

vcode() { sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' | head -n 1; }

prev_apk_tmp=""
BUILD_LOG="$(mktemp)"
trap 'rm -f "$BUILD_LOG" "$prev_apk_tmp"' EXIT

# --- previous version: last tag, otherwise HEAD
PREV="$(git describe --tags --abbrev=0 2>/dev/null || echo HEAD)"
# The ecran-accueil/... paths are the pre-refactor layout, still what HEAD contains until the new layout is committed.
# Remove these fallbacks after the first commit of the new layout.
prev_manifest="$(git show "$PREV:$MANIFEST" 2>/dev/null || git show "$PREV:ecran-accueil/source/AndroidManifest.xml" 2>/dev/null || true)"
for path in dist/ZenHome.apk ecran-accueil/ZenHome.apk; do
    if git cat-file -e "$PREV:$path" 2>/dev/null; then
        prev_apk_tmp="$(mktemp)"; git show "$PREV:$path" > "$prev_apk_tmp"; break
    fi
done
echo "Reference previous version: $PREV"

# --- 5 (before the build): fingerprint of the committed web build
web_hash() { (cd app/src/main/assets/web 2>/dev/null && find . -type f -print0 | sort -z | xargs -0 sha256sum | sha256sum) || echo none; }
WEB_BEFORE="$(web_hash)"

echo "1. Build"
if bash dev/build/build-apk.sh > "$BUILD_LOG" 2>&1; then ok "build OK"; else bad "build failed (last lines below)"; tail -15 "$BUILD_LOG"; fi

echo "2. Signature"
if apksigner verify "$APK" >/dev/null 2>&1; then ok "valid signature"; else bad "invalid signature"; fi
got="$(apksigner verify --print-certs "$APK" 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: \([0-9a-f]*\).*/\1/p' | head -n 1)"
want="$(tr -d '[:space:]' < app/key.sha256)"
if [ -n "$got" ] && [ "$got" = "$want" ]; then ok "same key as the TV ($got)"
else bad "DIFFERENT FINGERPRINT: APK=$got expected=$want. The TV would refuse the update. Do not ship this APK."; fi

echo "3. versionCode"
new_vc="$(vcode < "$MANIFEST")"
old_vc="$(printf '%s' "$prev_manifest" | vcode)"
if [ -z "$new_vc" ]; then bad "versionCode not found in $MANIFEST"
elif [ -z "$old_vc" ]; then warn "no readable previous version: check skipped (new=$new_vc)"
elif [ "$new_vc" -gt "$old_vc" ]; then ok "versionCode $new_vc > $old_vc"
else bad "versionCode $new_vc <= $old_vc: the TV would refuse the install (no downgrade possible). Increase it."; fi
badge="$(aapt dump badging "$APK" 2>/dev/null | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" | head -n 1)"
[ "$badge" = "$new_vc" ] && ok "the APK has versionCode $badge" || bad "the APK has versionCode '$badge', the manifest says '$new_vc'"

echo "4. Manifest (components and permissions)"
summ() { aapt dump xmltree "$1" AndroidManifest.xml 2>/dev/null | grep -E 'E: (activity|service|receiver|provider|uses-permission|uses-sdk|uses-feature|intent-filter|action|category)|A: android:(name|exported|permission|minSdkVersion|targetSdkVersion)' | sed -e 's/^ *//' -e 's/(0x[0-9a-f]*)//' -e 's/ (Raw:.*//' -e 's/ (line=[0-9]*)//' ; }
if [ -n "$prev_apk_tmp" ]; then
    d="$(diff <(summ "$prev_apk_tmp") <(summ "$APK") || true)"
    if [ -z "$d" ]; then ok "manifest identical to $PREV"
    elif [ "${ALLOW_MANIFEST_CHANGES:-0}" = 1 ]; then warn "manifest changed (allowed by ALLOW_MANIFEST_CHANGES=1):"; printf '%s\n' "$d" | sed 's/^/      /'
    else bad "manifest changed since $PREV (ALLOW_MANIFEST_CHANGES=1 if intended):"; printf '%s\n' "$d" | sed 's/^/      /'; fi
else warn "previous APK not found: manifest check skipped"; fi
for c in tv.zenhome.Home tv.zenhome.WebServerService tv.zenhome.ApkInstallReceiver tv.zenhome.TextService; do
    aapt dump xmltree "$APK" AndroidManifest.xml 2>/dev/null | grep -q "$c\|\"\\.${c#tv.zenhome.}\"" && ok "frozen component present: $c" || bad "frozen component MISSING: $c"
done

# The kit refuses TVs that are too old: its threshold must match the manifest's.
MANIFEST_MIN="$(sed -n 's/.*android:minSdkVersion="\([0-9]*\)".*/\1/p' "$ROOT/app/src/main/AndroidManifest.xml" | head -1)"
SH_MIN="$(sed -n 's/^ZEN_MIN_SDK=\([0-9]*\).*/\1/p' "$ROOT/toolkit/unbloat.sh" | head -1)"
PS_MIN="$(sed -n 's/^\$ZenMinSdk *= *\([0-9]*\).*/\1/p' "$ROOT/toolkit/unbloat.ps1" | head -1)"
if [ -n "$MANIFEST_MIN" ] && [ "$MANIFEST_MIN" = "$SH_MIN" ] && [ "$MANIFEST_MIN" = "$PS_MIN" ]; then
    ok "same minimum SDK (manifest, unbloat.sh, unbloat.ps1): $MANIFEST_MIN"
else
    bad "inconsistent minimum SDK: manifest=${MANIFEST_MIN:-?} unbloat.sh=${SH_MIN:-?} unbloat.ps1=${PS_MIN:-?}"
fi

echo "5. Web build"
WEB_AFTER="$(web_hash)"
[ "$WEB_BEFORE" = "$WEB_AFTER" ] && ok "web build up to date" || bad "the committed web build does not match the sources (it was just regenerated: commit it)"

echo "6. Lint and tests"
if bash dev/check/lint.sh >/dev/null 2>&1; then ok "lint OK"; else bad "lint failed (run: make lint)"; fi
if python3 dev/check/check-paths.py >/dev/null 2>&1; then ok "cited paths exist"; else bad "some cited paths do not exist (run: make check-paths)"; fi
if [ -f "$ROOT/install/remote/release-key.pem" ]; then
    fp="$(openssl pkey -pubin -in "$ROOT/install/remote/release-key.pem" -outform DER | openssl dgst -sha256 | sed 's/^.*= //')"
    if grep -q "$fp" "$ROOT/docs/remote-install.md"; then ok "signing key fingerprint present in docs/remote-install.md"; else bad "docs/remote-install.md does not cite the fingerprint $fp of install/remote/release-key.pem"; fi
else
    warn "release signing key missing (make release-keygen): the one-command install cannot be published"
fi
if bash dev/test/test-cli.sh >/dev/null 2>&1; then ok "kit: command line OK"; else bad "command-line tests failed (run: make test-cli)"; fi
if bash dev/test/test-install.sh >/dev/null 2>&1; then ok "installer: signatures and booby-trapped archives OK"; else bad "installer tests failed (run: make test-install)"; fi
if [ -d "$ROOT/app/web/node_modules/vitest" ]; then
    if (cd "$ROOT/app/web" && npm run -s coverage >/dev/null 2>&1); then ok "JS tests and coverage OK"; else bad "JS tests or coverage failed (run: make test-web)"; fi
else
    warn "vitest missing (make test-web installs it): JS tests not run"
fi
if [ -x "$ROOT/dev/test/test.sh" ] && [ -d "$ROOT/.local/test-tools" ]; then
    if bash dev/test/test.sh; then ok "Java tests and coverage OK"; else bad "Java tests or coverage failed"; fi
else
    warn "test tooling missing (make test-tools): Java tests not run"
fi

echo
if [ "$FAIL" = 0 ]; then printf '\033[32mRELEASE OK\033[0m: dist/ZenHome.apk (versionCode %s)\n' "$new_vc"; else printf '\033[31mRELEASE REFUSED\033[0m: do not ship this APK.\n'; fi
exit "$FAIL"
