#!/bin/bash
# Test install/remote/install.sh end to end, with no external network or real key:
# throwaway test key, small local HTTPS server (self-signed certificate), forged releases.
#   bash dev/test/test-install.sh
# Every attack must be refused BEFORE any kit file is executed.
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
W="$(mktemp -d)"
SERVER_PID=""
cleanup() { [ -n "$SERVER_PID" ] && kill "$SERVER_PID" 2>/dev/null; rm -rf "$W"; }
trap cleanup EXIT

PASS=0; FAIL=0
ok()   { PASS=$((PASS + 1)); printf '  ok   %s\n' "$1"; }
bad()  { FAIL=$((FAIL + 1)); printf '  FAIL %s\n' "$1"; [ -n "${2:-}" ] && printf '       %s\n' "$2"; }
expect_ok()   { if [ "$RC" = 0 ] && printf '%s' "$OUT" | grep -q -- "$2"; then ok "$1"; else bad "$1" "rc=$RC output: $(printf '%s' "$OUT" | tail -3 | tr '\n' '|')"; fi; }
expect_fail() { if [ "$RC" != 0 ] && printf '%s' "$OUT" | grep -q -- "$2" && [ ! -e "$W/ran" ]; then ok "$1"; else bad "$1" "rc=$RC output: $(printf '%s' "$OUT" | tail -3 | tr '\n' '|')"; fi; }

