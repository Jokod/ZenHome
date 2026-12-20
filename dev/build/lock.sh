#!/bin/bash
# Lock between concurrent runs (two sessions, a terminal and local CI). Source it.
#   zen_lock NAME    waits its turn, then holds the lock until the script exits
# With flock: system lock, released even if the script is killed.
# Without flock (macOS): directory .local/NAME.lock.d holding the PID; a lock whose PID is gone is taken over.
zen_lock() {
    local name="$1" dir="${ROOT:?}/.local"
    mkdir -p "$dir"
    if command -v flock >/dev/null 2>&1; then
        exec 9>"$dir/$name.lock"
        flock -n 9 || { echo "Another '$name' is running: waiting for it to finish..." >&2; flock 9; }
        return 0
    fi
    local lockdir="$dir/$name.lock.d" pid
    until mkdir "$lockdir" 2>/dev/null; do
        pid="$(cat "$lockdir/pid" 2>/dev/null || true)"
        if [ -n "$pid" ] && ! kill -0 "$pid" 2>/dev/null; then
            rm -rf "$lockdir"        # the holder died without releasing: take over
            continue
        fi
        echo "Another '$name' is running: waiting for it to finish..." >&2
        sleep 2
    done
    echo $$ > "$lockdir/pid"
    trap 'rm -rf "'"$lockdir"'"' EXIT
}
