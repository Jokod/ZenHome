#!/bin/bash
# Build TEST releases (throwaway keys) to test the PowerShell installer on Windows.
#   bash dev/test/make-test-release-set.sh DIRECTORY
# DIRECTORY receives:
#   good/            valid release, signed by the test key
#   other/           release signed by ANOTHER key (installer and manifest bound to that other key)
#   evil-<kind>/     valid installer + booby-trapped but correctly signed zip archive
#   tls.crt tls.key  test HTTPS certificate (127.0.0.1); VERSION
# Nothing here is a real key: never publish these files as a release.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
OUT="${1:?usage: make-test-release-set.sh DIRECTORY}"
mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
W="$(mktemp -d)"; trap 'rm -rf "$W"' EXIT

gen_key() { openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$1" 2>/dev/null; openssl pkey -in "$1" -pubout -out "$2"; }
gen_key "$W/key.pem" "$W/pub.pem"
gen_key "$W/other.pem" "$W/other-pub.pem"
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout "$OUT/tls.key" -out "$OUT/tls.crt" \
    -subj "/CN=zenhome-test" -addext "subjectAltName=IP:127.0.0.1" -days 2 2>/dev/null

build() { ZEN_SIGNING_KEY="$2" ZEN_RELEASE_PUB="$3" ZEN_REPO="test/repo" ZEN_RELEASE_OUT="$1" bash "$ROOT/dev/release/package-release.sh" >/dev/null; }
build "$OUT/good" "$W/key.pem" "$W/pub.pem"
build "$OUT/other" "$W/other.pem" "$W/other-pub.pem"
VERSION="$(sed -n 's/^ZEN_VERSION="\(.*\)"/\1/p' "$OUT/good/install.sh")"
printf '%s\n' "$VERSION" > "$OUT/VERSION"

for kind in traversal absolute backslash colon outside; do
    D="$OUT/evil-$kind"; rm -rf "$D"; mkdir -p "$D"
    cp "$OUT/good"/install.* "$D/"
    python3 -I - "$D" "$VERSION" "$kind" <<'PY'
import sys, zipfile
out, v, kind = sys.argv[1:4]
with zipfile.ZipFile(f"{out}/zenhome-kit-{v}.zip", "w") as z:
    z.writestr(f"zenhome-kit-{v}/toolkit/unbloat.ps1", "New-Item -ItemType File -Force $env:ZEN_RAN | Out-Null\n")
    name = {"traversal": "../evil.txt", "absolute": "/evil.txt", "backslash": f"zenhome-kit-{v}/..\\evil.txt",
            "colon": f"zenhome-kit-{v}/C:evil.txt", "outside": "other-dir/file"}[kind]
    z.writestr(name, "x")
PY
    f="zenhome-kit-$VERSION.zip"
    {
        echo "zenhome-release 1"; echo "version $VERSION"; echo "versioncode 20"; echo "repo test/repo"; echo "tag v$VERSION"
        echo "file $f $(wc -c < "$D/$f" | tr -d ' ') $(openssl dgst -sha256 "$D/$f" | sed 's/^.*= //')"
    } > "$D/manifest.txt"
    openssl dgst -sha256 -sign "$W/key.pem" -out "$D/manifest.txt.sig" "$D/manifest.txt"
    python3 -I - "$D/manifest.txt.sig" "$D/manifest.txt.sig.raw" <<'PY'
import sys
d = open(sys.argv[1], "rb").read()
i = 2 if d[1] < 0x80 else 2 + (d[1] & 0x7f)
def num(i):
    n = d[i + 1]; return d[i + 2:i + 2 + n].lstrip(b"\x00").rjust(32, b"\x00"), i + 2 + n
r, i = num(i); s, i = num(i)
open(sys.argv[2], "wb").write(r + s)
PY
done
echo "Test set ready: $OUT (version $VERSION)"
