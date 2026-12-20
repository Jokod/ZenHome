#!/bin/bash
# Bump versionCode, rebuild the web panel and the APK, then install it on the TV.
#   bash dev/release/deploy.sh 192.168.1.25     (or: make deploy TV=192.168.1.25)
# versionCode = max(manifest, versionCode installed on the TV) + 1: Android refuses any downgrade.
set -eu
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
TV="${1:-}"
ADB="${ADB:-}"
[ -n "$TV" ] || { echo "Usage: make deploy TV=192.168.x.x" >&2; exit 2; }
[ -n "$ADB" ] || { echo "adb not found - run install/linux/start.sh (or install/macos/start.command) once first" >&2; exit 1; }
MAN="$ROOT/app/src/main/AndroidManifest.xml"
DEV="$TV:5555"

"$ADB" connect "$DEV" >/dev/null
cur="$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' "$MAN" | head -n 1)"
tv="$("$ADB" -s "$DEV" shell dumpsys package tv.zenhome 2>/dev/null | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)"
tv="${tv:-0}"
new=$(( (cur > tv ? cur : tv) + 1 ))
echo "-> versionCode: manifest $cur, TV $tv -> $new"
tmp="$(mktemp)"
sed "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$new\"/" "$MAN" > "$tmp"
cat "$tmp" > "$MAN"
rm -f "$tmp"

make -C "$ROOT" web >/dev/null
make -C "$ROOT" build
"$ADB" -s "$DEV" install -r "$ROOT/dist/ZenHome.apk"
echo "Installed (versionCode $new). Panel: http://$TV:8080"
