#!/bin/bash
# Build tools: JDK, Android build-tools (aapt, apksigner, d8). Source it, do not run it.
# Uses the portable tools from .local/build-tools/ (make tools) when present, otherwise the system ones.
ROOT="${ROOT:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)}"
BT_PORTABLE="${BT_PORTABLE:-$ROOT/.local/build-tools}"
if ls -d "$BT_PORTABLE"/jdk-17* >/dev/null 2>&1; then
    JAVA_HOME="$(ls -d "$BT_PORTABLE"/jdk-17* | head -1)"
    export JAVA_HOME
    export PATH="$JAVA_HOME/bin:$PATH"
fi
if [ -d "$BT_PORTABLE/android-14" ]; then
    export PATH="$BT_PORTABLE/android-14:$PATH"
fi
