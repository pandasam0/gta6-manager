#!/usr/bin/env bash
# Installs the APK on a running emulator and exercises the TV app + phone setup page end to end.
# Writes screenshots, logcat and results.txt to $OUT. Exits non-zero if any check fails.
set -uo pipefail
APK="$1"; OUT="${2:-$PWD/test-out}"
HERE="$(cd "$(dirname "$0")" && pwd)"
PKG=app.gtavi.companion
mkdir -p "$OUT"
FAILS=0
ok()   { echo "PASS  $*" | tee -a "$OUT/results.txt"; }
bad()  { echo "FAIL  $*" | tee -a "$OUT/results.txt"; FAILS=$((FAILS+1)); }
check(){ local name="$1"; shift; if "$@"; then ok "$name"; else bad "$name"; fi; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true; }
top()  { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" ; }

adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
adb logcat -c
adb shell getprop ro.product.cpu.abilist > "$OUT/abilist.txt"
check "install APK" bash -c "adb install -r '$APK' | tee '$OUT/install.txt' | grep -q Success"

# 1. First launch: main screen should open, then jump to the phone-setup screen (nothing set up yet).
adb shell am start -W -n $PKG/.ui.MainActivity > "$OUT/start-main.txt"
sleep 8
shot 01-first-launch
top > "$OUT/top-01.txt"
check "app process alive after launch" bash -c "adb shell pidof $PKG >/dev/null"
check "first launch opens SetupActivity" grep -q SetupActivity "$OUT/top-01.txt"

# 2. Read the setup address the TV shows (same text a phone would type / the QR encodes).
URL=""
for i in 1 2 3 4 5; do
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/ui-setup.xml" >/dev/null 2>&1
  URL=$(grep -o 'http://[0-9.]*:[0-9]*/[0-9a-f]*/' "$OUT/ui-setup.xml" | head -1)
  [ -n "$URL" ] && break; sleep 2
done
echo "$URL" | sed -E 's#/[0-9a-f]{8,}/#/<key>/#' > "$OUT/setup-url.txt"
check "TV shows a setup address with a key" test -n "$URL"
PORT=$(echo "$URL" | sed -E 's#http://[^:]+:([0-9]+)/.*#\1#'); KEY=$(echo "$URL" | sed -E 's#http://[^/]+/([0-9a-f]+)/#\1#')
adb forward tcp:18765 tcp:"${PORT:-8765}" >/dev/null
BASE="http://127.0.0.1:18765"
J() { curl -s -m 60 -H 'Content-Type: application/json' "$@"; }

# 3. HTTP API checks (what the phone page calls).
check "root without key gives hint page"   bash -c "curl -s -o /dev/null -w '%{http_code}' $BASE/ | grep -q 200"
check "wrong key is refused (404)"         bash -c "curl -s -o /dev/null -w '%{http_code}' $BASE/0000deadbeef0000/ | grep -q 404"
check "setup page served with key"         bash -c "curl -s $BASE/$KEY/ | grep -q 'حساب PSN'"
J "$BASE/$KEY/api/status" > "$OUT/status-1.json"
check "status is JSON ok"                  bash -c "jq -e '.ok == true' '$OUT/status-1.json' >/dev/null"
check "status has Sony login link"         bash -c "jq -e '.psnLogin | startswith(\"https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/authorize\")' '$OUT/status-1.json' >/dev/null"
check "status shows nothing linked yet"    bash -c "jq -e '(.psn|length)==0 and .ps5==null' '$OUT/status-1.json' >/dev/null"
J -X POST -d '{"url":"https://example.com/no-code-here"}' "$BASE/$KEY/api/psn" > "$OUT/psn-bad.json"
check "PSN: link without code is rejected" bash -c "jq -e '.ok == false' '$OUT/psn-bad.json' >/dev/null"
J -X POST -d '{"pin":"123"}' "$BASE/$KEY/api/ps5" > "$OUT/ps5-short.json"
check "PS5: short PIN is rejected"         bash -c "jq -e '.ok == false' '$OUT/ps5-short.json' >/dev/null"
J -X POST -d '{"pin":"12345678"}' "$BASE/$KEY/api/ps5" > "$OUT/ps5-noaccount.json"
check "PS5: no PSN account gives a clear error" bash -c "jq -e '.ok == false and (.msg|length)>0' '$OUT/ps5-noaccount.json' >/dev/null"
J "$BASE/$KEY/api/scan" > "$OUT/scan.json"
check "PS5 scan answers"                   bash -c "jq -e '.ok == true' '$OUT/scan.json' >/dev/null"
check "oversized body refused"             bash -c "head -c 20000 /dev/zero | tr '\\0' a | curl -s -o /dev/null -w '%{http_code}' -X POST --data-binary @- $BASE/$KEY/api/psn | grep -q 413"

# 4. Phone page in a real browser (Chrome, phone-sized), against the app running in the emulator.
( cd "$HERE" && npm i --silent --no-audit --no-fund playwright-core@1.49.1 >/dev/null 2>&1 )
check "phone page end to end (browser)" node "$HERE/phone.mjs" "$BASE/$KEY/" "$OUT"
shot 02-tv-after-phone-actions
top > "$OUT/top-02.txt"

# 5. Overlay permission: app must notice when it is granted.
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
sleep 2
J "$BASE/$KEY/api/status" > "$OUT/status-2.json"
check "overlay permission detected"        bash -c "jq -e '.overlay == true' '$OUT/status-2.json' >/dev/null"

# 6. Launcher tile "افتح اللعبة" with nothing registered -> goes to setup, does not crash.
adb shell am start -W -n $PKG/.ui.PlayActivity > "$OUT/start-play.txt"
sleep 5
shot 03-play-tile-without-setup
top > "$OUT/top-03.txt"
check "play tile without setup opens SetupActivity" grep -q SetupActivity "$OUT/top-03.txt"
check "launcher lists the play tile" bash -c "adb shell cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER | grep -q PlayActivity || adb shell cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | grep -q PlayActivity"

# 7. Main screen buttons render; PSN button now opens the phone setup (not the TV web page).
adb shell am start -W -n $PKG/.ui.MainActivity > /dev/null; sleep 3
adb shell uiautomator dump /sdcard/ui2.xml >/dev/null 2>&1; adb pull /sdcard/ui2.xml "$OUT/ui-main.xml" >/dev/null 2>&1
shot 04-main-screen
check "main screen has big play button" grep -q 'text="افتح اللعبة"' "$OUT/ui-main.xml"
B=$(grep -o 'text="ربط حساب PSN"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' "$OUT/ui-main.xml" | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -1)
if [ -n "$B" ]; then
  coords=$(echo "$B" | grep -o '[0-9]*' | tr '\n' ' '); set -- $coords
  adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 3
  top > "$OUT/top-04.txt"; shot 05-after-psn-button
  check "PSN button opens phone setup" grep -q SetupActivity "$OUT/top-04.txt"
else
  bad "PSN button not found on main screen"
fi

# 8. Process still alive, no crash in the log.
adb logcat -d > "$OUT/logcat.txt"
check "app still running at the end" bash -c "adb shell pidof $PKG >/dev/null"
check "no crash in logcat" bash -c "! grep -A30 'FATAL EXCEPTION' '$OUT/logcat.txt' | grep -q $PKG"
grep -E "SetupServer|AndroidRuntime|$PKG" "$OUT/logcat.txt" | tail -200 > "$OUT/logcat-app.txt" || true

echo "failures: $FAILS" | tee -a "$OUT/results.txt"
exit $FAILS
