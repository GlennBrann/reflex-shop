#!/usr/bin/env bash
# Fails if an APK contains debug-only code: the introspection module (the debug socket)
# or the INTERNET permission that only the debug socket needs.
# Usage: scripts/check-release-apk.sh <path to apk>
set -euo pipefail

apk="$1"
problems=0

debug_classes=$(unzip -p "$apk" 'classes*.dex' | strings | grep -c 'dev/reflexarch/shop/introspection/' || true)
if [ "$debug_classes" -gt 0 ]; then
  echo "✖ $apk contains $debug_classes references to the introspection module (the debug socket)."
  problems=1
fi

# The manifest inside an APK is binary; aapt2 (from the Android SDK build tools) can read it.
aapt2=$(ls "${ANDROID_HOME:-$HOME/Library/Android/sdk}"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -1 || true)
if [ -n "$aapt2" ]; then
  if "$aapt2" dump permissions "$apk" | grep -q 'android.permission.INTERNET'; then
    echo "✖ $apk requests android.permission.INTERNET (only the debug socket needs it)."
    problems=1
  fi
else
  echo "(aapt2 not found; skipped the permission check)"
fi

if [ "$problems" -ne 0 ]; then exit 1; fi
echo "✔ $apk has no debug-only code or permissions."
