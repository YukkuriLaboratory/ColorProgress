#!/bin/sh
# Usage: scripts/run-clienttest-headless.sh <Gradle task and options>
set -eu

if [ "$#" -eq 0 ]; then
    echo "Usage: $0 <Gradle task and options> (for example: runClientGameTest)" >&2
    exit 2
fi

if [ -n "${COLORPROGRESS_DISPLAY:-}" ]; then
    echo 'COLORPROGRESS_DISPLAY is no longer supported: this runner creates its own hidden display.' >&2
    exit 2
fi

repo_root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
cd "$repo_root"

# Use the same pinned nixpkgs as the development shell. Xvfb cannot provide the
# GLX visuals required by Minecraft 26.3's SDL3; never reuse a desktop X server.
if ! command -v weston >/dev/null 2>&1; then
    exec nix shell --inputs-from "$repo_root" nixpkgs#weston --command "$repo_root/scripts/run-clienttest-headless.sh" "$@"
fi

runtime_dir=$(mktemp -d "${TMPDIR:-/tmp}/colorprogress-headless.XXXXXX")
compositor_pid=
# Invoked by the EXIT trap, including after INT and TERM.
# shellcheck disable=SC2329
cleanup() {
    if [ -n "$compositor_pid" ]; then
        kill "$compositor_pid" 2>/dev/null || true
        wait "$compositor_pid" 2>/dev/null || true
    fi
    rm -rf -- "$runtime_dir"
}
trap 'cleanup' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# Neither the compositor nor Minecraft can connect to the user's display.
# Weston assigns DISPLAY to its own Xwayland server for the child command.
unset DISPLAY WAYLAND_DISPLAY WAYLAND_SOCKET XAUTHORITY
export XDG_RUNTIME_DIR="$runtime_dir"
export SDL_VIDEO_DRIVER=x11
mkdir -p build/reports/client-headless
compositor_log="$repo_root/build/reports/client-headless/weston.log"
printf 'Starting private headless display (compositor log: %s)\n' "$compositor_log"

# The child shell expands its own arguments and receives the private DISPLAY.
# shellcheck disable=SC2016
weston --backend=headless --renderer=gl --width=1280 --height=720 \
    --socket=wayland-colorprogress-test --no-config --idle-time=0 --xwayland \
    --log="$compositor_log" -- sh -c '
        unset WAYLAND_DISPLAY
        result_file=$1
        shift
        nix develop -c ./gradlew "$@"
        result=$?
        printf "%s\n" "$result" > "$result_file"
        exit "$result"
    ' sh "$runtime_dir/exit-status" "$@" &
compositor_pid=$!
compositor_status=0
wait "$compositor_pid" || compositor_status=$?
compositor_pid=

# Weston exits successfully even when its child fails, so preserve Gradle's
# actual result. A missing result means startup or execution was interrupted.
if [ -f "$runtime_dir/exit-status" ]; then
    read -r result < "$runtime_dir/exit-status"
    exit "$result"
fi
cat "$compositor_log" >&2
if [ "$compositor_status" -eq 0 ]; then
    compositor_status=1
fi
exit "$compositor_status"
