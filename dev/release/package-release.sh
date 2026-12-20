#!/bin/bash
# Package and SIGN a kit release for the one-command install.
#   ZEN_SIGNING_KEY=~/.zenhome-release/release-signing.key bash dev/release/package-release.sh
# Input : dist/ZenHome.apk (already built by make release-check), toolkit/, install/remote/.
# Output: dist/release/  (attach to the GitHub release, nothing else)
#   install.sh / install.ps1            installers, with the version and public key written in
#   install.sh.sig / install.ps1.sig    detached signatures (manual verification is optional)
#   zenhome-kit-<version>.tar.gz / .zip the kit: toolkit/ + APK + license
#   manifest.txt, manifest.txt.sig, manifest.txt.sig.raw   sizes, SHA-256 and signature (DER for openssl, raw for .NET)
# The private key is only ever read by openssl, which asks for the passphrase.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REMOTE="$ROOT/install/remote"
OUT="${ZEN_RELEASE_OUT:-$ROOT/dist/release}"
KEY="${ZEN_SIGNING_KEY:-$HOME/.zenhome-release/release-signing.key}"
PUB="${ZEN_RELEASE_PUB:-$REMOTE/release-key.pem}"   # ZEN_RELEASE_PUB and ZEN_REPO: tests only
MANIFEST_XML="$ROOT/app/src/main/AndroidManifest.xml"
die() { echo "ERROR: $*" >&2; exit 1; }

