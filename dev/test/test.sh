#!/bin/bash
# Java tests (JUnit + Robolectric) + JaCoCo coverage, 100 % required on the scope in app/test/coverage-scope.txt.
#   bash dev/test/test.sh        (or: make test)
set -eu
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
. "$ROOT/dev/build/env.sh"
MVN="$ROOT/.local/test-tools/maven/bin/mvn"
[ -x "$MVN" ] || { echo "Maven missing: run 'make test-tools' first." >&2; exit 1; }
# One run at a time: two simultaneous runs wipe each other's app/out/maven.
. "$ROOT/dev/build/lock.sh"
zen_lock test
# Start clean: an interrupted run leaves already-instrumented classes, which JaCoCo refuses to instrument twice.
rm -rf "$ROOT/app/out/maven"
bash "$ROOT/dev/test/test-resources.sh"
"$MVN" -q -B -f "$ROOT/app/test/pom.xml" -Dmaven.repo.local="$ROOT/.local/test-tools/m2" test
python3 "$ROOT/dev/test/coverage-check.py" "$ROOT/app/out/maven/site/jacoco/jacoco.xml" "$ROOT/app/test/coverage-scope.txt"
