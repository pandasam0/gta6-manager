#!/usr/bin/env bash
# One full simulated run, as a new user would do it: TV app opens, phone scans the address, PSN sign-in (mock Sony),
# PS5 registration (simulated), tracker pairing (mock), overlay permission, then "افتح اللعبة": wake the mock PS5,
# start the stream (recorded frames), OCR, translation, overlay on the TV and live subtitles on the phone.
# Usage: run.sh <apk> <out-dir> <first:1|0>. Needs mock_services.py running on the host, serving the frames (loop.sh does it).
# Safety: if the app can't be pointed at the mock services, the run stops before any sign-in or pairing step,
# so a test never reaches the real Sony or tracker servers.
set -uo pipefail
APK="$1"; OUT="$2"; FIRST="${3:-1}"
HERE="$(cd "$(dirname "$0")" && pwd)"
PKG=app.gtavi.companion
MOCK=http://127.0.0.1:18080
FRAMES=http://10.0.2.2:18080
mkdir -p "$OUT"; : > "$OUT/results.txt"
FAILS=0
ok()   { echo "PASS  $*" | tee -a "$OUT/results.txt"; }
bad()  { echo "FAIL  $*" | tee -a "$OUT/results.txt"; FAILS=$((FAILS+1)); }
check(){ local name="$1"; shift; if "$@"; then ok "$name"; else bad "$name"; fi; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true; }
top()  { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
hook() { adb shell am broadcast --receiver-foreground -a $PKG.TEST -n $PKG/.debug.TestHookReceiver --es cmd "$1" --es value "${2:-}" | tr -d '\r' | grep -o 'data="[a-z]*"'; }
export -f hook; export PKG

adb logcat -b all -c
adb shell setprop log.tag.Ocr DEBUG   # strip-read lines in the log (off on a real TV)
if [ "$FIRST" = 1 ]; then
  check "APK installed" bash -c "adb shell pm path $PKG | grep -q apk"
else
  adb shell am broadcast --receiver-foreground -a $PKG.TEST -n $PKG/.debug.TestHookReceiver --es cmd wipe >/dev/null 2>&1; sleep 2
fi
adb shell am force-stop $PKG
adb shell appops set $PKG SYSTEM_ALERT_WINDOW default
curl -s -X POST $MOCK/__reset >/dev/null

# 1. First launch: main screen, then straight to the phone-setup screen.
adb shell am start -W -n $PKG/.ui.MainActivity > "$OUT/start-main.txt"
check "test hooks reachable (adb only)" bash -c "hook mock_base http://10.0.2.2:18080 | grep -q ok"
if ! grep -q "PASS  test hooks reachable" "$OUT/results.txt"; then echo "stopping: app not pointed at the mocks" | tee -a "$OUT/results.txt"; exit 99; fi
check "test hooks refuse other servers" bash -c "hook mock_base https://example.com | grep -q refused"
adb shell am broadcast --receiver-foreground -a $PKG.TEST -n $PKG/.debug.TestHookReceiver --es cmd state | tr -d '\r' | grep -o 'data="[^"]*"' > "$OUT/state-0.txt"
check "fresh state: nothing linked yet" grep -q 'psn=0,ps5=0,tracker=0' "$OUT/state-0.txt"
sleep 6
shot 01-tv-first-launch
top > "$OUT/top-01.txt"
check "app alive after first launch" bash -c "adb shell pidof $PKG >/dev/null"
check "first launch opens the phone-setup screen" grep -q SetupActivity "$OUT/top-01.txt"

# 2. The address the TV shows (also what the QR encodes).
URL=""
for i in 1 2 3 4 5 6; do
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/ui-setup.xml" >/dev/null 2>&1
  URL=$(grep -o 'http://[0-9.]*:[0-9]*/[0-9a-f]*/' "$OUT/ui-setup.xml" | head -1); [ -n "$URL" ] && break; sleep 2
done
check "TV shows the setup address" test -n "$URL"
sed -i -E 's#/[0-9a-f]{16,}/#/KEY/#g' "$OUT/ui-setup.xml"
PORT=$(echo "$URL" | sed -E 's#http://[^:]+:([0-9]+)/.*#\1#'); KEY=$(echo "$URL" | sed -E 's#http://[^/]+/([0-9a-f]+)/#\1#')
adb forward --remove-all; adb forward tcp:18765 tcp:"${PORT:-8765}" >/dev/null
BASE="http://127.0.0.1:18765"
J() { curl -s -m 60 -H 'Content-Type: application/json' "$@"; }

# 3. The TV's setup API (what the phone page calls).
check "no key: hint page only"           bash -c "curl -s -o /dev/null -w '%{http_code}' $BASE/ | grep -q 200"
check "wrong key refused"                bash -c "curl -s -o /dev/null -w '%{http_code}' $BASE/0000deadbeef00000000aaaa/ | grep -q 404"
check "setup page served"                bash -c "curl -s $BASE/$KEY/ | grep -q 'حساب PSN'"
J "$BASE/$KEY/api/status" > "$OUT/status-0.json"
check "status ok and nothing linked"     bash -c "jq -e '.ok and (.psn|length)==0 and .ps5==null and .tracker==false' '$OUT/status-0.json' >/dev/null"
check "status gives Sony's sign-in link" bash -c "jq -e '.psnLogin|startswith(\"https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/authorize\")' '$OUT/status-0.json' >/dev/null"
J -X POST -d '{"pin":"123"}' "$BASE/$KEY/api/ps5" > "$OUT/ps5-short.json"
check "PS5: short PIN rejected"          bash -c "jq -e '.ok==false' '$OUT/ps5-short.json' >/dev/null"
J -X POST -d '{"pin":"12345678"}' "$BASE/$KEY/api/ps5" > "$OUT/ps5-noacct.json"
check "PS5: asks for PSN first"          bash -c "jq -e '.ok==false and (.msg|test(\"PSN\"))' '$OUT/ps5-noacct.json' >/dev/null"
check "oversized request refused"        bash -c "head -c 20000 /dev/zero | tr '\\0' a | curl -s -o /dev/null -w '%{http_code}' -X POST --data-binary @- $BASE/$KEY/api/psn | grep -q 413"
J "$BASE/$KEY/api/scan" > "$OUT/scan.json"
check "PS5 scan answers"                 bash -c "jq -e '.ok' '$OUT/scan.json' >/dev/null"

# 4. The whole phone flow in a real browser (phone-sized Chrome).
check "phone flow end to end" node "$HERE/phone.mjs" "$BASE/$KEY/" "$OUT" "$MOCK" "$FRAMES"
# The moving-picture frames (game-sized subtitles over a picture that never holds still) come last in the replay loop.
for i in $(seq 1 45); do   # ~90 s: three passes of the moving frames (8 s each)
  J "$BASE/$KEY/api/subs" > "$OUT/subs.json"
  jq -e '([.lines[]|select(.region=="subtitle" and (.en|test("dock";"i")))]|length>=1) and ([.lines[]|select(.region=="subtitle" and (.en|test("harbor";"i")))]|length>=1)' "$OUT/subs.json" >/dev/null 2>&1 && break
  sleep 2
done
J "$BASE/$KEY/api/status" > "$OUT/status-end.json"
check "subtitles translated to Arabic by the model" bash -c "jq -e '[.lines[]|select(.region==\"subtitle\" and .src!=\"none\" and (.ar|test(\"[\\u0600-\\u06FF]\")))]|length>=2' '$OUT/subs.json' >/dev/null"
check "subtitle read while the picture keeps moving (game-sized text)" bash -c "jq -e '[.lines[]|select(.region==\"subtitle\" and (.en|test(\"dock\";\"i\")) and (.ar|test(\"[\\u0600-\\u06FF]\")))]|length>=1' '$OUT/subs.json' >/dev/null"
check "two-line subtitle read as one sentence while moving" bash -c "jq -e '[.lines[]|select(.region==\"subtitle\" and (.en|test(\"harbor\";\"i\")) and (.en|test(\"alone\";\"i\")) and (.ar|test(\"[\\u0600-\\u06FF]\")))]|length>=1' '$OUT/subs.json' >/dev/null"
check "road sign at the side kept out of the subtitle" bash -c "jq -e '[.lines[]|select(.region==\"subtitle\" and (.en|test(\"EXIT\";\"i\")))]|length==0' '$OUT/subs.json' >/dev/null"
check "self-check line reports translated lines" bash -c "jq -e '.diag|test(\"يترجم\")' '$OUT/status-end.json' >/dev/null"
check "no line shown twice in a row (no flicker repeats)" bash -c "jq -e '[.lines[]|select(.region==\"subtitle\")|.en] as \$a | [range(1;\$a|length)|select(\$a[.]==\$a[.-1])]|length==0' '$OUT/subs.json' >/dev/null"
FIXN=$(jq -r '[.lines[]|select(.region=="subtitle")][0].n // empty' "$OUT/subs.json")
J -X POST -d "{\"n\":${FIXN:-0},\"ar\":\"تصحيح تجريبي\"}" "$BASE/$KEY/api/fix" > "$OUT/fix.json"
check "wrong-translation fix saved from the phone" bash -c "jq -e '.ok' '$OUT/fix.json' >/dev/null"
check "fix rejects an unknown line" bash -c "J() { curl -s -m 30 -H 'Content-Type: application/json' \"\$@\"; }; J -X POST -d '{\"n\":999999,\"ar\":\"x\"}' '$BASE/$KEY/api/fix' | jq -e '.ok==false' >/dev/null"
J "$BASE/$KEY/api/subs" > "$OUT/subs-fixed.json"
check "fixed line marked on the phone list" bash -c "jq -e '[.lines[]|select(.fixed==\"تصحيح تجريبي\")]|length==1' '$OUT/subs-fixed.json' >/dev/null"
J "$BASE/$KEY/api/progress" > "$OUT/progress-story.json"
check "story recap built from this session's lines" bash -c "jq -e '(.story.now|length)>=2 and (.story.now[0]|startswith(\"هذي الجلسة\"))' '$OUT/progress-story.json' >/dev/null"
check "everything linked at the end"     bash -c "jq -e '(.psn|length)==1 and .ps5!=null and .tracker==true and .overlay==true' '$OUT/status-end.json' >/dev/null"

# 5. What the mock services saw.
cp "$HERE/../../mock-log.jsonl" "$OUT/mock-log.jsonl" 2>/dev/null || true
check "Sony token exchange used the pasted code" bash -c "grep -q '\"kind\": \"psn_token\", \"ok\": true' '$OUT/mock-log.jsonl'"
check "wake packet carried the right credential" bash -c "grep -q '\"kind\": \"ps5_wake\", \"ok\": true' '$OUT/mock-log.jsonl'"
check "tracker pairing approved"                 bash -c "grep -q 'approved' '$OUT/mock-log.jsonl'"
check "TV reported its session stage (no PS5 address)" bash -c "grep -q '\"kind\": \"tracker_heartbeat\", \"ok\": true' '$OUT/mock-log.jsonl' && ! grep -q '\"kind\": \"tracker_heartbeat\", \"ok\": false' '$OUT/mock-log.jsonl'"

# 6. "افتح اللعبة" from the TV launcher tile once set up: must not bounce back to setup.
adb shell am start -W -n $PKG/.ui.PlayActivity > "$OUT/start-play.txt"; sleep 4
shot 08-tv-play-tile
top > "$OUT/top-play.txt"
check "play tile goes straight to the game (no setup)" bash -c "! grep -q SetupActivity '$OUT/top-play.txt'"
check "launcher lists the play tile" bash -c "adb shell cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER | grep -q PlayActivity || adb shell cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | grep -q PlayActivity"

# 7. TV main screen: PSN button goes to the phone setup.
adb shell am start -W -S -n $PKG/.ui.MainActivity >/dev/null; sleep 4
adb shell uiautomator dump /sdcard/ui2.xml >/dev/null 2>&1; adb pull /sdcard/ui2.xml "$OUT/ui-main.xml" >/dev/null 2>&1
shot 09-tv-main
check "main screen has the big play button" grep -q 'text="افتح اللعبة"' "$OUT/ui-main.xml"
check "main screen shows the app version" grep -q 'text="النسخة 0\.1\.[0-9]*"' "$OUT/ui-main.xml"
check "phone page gets the TV app version" bash -c "jq -e '.version|test(\"^0\\\\.1\\\\.[0-9]+$\")' '$OUT/status-end.json' >/dev/null"
B=$(grep -o 'text="ربط حساب PSN"[^>]*' "$OUT/ui-main.xml" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
if [ -n "$B" ]; then
  set -- $B; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 3
  top > "$OUT/top-psn.txt"; check "PSN button opens phone setup" grep -q SetupActivity "$OUT/top-psn.txt"
else bad "PSN button not found on main screen"; fi

# 8. No crash.
adb logcat -d > "$OUT/logcat.txt"
# Shown in the job log (artifacts are not always reachable): what the subtitle strip read, and what came out.
echo "--- subtitle lines (en | src | ar)"; jq -r '.lines[]|select(.region=="subtitle")|"\(.en) | \(.src) | \(.ar)"' "$OUT/subs.json" 2>/dev/null | head -20
echo "--- self-check: $(jq -r '.diag // ""' "$OUT/status-end.json" 2>/dev/null)"
echo "--- strip reads (last 40)"; grep ' Ocr ' "$OUT/logcat.txt" | grep 'strip ' | tail -40 | cut -c1-260
echo "--- strip reads: $(grep -c 'strip READY' "$OUT/logcat.txt") ready, $(grep -c 'strip FORCED' "$OUT/logcat.txt") forced"
echo "--- app warnings/errors (last 30)"; grep -E ' [EW] ' "$OUT/logcat.txt" | grep -E 'Session|Ocr|Controller|Translat|AndroidRuntime|companion' | tail -30 | cut -c1-260
check "app still running" bash -c "adb shell pidof $PKG >/dev/null"
check "no crash in log" bash -c "! grep -q 'E AndroidRuntime: Process: $PKG,' '$OUT/logcat.txt'"
check "no quiet restart (DownloadManager busy)" bash -c "! grep -q 'restarting quietly' '$OUT/logcat.txt'"
sed -i -E 's#/[0-9a-f]{24}/#/KEY/#g' "$OUT/logcat.txt"
grep -E "SetupServer|TestHooks|Replay|AndroidRuntime|$PKG" "$OUT/logcat.txt" | tail -300 > "$OUT/logcat-app.txt" || true
grep -E " F DEBUG |F libc |E AndroidRuntime" "$OUT/logcat.txt" | head -120 > "$OUT/crash.txt" || true
check "no native crash" bash -c "! grep -q '>>> $PKG <<<' '$OUT/crash.txt'"
echo "failures: $FAILS" | tee -a "$OUT/results.txt"
exit $FAILS
