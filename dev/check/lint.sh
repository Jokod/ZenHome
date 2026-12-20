#!/bin/bash
# Lint: javac -Xlint:all (warning = failure), bash -n + shellcheck on the scripts, PSScriptAnalyzer when pwsh is present.
#   bash dev/check/lint.sh        (or: make lint)
set -u
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
. "$ROOT/dev/build/env.sh"
fail=0
step() { printf '\n== %s\n' "$1"; }
bad()  { echo "  FAIL: $1"; fail=1; }

step "Java: javac -Xlint:all (Java 8, android.jar API 23)"
SDK="$(ls "$ROOT"/.local/build-tools/android-6.0/android.jar 2>/dev/null | head -1)"
if [ -z "$SDK" ] || ! command -v javac >/dev/null; then
    bad "javac or android.jar missing (make tools)"
else
    OUT="$(mktemp -d)"
    find "$ROOT/app/src/main/java" -name '*.java' > "$OUT.sources"
    if javac --release 8 -Xlint:all,-options -Werror -cp "$SDK" -d "$OUT" @"$OUT.sources"; then
        echo "  OK"
    else
        bad "javac"
    fi
    rm -rf "$OUT" "$OUT.sources"
fi

step "Shell: bash -n and shellcheck"
SCRIPTS="$(find "$ROOT/dev" "$ROOT/toolkit" "$ROOT/install" -type f \( -name '*.sh' -o -name '*.command' \))"
for f in $SCRIPTS; do
    bash -n "$f" || bad "syntax: $f"
done
if command -v shellcheck >/dev/null; then
    # shellcheck disable=SC2086
    if shellcheck -S warning $SCRIPTS; then echo "  OK"; else bad "shellcheck"; fi
else
    echo "  shellcheck missing: skipped locally (CI runs it)"
fi

step "PowerShell: PSScriptAnalyzer"
if command -v pwsh >/dev/null; then
    for f in toolkit/unbloat.ps1 install/remote/install.ps1; do
        if pwsh -NoProfile -Command "Invoke-ScriptAnalyzer -Path '$ROOT/$f' -Settings '$ROOT/dev/check/PSScriptAnalyzerSettings.psd1' -EnableExit"; then echo "  OK $f"; else bad "PSScriptAnalyzer $f"; fi
    done
else
    echo "  pwsh missing: skipped locally (CI runs it)"
fi

echo
if [ "$fail" = 0 ]; then echo "LINT OK"; else echo "LINT FAILED"; fi
exit "$fail"