# ---- test keys and certificate
gen_key() { openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$1" 2>/dev/null && openssl pkey -in "$1" -pubout -out "$2"; }
gen_key "$W/key.pem" "$W/pub.pem"
gen_key "$W/other.pem" "$W/other-pub.pem"
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout "$W/tls.key" -out "$W/tls.crt" \
    -subj "/CN=localhost" -addext "subjectAltName=IP:127.0.0.1" -days 1 2>/dev/null

# ---- release signed with the real packaging chain
build_release() {   # build_release OUTPUT PRIVATE_KEY PUBLIC_KEY
    ZEN_SIGNING_KEY="$2" ZEN_RELEASE_PUB="$3" ZEN_REPO="test/repo" ZEN_RELEASE_OUT="$1" \
        bash "$ROOT/dev/release/package-release.sh" >"$W/package.log" 2>&1
}
build_release "$W/rel" "$W/key.pem" "$W/pub.pem" || { cat "$W/package.log"; echo "packaging failed"; exit 1; }
VERSION="$(sed -n 's/^ZEN_VERSION="\(.*\)"/\1/p' "$W/rel/install.sh")"

# ---- local HTTPS server serving $W/srv
mkdir -p "$W/srv"
python3 -I "$ROOT/dev/test/test-https-server.py" "$W/srv" "$W/tls.crt" "$W/tls.key" "$W/port" 2>/dev/null &
SERVER_PID=$!
for _ in $(seq 1 50); do [ -s "$W/port" ] && break; sleep 0.1; done
PORT="$(cat "$W/port")"
[ -n "$PORT" ] || { echo "test server missing"; exit 1; }

serve() { rm -rf "$W/srv"; mkdir -p "$W/srv"; cp "$1"/* "$W/srv/"; }
run_installer() {   # run_installer INSTALLER [kit arguments]  -> OUT, RC
    local inst="$1"; shift
    rm -f "$W/ran"
    OUT="$(HOME="$W/home" ZEN_DATA="$W/home/data" ZEN_BASE_URL="https://127.0.0.1:$PORT" CURL_CA_BUNDLE="$W/tls.crt" LANG=en_US.UTF-8 \
           bash "$inst" "$@" </dev/null 2>&1)"
    RC=$?
}
fresh_home() { rm -rf "${W:?}/home"; mkdir -p "$W/home"; }

echo "Bash installer (version $VERSION)"

# 1. nominal path
fresh_home; serve "$W/rel"
run_installer "$W/rel/install.sh" version
expect_ok "valid release: kit verified, installed and launched" "Zen Home kit $VERSION"
[ "$(stat -c %a "$W/home/data" 2>/dev/null || stat -f %Lp "$W/home/data")" = 700 ] && ok "data folder is 0700" || bad "data folder is 0700"
run_installer "$W/rel/install.sh" version
expect_ok "second run: already verified kit reused" "already present and verified"

# 2. tampered manifest
fresh_home; rm -rf "$W/t"; mkdir "$W/t"; cp "$W/rel"/* "$W/t/"
sed -i.bak "s/^versioncode .*/versioncode 1/" "$W/t/manifest.txt"; rm -f "$W/t/manifest.txt.bak"; serve "$W/t"
run_installer "$W/rel/install.sh" version
expect_fail "tampered manifest: signature refused" "INVALID SIGNATURE"

# 3. tampered kit (same size, different bytes)
fresh_home; rm -rf "$W/t"; mkdir "$W/t"; cp "$W/rel"/* "$W/t/"
python3 -I - "$W/t/zenhome-kit-$VERSION.tar.gz" <<'PY'
import sys
p = sys.argv[1]; d = bytearray(open(p, "rb").read()); d[-20] ^= 0xFF; open(p, "wb").write(d)
PY
serve "$W/t"
run_installer "$W/rel/install.sh" version
expect_fail "tampered kit: SHA-256 refused" "SHA-256 mismatch"

# 4. kit larger than the signed size
fresh_home; rm -rf "$W/t"; mkdir "$W/t"; cp "$W/rel"/* "$W/t/"
head -c 2000 /dev/zero >> "$W/t/zenhome-kit-$VERSION.tar.gz"; serve "$W/t"
run_installer "$W/rel/install.sh" version
expect_fail "kit larger than expected: refused" "download the kit\|unexpected kit size"

# 5. installer bound to another key (or manifest signed by another)
fresh_home; rm -rf "$W/t" "$W/rel2"; mkdir "$W/t"
build_release "$W/rel2" "$W/other.pem" "$W/other-pub.pem"
cp "$W/rel2"/* "$W/t/"; cp "$W/rel/manifest.txt.sig" "$W/t/manifest.txt.sig"; serve "$W/t"
run_installer "$W/rel2/install.sh" version
expect_fail "manifest signed by another key: refused" "INVALID SIGNATURE"

# 6. non-HTTPS address
fresh_home; serve "$W/rel"
OUT="$(HOME="$W/home" ZEN_DATA="$W/home/data" ZEN_BASE_URL="http://127.0.0.1:$PORT" LANG=en_US.UTF-8 bash "$W/rel/install.sh" version </dev/null 2>&1)"; RC=$?
expect_fail "http URL refused" "must be https"

# 7. downgrade
fresh_home; serve "$W/rel"
run_installer "$W/rel/install.sh" version
echo 999999 > "$W/home/data/last-versioncode"
run_installer "$W/rel/install.sh" version
expect_fail "older versionCode: refused" "older than"
OUT="$(HOME="$W/home" ZEN_DATA="$W/home/data" ZEN_ALLOW_DOWNGRADE=1 ZEN_BASE_URL="https://127.0.0.1:$PORT" CURL_CA_BUNDLE="$W/tls.crt" LANG=en_US.UTF-8 bash "$W/rel/install.sh" version </dev/null 2>&1)"; RC=$?
expect_ok "ZEN_ALLOW_DOWNGRADE=1 allows it" "Zen Home kit $VERSION"

# 8. booby-trapped but correctly signed archives: the content check must refuse them
evil_release() {   # evil_release NAME  (the Python script builds the booby-trapped archive in $W/evil)
    rm -rf "$W/evil"; mkdir "$W/evil"; cp "$W/rel"/install.* "$W/evil/"
    python3 -I - "$W/evil" "$VERSION" "$1" <<'PY'
import gzip, io, sys, tarfile
out, v, kind = sys.argv[1:4]
buf = io.BytesIO()
with tarfile.open(fileobj=buf, mode="w") as tf:
    def add(name, data=b"x", **kw):
        ti = tarfile.TarInfo(name); ti.size = len(data); ti.mode = 0o755
        for k, val in kw.items(): setattr(ti, k, val)
        tf.addfile(ti, io.BytesIO(data) if ti.isreg() else None)
    add(f"zenhome-kit-{v}/toolkit/unbloat.sh", b"#!/bin/bash\ntouch \"$ZEN_RAN\"\n")
    if kind == "traversal": add("../evil.txt")
    elif kind == "absolute": add("/tmp/evil.txt")
    elif kind == "outside": add("other-dir/file")
    elif kind == "symlink": add(f"zenhome-kit-{v}/link", b"", type=tarfile.SYMTYPE, linkname="/etc/passwd")
    elif kind == "bomb": add(f"zenhome-kit-{v}/big.bin", b"\0" * (210 * 1024 * 1024))
    elif kind == "hardlink": add(f"zenhome-kit-{v}/link", b"", type=tarfile.LNKTYPE, linkname="toolkit/unbloat.sh")
data = gzip.compress(buf.getvalue(), mtime=0)
open(f"{out}/zenhome-kit-{v}.tar.gz", "wb").write(data)
PY
    local f="zenhome-kit-$VERSION.tar.gz"
    {
        echo "zenhome-release 1"; echo "version $VERSION"; echo "versioncode 20"; echo "repo test/repo"; echo "tag v$VERSION"
        echo "file $f $(wc -c < "$W/evil/$f" | tr -d ' ') $(openssl dgst -sha256 "$W/evil/$f" | sed 's/^.*= //')"
        echo "file zenhome-kit-$VERSION.zip 1 $(printf 0%.0s $(seq 1 64))"
    } > "$W/evil/manifest.txt"
    openssl dgst -sha256 -sign "$W/key.pem" -out "$W/evil/manifest.txt.sig" "$W/evil/manifest.txt"
}
for kind in traversal absolute outside symlink hardlink bomb; do
    fresh_home; evil_release "$kind"; serve "$W/evil"
    OUT="$(ZEN_RAN="$W/ran" HOME="$W/home" ZEN_DATA="$W/home/data" ZEN_BASE_URL="https://127.0.0.1:$PORT" CURL_CA_BUNDLE="$W/tls.crt" LANG=en_US.UTF-8 bash "$W/rel/install.sh" version </dev/null 2>&1)"; RC=$?
    expect_fail "signed booby-trapped archive ($kind): refused before execution" "archive refused"
done
[ ! -e "$W/evil.txt" ] && [ ! -e "$W/home/evil.txt" ] && ok "no file written outside the kit" || bad "file written outside the kit"

# 9. truncated download: nothing runs
head -c "$(( $(wc -c < "$W/rel/install.sh") - 40 ))" "$W/rel/install.sh" > "$W/truncated.sh"
fresh_home
OUT="$(ZEN_RAN="$W/ran" HOME="$W/home" bash "$W/truncated.sh" version </dev/null 2>&1)"; RC=$?
[ "$RC" != 0 ] && [ ! -d "$W/home/.zenhome" ] && ok "truncated installer: nothing executed, nothing created" || bad "truncated installer" "rc=$RC"

# 10. installer read from a pipe, like curl | bash
fresh_home; serve "$W/rel"
OUT="$(cat "$W/rel/install.sh" | HOME="$W/home" ZEN_DATA="$W/home/data" ZEN_BASE_URL="https://127.0.0.1:$PORT" CURL_CA_BUNDLE="$W/tls.crt" LANG=en_US.UTF-8 bash -s -- version --yes 2>&1)"; RC=$?
expect_ok "run from a pipe: arguments passed (bash -s --)" "Zen Home kit $VERSION"

# 11. detached installer signatures
for f in install.sh install.ps1; do
    openssl dgst -sha256 -verify "$W/pub.pem" -signature "$W/rel/$f.sig" "$W/rel/$f" >/dev/null 2>&1 && ok "$f.sig verifies $f" || bad "$f.sig"
done
grep -q "__ZEN_" "$W/rel/install.sh" "$W/rel/install.ps1" && bad "markers left in the installers" || ok "no __ZEN_ marker left"
[ "$(wc -c < "$W/rel/manifest.txt.sig.raw" | tr -d ' ')" = 64 ] && ok "64-byte raw signature for .NET" || bad "raw signature"

# 12. reproducible packaging
build_release "$W/rel3" "$W/key.pem" "$W/pub.pem"
cmp -s "$W/rel/zenhome-kit-$VERSION.tar.gz" "$W/rel3/zenhome-kit-$VERSION.tar.gz" && cmp -s "$W/rel/zenhome-kit-$VERSION.zip" "$W/rel3/zenhome-kit-$VERSION.zip" && ok "reproducible archives" || bad "non-reproducible archives"

echo
echo "$PASS passed, $FAIL failed"
[ "$FAIL" = 0 ]
