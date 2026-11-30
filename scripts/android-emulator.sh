#!/usr/bin/env bash
# Boots an Android emulator (if none is connected) and waits until it has finished booting.
# Usage: scripts/android-emulator.sh <emulator binary> <adb binary> <avd name>
set -euo pipefail

emulator="$1"
adb="$2"
avd="$3"

if "$adb" get-state >/dev/null 2>&1; then
  echo "An emulator or device is already connected."
  exit 0
fi

if [ -z "$avd" ]; then
  echo "No emulator found. Create one in Android Studio (Device Manager), or pass AVD=<name>." >&2
  exit 1
fi

echo "Booting ${avd}…"
# Quick Boot (the default): the emulator saves a snapshot when it closes and resumes from it
# next time, in seconds. A cold boot every time is slow and can make System UI stop
# responding while Android starts. Tests don't need a cold device: `reset_state` already
# gives them a clean app.
nohup "$emulator" -avd "$avd" >/dev/null 2>&1 &

"$adb" wait-for-device
until [ "$("$adb" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
  sleep 1
done
echo "Emulator ready."
