#!/bin/bash
# Test the toolkit/unbloat.sh command line with a fake adb (no TV, no network).
#   bash dev/test/test-cli.sh
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT
mkdir -p "$W/bin"
PASS=0; FAIL=0
ok()  { PASS=$((PASS + 1)); printf '  ok   %s\n' "$1"; }
bad() { FAIL=$((FAIL + 1)); printf '  FAIL %s\n' "$1"; [ -n "${2:-}" ] && printf '       %s\n' "$2"; }

# fake adb: logs the calls and answers like a TV (serial number in FAKE_SERIAL)
cat > "$W/bin/adb" <<'EOF'
#!/bin/bash
echo "adb $*" >> "$FAKE_LOG"
[ "$1" = "-s" ] && shift 2
case "$1" in
  connect) echo "connected to $2" ;;
  get-state) echo device ;;
  pair) echo "Successfully paired to $2" ;;
  install) echo Success ;;
  shell)
    case "$2" in
      "getprop ro.serialno") echo "${FAKE_SERIAL:-SER123}" ;;
      "getprop ro.product.brand") echo Acme ;;
      "getprop ro.product.model") echo TV9 ;;
      "getprop ro.build.version.release") echo 12 ;;
      "getprop ro.build.version.sdk") echo 31 ;;
      "settings get global zenhome_safe") echo "${FAKE_SAFE:-0}" ;;
      "pm list packages"*) echo "package:tv.zenhome"; echo "package:com.acme.x" ;;
      "dumpsys package tv.zenhome") echo "    versionCode=19 minSdk=21"; echo "    versionName=2.7" ;;
    esac ;;
esac
exit 0
EOF
chmod +x "$W/bin/adb"
export FAKE_LOG="$W/adb.log"

kit() { PATH="$W/bin:$PATH" ZEN_DATA="$W/data" LANG=en_US.UTF-8 bash "$ROOT/toolkit/unbloat.sh" "$@" </dev/null 2>&1; }
check() {   # check NAME EXPECTED_RC PATTERN -- kit arguments
    local name="$1" want="$2" pat="$3"; shift 4
    OUT="$(kit "$@")"; RC=$?
    if [ "$RC" = "$want" ] && printf '%s' "$OUT" | grep -q -- "$pat"; then ok "$name"; else bad "$name" "rc=$RC (expected $want) output: $(printf '%s' "$OUT" | tail -2 | tr '\n' '|')"; fi
}

echo "Help and argument validation"
check "--help"                          0 "Usage:"                  -- --help
check "help"                            0 "COMMAND"                 -- help
check "version"                         0 "Zen Home kit"            -- version
check "--lang fr translates the help"        0 "Commandes"               -- --lang fr help
check "unknown command"               2 "Unknown command"         -- frobnicate
check "unknown option"                 2 "Unknown option"          -- --nope
check "public address refused"         2 "Address refused"         -- 8.8.8.8
check "out-of-range address refused"   2 "Address refused"         -- 192.168.1.256
check "address without 4 octets"       2 "Unknown command"         -- 192.168.1
check "invalid port refused"           2 "Address refused"         -- 192.168.1.5:70000
check "leading zero refused (octal for adb)" 2 "Address refused"      -- 010.0.0.1
check "leading zero refused in the port" 2 "Address refused"        -- 192.168.1.5:05555
check "no saved TV"                    1 "No saved TV"            -- status -y
check "two addresses refused"          2 "Only one address"        -- 192.168.1.5 192.168.1.6
check "safe-mode without argument"     2 "needs on, off or status" -- safe-mode
check "pair without code"              2 "pair needs"              -- pair 192.168.1.5:3333
check "pair with short code"           2 "pair needs"              -- pair 192.168.1.5:3333 123
check "extra argument"                 2 "Unexpected argument"     -- status on off
check "no terminal and no --yes: refused" 2 "add --yes"               -- status 192.168.1.5
OUT="$(PATH="$W/bin:$PATH" ZEN_DATA="relative/path" bash "$ROOT/toolkit/unbloat.sh" version </dev/null 2>&1)"; RC=$?
[ "$RC" = 2 ] && printf '%s' "$OUT" | grep -q "absolute path" && ok "relative ZEN_DATA refused" || bad "relative ZEN_DATA refused" "rc=$RC $OUT"
for ip in 10.1.2.3 172.16.0.1 172.31.255.254 192.168.0.9:5556 169.254.1.1 127.0.0.1; do
    OUT="$(kit "$ip" version)"; RC=$?; [ "$RC" = 0 ] && ok "private address accepted: $ip" || bad "private address accepted: $ip" "$OUT"
done
for ip in 172.15.0.1 172.32.0.1 11.0.0.1 192.169.0.1 1.1.1.1; do
    OUT="$(kit "$ip" version)"; RC=$?; [ "$RC" = 2 ] && ok "public address refused: $ip" || bad "public address refused: $ip" "rc=$RC"
done
OUT="$(ZEN_ALLOW_PUBLIC=1 kit 8.8.8.8 version)"; RC=$?; [ "$RC" = 0 ] && ok "--allow-public-ip / ZEN_ALLOW_PUBLIC lifts the limit" || bad "ZEN_ALLOW_PUBLIC" "$OUT"

echo "Commands on a simulated TV"
: > "$FAKE_LOG"
check "status"                          0 "Zen Home installed (versionName=2.7, versionCode=19)" -- status 192.168.1.50 --yes
grep -q '"target":  "192.168.1.50:5555"' "$W/data/.local/tv.json" && ok "TV saved after the command" || bad "TV saved"
check "status without IP: saved TV reused" 0 "TV verified: Acme TV9" -- status -y
check "safe-mode on"                    0 "zenhome_safe = 1"        -- safe-mode on -y
grep -q "settings put global zenhome_safe 1" "$FAKE_LOG" && ok "safe-mode on: setting sent to the TV" || bad "safe-mode on: setting"
check "safe-mode off"                   0 "zenhome_safe = 0"        -- safe-mode off -y
OUT="$(FAKE_SAFE=1 kit safe-mode status -y)"; printf '%s' "$OUT" | grep -q "zenhome_safe = 1" && ok "safe-mode status reads the TV" || bad "safe-mode status" "$OUT"
check "pair"                            0 "Successfully paired"     -- pair 192.168.1.50:37123 123456 -y
check "backup (--yes)"                  0 "TV verified"             -- backup -y
check "screenshot"                      0 "TV verified"             -- screenshot -y
OUT="$(FAKE_SERIAL=OTHER kit status 192.168.1.50 -y)"; RC=$?
[ "$RC" = 1 ] && printf '%s' "$OUT" | grep -q "no longer the saved TV" && ok "other device at the same address: refused (code 1)" || bad "other device refused" "rc=$RC $OUT"
OUT="$(FAKE_SERIAL=OTHER kit status -y)"; RC=$?
[ "$RC" = 1 ] && printf '%s' "$OUT" | grep -q "NOT the saved TV" && ok "saved TV silently replaced: refused" || bad "replaced TV refused" "rc=$RC $OUT"
grep -q "install -r" "$FAKE_LOG" && bad "no install expected so far" || ok "no APK sent by the read-only commands"
check "update (APK installed)"           1 "does not seem to start"   -- update -y
grep -q "install -r .*ZenHome.apk" "$FAKE_LOG" && ok "update sends the APK with install -r" || bad "update : install -r"
grep -q "uninstall" "$FAKE_LOG" && bad "update never uninstalls" || ok "update never uninstalls"

echo
echo "$PASS passed, $FAIL failed"
[ "$FAIL" = 0 ]
