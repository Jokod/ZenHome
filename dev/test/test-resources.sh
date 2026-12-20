#!/bin/bash
# Prepare the Android resources (values / values-fr strings, manifest) for Robolectric in app/out/test-res:
# an aapt-compiled archive plus the file telling Robolectric where to find it. Called by dev/test/test.sh.
set -eu
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
. "$ROOT/dev/build/env.sh"
SDK="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
[ -f "$SDK" ] || SDK="$BT_PORTABLE/android-6.0/android.jar"
[ -f "$SDK" ] || { echo "android.jar not found (make tools)" >&2; exit 1; }
OUT="$ROOT/app/out/test-res"
rm -rf "$OUT"
mkdir -p "$OUT/com/android/tools"
aapt package -f -M "$ROOT/app/src/main/AndroidManifest.xml" -S "$ROOT/app/src/main/res" -A "$ROOT/app/src/main/assets" -I "$SDK" -F "$OUT/resources.ap_"
cat > "$OUT/com/android/tools/test_config.properties" <<PROPS
android_merged_manifest=$ROOT/app/src/main/AndroidManifest.xml
android_merged_resources=$ROOT/app/src/main/res
android_merged_assets=$ROOT/app/src/main/assets
android_custom_package=tv.zenhome
android_resource_apk=$OUT/resources.ap_
PROPS
