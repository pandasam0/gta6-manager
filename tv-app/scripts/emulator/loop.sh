#!/usr/bin/env bash
# Runs run.sh N times on one booted emulator and writes a pass/fail summary.
set -uo pipefail
APK="$1"; OUT="$2"; N="${3:-1}"; SHARD="${4:-0}"
HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$OUT/frames"
python3 -m pip install -q pillow >/dev/null 2>&1 || true
python3 "$HERE/make_frames.py" "$OUT/frames"
( cd "$HERE" && npm i --silent --no-audit --no-fund playwright-core@1.49.1 >/dev/null 2>&1 )
: > "$HERE/../../mock-log.jsonl"
python3 "$HERE/mock_services.py" "$HERE/../../mock-log.jsonl" & MOCKPID=$!
sleep 1
adb shell getprop ro.build.characteristics > "$OUT/device.txt"; adb shell getprop ro.product.cpu.abilist >> "$OUT/device.txt"
passed=0; failed=0
for i in $(seq 1 "$N"); do
  : > "$HERE/../../mock-log.jsonl"
  first=0; [ "$i" = 1 ] && first=1
  if [ "$i" = 1 ]; then adb install -r "$APK" >/dev/null 2>&1; fi
  adb shell mkdir -p /sdcard/Android/data/app.gtavi.companion/files/frames
  adb push "$OUT/frames/." /sdcard/Android/data/app.gtavi.companion/files/frames/ >/dev/null
  if timeout 900 bash "$HERE/run.sh" "$APK" "$OUT/run-$SHARD-$i" "$first"; then passed=$((passed+1)); r=PASS; else failed=$((failed+1)); r=FAIL; fi
  echo "run $SHARD-$i: $r" | tee -a "$OUT/summary.txt"
done
kill $MOCKPID 2>/dev/null
echo "shard $SHARD: passed $passed / $N" | tee -a "$OUT/summary.txt"
[ "$failed" = 0 ]
