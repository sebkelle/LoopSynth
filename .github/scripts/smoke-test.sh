#!/usr/bin/env bash
# Installiert ein APK auf dem laufenden Emulator und prüft, ob die App startet und offen bleibt.
# Aufruf: smoke-test.sh <apk>
set -euo pipefail

apk=$1
package=com.example.loopsynth
timeout_s=${SMOKE_TIMEOUT:-120}

adb install -r "$apk"
adb logcat -c
adb shell am start -n "$package/.MainActivity"

fail() {
    echo "FEHLER: $1" >&2
    adb logcat -d -b crash >&2
    exit 1
}
crashed() { [[ $(adb logcat -d -b crash) == *"Process: $package"* ]]; }
displayed() { [[ $(adb logcat -d -s ActivityTaskManager:I) == *"Displayed $package/"* ]]; }

deadline=$((SECONDS + timeout_s))
until displayed; do
    if crashed; then fail "App ist beim Start abgestürzt"; fi
    if ((SECONDS > deadline)); then fail "App wurde nach ${timeout_s}s nicht angezeigt"; fi
    sleep 2
done

sleep 10
if crashed; then fail "App ist kurz nach dem Start abgestürzt"; fi
adb shell pidof "$package" > /dev/null || fail "App läuft nicht mehr"
echo "OK: App ist gestartet und läuft"
