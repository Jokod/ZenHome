#!/bin/bash
# Rebuild an old version as a NEW version installable over the current one.
#   bash dev/release/rollback.sh <tag-or-commit> [versionCode-installed-on-the-TV]    (or: make rollback TAG=v2.7)
#
# Android refuses going back to a lower versionCode: the tag's code is rebuilt with
# versionCode = max(current, installed) + 1, signed with the same key (.local/key.jks).
# Output: .local/rollback/ZenHome-<tag>-vc<N>.apk  ->  adb install -r <this file>
set -eu
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
REF="${1:-}"
INSTALLED="${2:-0}"
[ -n "$REF" ] || { echo "Usage: bash dev/release/rollback.sh <tag-or-commit> [installed versionCode]" >&2; exit 2; }
git rev-parse --verify --quiet "$REF^{commit}" >/dev/null || { echo "Unknown git reference: $REF" >&2; exit 2; }
[ -f "$ROOT/.local/key.jks" ] || { echo "ERROR: .local/key.jks not found: without the original key, the TV will refuse the APK." >&2; exit 1; }

cur_vc="$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' "$ROOT/app/src/main/AndroidManifest.xml" | head -n 1)"
NEW_VC=$(( $( [ "$cur_vc" -gt "$INSTALLED" ] && echo "$cur_vc" || echo "$INSTALLED" ) + 1 ))

TMP="$(mktemp -d "${TMPDIR:-/tmp}/zen-rollback.XXXXXX")"
cleanup() { cd "$ROOT"; git worktree remove --force "$TMP/src" >/dev/null 2>&1 || true; rm -rf "$TMP"; }
trap cleanup EXIT
git worktree add --detach "$TMP/src" "$REF" >/dev/null
cd "$TMP/src"

if [ -f dev/build/build-apk.sh ] || [ -f dev/build-apk.sh ]; then   # current layout, or the flat one (old refs only: future-path check marker)
    MAN="app/src/main/AndroidManifest.xml"; WEB="app/web"; OUT="dist/ZenHome.apk"
    mkdir -p .local && cp "$ROOT/.local/key.jks" .local/key.jks && ln -s "$ROOT/.local/build-tools" .local/build-tools
    BUILD="dev/build/build-apk.sh"; [ -f "$BUILD" ] || BUILD="dev/build-apk.sh"   # future-path (old refs only)
else                                        # pre-refactor layout (remove this branch once no ref predates the new layout)
    MAN="ecran-accueil/source/AndroidManifest.xml"; WEB="ecran-accueil/source/web"; OUT="ecran-accueil/ZenHome.apk"
    cp "$ROOT/.local/key.jks" ecran-accueil/source/key.jks && ln -s "$ROOT/.local/build-tools" .build-tools
    BUILD="ecran-accueil/source/build.sh"
fi
[ -d "$ROOT/app/web/node_modules" ] && ln -s "$ROOT/app/web/node_modules" "$WEB/node_modules"
sed -i.bak -e "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$NEW_VC\"/" \
    -e "s/android:versionName=\"\([^\"]*\)\"/android:versionName=\"\1-rollback$NEW_VC\"/" "$MAN"
rm -f "$MAN.bak"
bash "$BUILD" >/dev/null
mkdir -p "$ROOT/.local/rollback"
DEST="$ROOT/.local/rollback/ZenHome-$(printf '%s' "$REF" | tr '/' '_')-vc$NEW_VC.apk"
cp "$OUT" "$DEST"
echo "OK : $DEST"
echo "  versionCode $NEW_VC (code of $REF)"
echo "  Install: adb connect <ip-tv>:5555 && adb install -r \"$DEST\""
