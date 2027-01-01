#!/bin/bash
# Offline voice end to end in the simulator (after ci/shots.sh, which boots it and installs the app): the app itself
# downloads the pinned Bangla model (progress, size + SHA-256 check, unpack), runs tinyasr on ci/testdata/bn16k.wav
# through the same live-session path as the microphone, and writes Documents/asr_result.txt. Then screenshots of the
# voice screen with the model installed. Usage: ci/asr_sim.sh <out dir>
set -euo pipefail
OUT="$1"; mkdir -p "$OUT"
BID=com.sojib.matraki
DATA=$(xcrun simctl get_app_container booted $BID data)
mkdir -p "$DATA/Documents"; rm -f "$DATA/Documents/asr_result.txt"
cp "$(dirname "$0")/testdata/bn16k.wav" "$DATA/Documents/bn16k.wav"
xcrun simctl ui booted appearance light
xcrun simctl terminate booted $BID 2>/dev/null || true
xcrun simctl launch booted $BID -MKShot voice -MKLook light -MKVoiceMode offline -MKASRTest "$DATA/Documents/bn16k.wav" >/dev/null
sleep 8; xcrun simctl io booted screenshot "$OUT/app-voice-test-downloading-light.png" >/dev/null || true
for i in $(seq 1 90); do [ -s "$DATA/Documents/asr_result.txt" ] && break; sleep 4; done
sleep 2
xcrun simctl io booted screenshot "$OUT/app-voice-offline-result-light.png" >/dev/null
echo "---- asr_result.txt"; cat "$DATA/Documents/asr_result.txt" || true; echo; echo "----"
cp "$DATA/Documents/asr_result.txt" "$OUT/asr_result.txt" 2>/dev/null || true
ls -la "$DATA/Library/Application Support/tinyasr/"* || true
# the model stays installed: the voice screen in its «ready» state
for a in light dark; do
  xcrun simctl ui booted appearance $a
  xcrun simctl terminate booted $BID 2>/dev/null || true
  xcrun simctl launch booted $BID -MKShot voice -MKLook $a -MKVoiceMode auto >/dev/null
  sleep 6; xcrun simctl io booted screenshot "$OUT/app-voice-ready-$a.png" >/dev/null
done
head -1 "$OUT/asr_result.txt" | grep -q '^OK' || { echo "offline recognition failed"; exit 1; }
python3 -c "import sys; t=open(sys.argv[1], encoding='utf-8').read(); sys.exit(0 if any('\u0980' <= c <= '\u09ff' for c in t) else 1)" "$OUT/asr_result.txt" || { echo "no Bangla text recognised"; exit 1; }
echo "offline voice OK"
