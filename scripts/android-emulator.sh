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

echo "Booting $avd…"
nohup "$emulator" -avd "$avd" -no-snapshot-save >/dev/null 2>&1 &

"$adb" wait-for-device
until [ "$("$adb" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
  sleep 1
done
echo "Emulator ready."
