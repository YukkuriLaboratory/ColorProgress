#!/bin/sh
# Usage: scripts/run-clienttest-headless.sh <Gradle task and options>

display="${COLORPROGRESS_DISPLAY:-99}"
if ! pgrep -f "Xvfb :${display}" >/dev/null 2>&1; then
    Xvfb ":${display}" -screen 0 1280x720x24 &
fi
sleep 1

libglvnd_path=
for directory in /nix/store/*-libglvnd-*/lib; do
    if [ -d "$directory" ]; then
        libglvnd_path=$directory
        break
    fi
done

if [ -n "$libglvnd_path" ]; then
    DISPLAY=":${display}" LD_LIBRARY_PATH="$libglvnd_path" nix develop -c ./gradlew "$@"
else
    DISPLAY=":${display}" nix develop -c ./gradlew "$@"
fi