[ -f "$KEY" ] || die "signing key not found: $KEY (dev/release/release-keygen.sh creates it)."
case "$KEY" in "$ROOT"/*) die "the private key must not be inside the repo." ;; esac
[ -f "$PUB" ] || die "public key missing: install/remote/release-key.pem"
[ -f "$ROOT/dist/ZenHome.apk" ] || die "dist/ZenHome.apk missing: run make release-check."
REPO="${ZEN_REPO:-$(tr -d '[:space:]' < "$REMOTE/repo.txt")}"
printf '%s' "$REPO" | grep -Eq '^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$' || die "install/remote/repo.txt must contain account/repo."
[ "$REPO" != "OWNER/REPO" ] || die "install/remote/repo.txt still contains OWNER/REPO: put the real GitHub account/repo."

# Passphrase: typed once, passed to openssl through a pipe (never as an argument or exported variable).
PASS=""
if grep -q "ENCRYPTED" "$KEY" && [ -t 0 ]; then read -rs -p "Signing key passphrase: " PASS; echo; fi
osl() { if [ -n "$PASS" ]; then openssl "$1" -passin fd:3 "${@:2}" 3< <(printf '%s' "$PASS"); else openssl "$@"; fi; }

# the private key must match the committed public key
[ "$(osl pkey -in "$KEY" -pubout 2>/dev/null | openssl dgst -sha256)" = "$(openssl dgst -sha256 < "$PUB")" ] \
    || die "the private key does not match install/remote/release-key.pem."

VERSION="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$MANIFEST_XML" | head -1)"
VCODE="$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' "$MANIFEST_XML" | head -1)"
printf '%s' "$VERSION" | grep -Eq '^[0-9]+(\.[0-9]+){1,3}$' || die "unexpected versionName: $VERSION"
[ -n "$VCODE" ] || die "versionCode not found"

# Only the default folder is wiped; any other folder (tests) must be absent or empty.
if [ "$OUT" = "$ROOT/dist/release" ]; then rm -rf "$OUT"
elif [ -e "$OUT" ] && [ -n "$(ls -A "$OUT" 2>/dev/null)" ]; then die "$OUT is not empty: nothing is erased."; fi
mkdir -p "$OUT"
STAGE="$(mktemp -d)"; trap 'rm -rf "$STAGE"' EXIT
PREFIX="zenhome-kit-$VERSION"
mkdir -p "$STAGE/$PREFIX/toolkit/lists" "$STAGE/$PREFIX/dist"
cp "$ROOT/toolkit/unbloat.sh" "$ROOT/toolkit/unbloat.ps1" "$ROOT/toolkit/adb-pins.txt" "$STAGE/$PREFIX/toolkit/"
cp "$ROOT"/toolkit/lists/*.txt "$STAGE/$PREFIX/toolkit/lists/"
cp "$ROOT/dist/ZenHome.apk" "$STAGE/$PREFIX/dist/"
cp "$ROOT/LICENSE" "$STAGE/$PREFIX/"
printf '%s\n' "$VERSION" > "$STAGE/$PREFIX/VERSION"

# reproducible archives: fixed order, dates, owners and permissions
python3 -I - "$STAGE" "$PREFIX" "$OUT" <<'PY'
import gzip, io, os, sys, tarfile, zipfile
stage, prefix, out = sys.argv[1:4]
EPOCH = 315532800  # 1980-01-01, the smallest zip date
files = []
for d, dirs, names in os.walk(os.path.join(stage, prefix)):
    dirs.sort()
    for n in sorted(names):
        p = os.path.join(d, n)
        files.append((os.path.relpath(p, stage).replace(os.sep, "/"), p))
files.sort()
def mode(rel): return 0o755 if rel.endswith(".sh") else 0o644
raw = io.BytesIO()
with tarfile.open(fileobj=raw, mode="w", format=tarfile.PAX_FORMAT) as tf:
    for rel, p in files:
        ti = tarfile.TarInfo(rel); ti.size = os.path.getsize(p); ti.mtime = EPOCH
        ti.mode = mode(rel); ti.uid = ti.gid = 0; ti.uname = ti.gname = ""
        with open(p, "rb") as f: tf.addfile(ti, f)
with open(os.path.join(out, prefix + ".tar.gz"), "wb") as o:
    with gzip.GzipFile(fileobj=o, mode="wb", mtime=0, filename="") as g: g.write(raw.getvalue())
with zipfile.ZipFile(os.path.join(out, prefix + ".zip"), "w", zipfile.ZIP_DEFLATED) as zf:
    for rel, p in files:
        zi = zipfile.ZipInfo(rel, date_time=(1980, 1, 1, 0, 0, 0)); zi.compress_type = zipfile.ZIP_DEFLATED
        zi.external_attr = (mode(rel) | 0o100000) << 16
        with open(p, "rb") as f: zf.writestr(zi, f.read())
PY

# installers: version, repo and public key written into the signed file
python3 -I - "$REMOTE" "$OUT" "$VERSION" "$REPO" "$PUB" <<'PY'
import base64, re, sys
remote, out, version, repo, pub = sys.argv[1:6]
pem = open(pub, encoding="ascii").read().strip()
der = base64.b64decode("".join(pem.splitlines()[1:-1]))
assert len(der) == 91 and der[-65] == 4, "P-256 public key expected"
xy = der[-64:].hex()
required = {"install.sh": ("__ZEN_VERSION__", "__ZEN_REPO__", "__ZEN_PUBKEY_PEM__"),
            "install.ps1": ("__ZEN_VERSION__", "__ZEN_REPO__", "__ZEN_PUBKEY_XY__")}
values = {"__ZEN_VERSION__": version, "__ZEN_REPO__": repo, "__ZEN_PUBKEY_PEM__": pem, "__ZEN_PUBKEY_XY__": xy}
for name, markers in required.items():
    t = open(f"{remote}/{name}", encoding="utf-8").read()
    for k in markers:
        assert t.count(f'"{k}"') + t.count(f"'{k}'") == 1, f"{name}: marker {k} expected exactly once, quoted"
        t = t.replace(k, values[k])
    assert "__ZEN_" not in t, f"{name}: unknown marker"
    if name.endswith(".ps1"):   # Windows PowerShell 5.1 reads a BOM-less file as ANSI and irm decodes as Latin-1: stay ASCII
        assert t.isascii(), f"{name}: non-ASCII characters"
    open(f"{out}/{name}", "w", encoding="utf-8", newline="\n").write(t)
PY

# signed manifest
{
    echo "zenhome-release 1"
    echo "version $VERSION"
    echo "versioncode $VCODE"
    echo "repo $REPO"
    echo "tag v$VERSION"
    for f in "$PREFIX.tar.gz" "$PREFIX.zip"; do
        echo "file $f $(wc -c < "$OUT/$f" | tr -d ' ') $(openssl dgst -sha256 "$OUT/$f" | sed 's/^.*= //')"
    done
} > "$OUT/manifest.txt"

for f in manifest.txt install.sh install.ps1; do
    osl dgst -sha256 -sign "$KEY" -out "$OUT/$f.sig" "$OUT/$f"
    openssl dgst -sha256 -verify "$PUB" -signature "$OUT/$f.sig" "$OUT/$f" >/dev/null || die "invalid signature for $f"
done
# raw signature (r||s, 64 bytes) for .NET Framework, which cannot read DER
python3 -I - "$OUT/manifest.txt.sig" "$OUT/manifest.txt.sig.raw" <<'PY'
import sys
d = open(sys.argv[1], "rb").read()
assert d[0] == 0x30
i = 2 if d[1] < 0x80 else 2 + (d[1] & 0x7f)
def num(i):
    assert d[i] == 0x02
    n = d[i + 1]; v = d[i + 2:i + 2 + n]
    return v.lstrip(b"\x00").rjust(32, b"\x00"), i + 2 + n
r, i = num(i); s, i = num(i)
assert len(r) == 32 and len(s) == 32 and i == len(d)
open(sys.argv[2], "wb").write(r + s)
PY
echo "Release $VERSION (versionCode $VCODE) ready and signed in $OUT:"
ls -l "$OUT"
