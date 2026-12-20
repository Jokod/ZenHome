#!/bin/bash
# Build dist/ZenHome.apk without Android Studio (Ubuntu/Debian/WSL):
#   sudo apt install openjdk-17-jdk aapt android-sdk-platform-23 dalvik-exchange apksigner zipalign
#   bash dev/build/build-apk.sh        (or: make build)
# Or with the portable tools downloaded by 'make tools' into .local/build-tools/
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
APP="$ROOT/app"
MAIN="$APP/src/main"
# One build at a time: app/out is wiped at the start.
. "$ROOT/dev/build/lock.sh"
zen_lock build
cd "$APP"
KEYSTORE="$ROOT/.local/key.jks"

# Web panel (Vite -> src/main/assets/web)
WEB_SRC="$APP/web"
if [ -f "$WEB_SRC/package.json" ]; then
  if command -v npm >/dev/null 2>&1; then
    echo "-> Building the web panel (Vite)..."
    if [ ! -d "$WEB_SRC/node_modules/vite" ]; then
      (cd "$WEB_SRC" && npm install --no-fund --no-audit)
    fi
    (cd "$WEB_SRC" && npm run build)
  elif [ ! -f "$MAIN/assets/web/index.html" ]; then
    echo "npm not found and src/main/assets/web/ is missing - install Node.js or commit the web build"
    exit 1
  else
    echo "WARNING: npm not found - reusing the existing src/main/assets/web/"
  fi
fi
. "$ROOT/dev/build/env.sh"
SDK="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
[ -f "$SDK" ] || SDK="$BT_PORTABLE/android-6.0/android.jar"
[ -f "$SDK" ] || { echo "android.jar not found"; exit 1; }

rm -rf out && mkdir -p out/classes
find src/main/java -name '*.java' > out/sources.txt
javac --release 8 -nowarn -cp "$SDK" -d out/classes @out/sources.txt

if command -v dalvik-exchange >/dev/null 2>&1; then
    dalvik-exchange --dex --output=out/classes.dex out/classes
elif command -v d8 >/dev/null 2>&1; then
    (cd out && find classes -name '*.class' -print0 | xargs -0 d8 --min-api 21)
else
    echo "d8 / dalvik-exchange not found"; exit 1
fi

aapt package -f -M src/main/AndroidManifest.xml -S src/main/res -A src/main/assets -I "$SDK" -F out/unsigned.apk
(cd out && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -f 4 out/unsigned.apk out/aligned.apk
if [ ! -f "$KEYSTORE" ]; then
    if [ "${NEW_KEY:-0}" != 1 ]; then
        echo "ERROR: .local/key.jks not found." >&2
        echo "  A TV only accepts an update signed with the SAME key as the installed version." >&2
        echo "  Restore your key.jks backup into .local/key.jks." >&2
        echo "  Only if the key is lost and you accept reinstalling Zen Home (settings lost):" >&2
        echo "    NEW_KEY=1 make build      then see docs/recovery.md" >&2
        exit 1
    fi
    echo "WARNING: NEW_KEY=1 creates a NEW key. TVs where Zen Home is already installed will refuse the update (uninstall required)."
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -storepass changeit -keypass changeit -alias k -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=ZenHome" >/dev/null
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:changeit --out out/ZenHome.apk out/aligned.apk
mkdir -p "$ROOT/dist"
cp -f out/ZenHome.apk "$ROOT/dist/ZenHome.apk"
echo "OK: app/out/ZenHome.apk (copied to dist/ZenHome.apk)"
