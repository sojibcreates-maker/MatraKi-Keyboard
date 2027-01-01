#!/bin/bash
# Simulator screenshots of the container app and of the keyboard (rendered by the app's preview host, which runs
# the same KeyboardController as the extension). Usage: ci/shots.sh <MatraKi.app> <out dir>
set -euo pipefail
APP="$1"; OUT="$2"; mkdir -p "$OUT"
UDID=$(xcrun simctl list devices available -j | python3 -c '
import json,sys
d=json.load(sys.stdin)["devices"]
c=[x for k,v in d.items() if "iOS" in k for x in v if x["name"].startswith("iPhone")]
pref=["iPhone 16","iPhone 15","iPhone 16 Pro","iPhone 15 Pro"]
best=[x for p in pref for x in c if x["name"]==p]
print((best or c)[0]["udid"])')
echo "simulator $UDID"
xcrun simctl boot "$UDID" || true
xcrun simctl bootstatus "$UDID" -b
xcrun simctl install "$UDID" "$APP"
xcrun simctl status_bar "$UDID" override --time 9:41 --batteryState charged --batteryLevel 100 || true
BID=com.sojib.matraki
shot() {
  local name="$1" appear="$2"; shift 2
  xcrun simctl ui "$UDID" appearance "$appear"
  xcrun simctl terminate "$UDID" $BID 2>/dev/null || true
  xcrun simctl launch "$UDID" $BID "$@" >/dev/null
  sleep 6
  xcrun simctl io "$UDID" screenshot "$OUT/$name-$appear.png" >/dev/null
  echo "shot $name-$appear"
}
for a in light dark; do
  look=light; [ $a = dark ] && look=dark
  shot app-intro $a -MKShot intro -MKLook $look
  shot app-home $a -MKShot home -MKLook $look
  shot app-themes $a -MKShot themes -MKLook $look -MKTheme auto
  shot app-settings $a -MKShot settings -MKLook $look
  shot app-myinfo $a -MKShot myinfo -MKLook $look
  shot app-voice $a -MKShot voice -MKLook $look
  shot app-voice-downloading $a -MKShot voice -MKLook $look -MKModelState downloading
  shot app-qr $a -MKShot qr -MKLook $look
  shot kb-phonetic $a -MKShot keyboard -MKLook $look -MKTheme auto -MKMode PHONETIC -MKShape 0 -MKDemo "ami tomake bhalobashi amra"
  shot kb-myinfo $a -MKShot keyboard -MKLook $look -MKTheme auto -MKMode PHONETIC -MKDemo "#myinfo"
done
# 1.1: the launch splash, frozen mid-animation and at its last frame
shot app-splash-mid light -MKShot splash -MKSplashT 1.95
shot app-splash-sweep light -MKShot splash -MKSplashT 2.6
shot app-splash-end light -MKShot splash -MKSplashT 4.5
L=light
shot app-voice-online $L -MKShot voice -MKLook light -MKVoiceMode online
shot kb-probhat $L -MKShot keyboard -MKLook light -MKTheme m4_light -MKMode PROBHAT -MKDemo "বাংলা"
shot kb-bijoy $L -MKShot keyboard -MKLook light -MKTheme snow -MKMode BIJOY -MKDemo "েকা"
shot kb-jatiya $L -MKShot keyboard -MKLook light -MKTheme mint -MKMode JATIYA
shot kb-english $L -MKShot keyboard -MKLook light -MKTheme m4_light -MKMode ENGLISH -MKDemo "I think teh"
shot kb-emoji $L -MKShot keyboard -MKLook light -MKTheme m4_light -MKMode PHONETIC -MKDemo "#emoji"
shot kb-symbols $L -MKShot keyboard -MKLook light -MKTheme m4_light -MKMode PHONETIC -MKDemo "#sym"
shot kb-tools $L -MKShot keyboard -MKLook light -MKTheme m4_light -MKMode PHONETIC -MKDemo "#all"
shot kb-typewriter $L -MKShot keyboard -MKLook light -MKTheme c_typewriter -MKMode PHONETIC -MKDemo "kemon acho"
shot kb-pixel $L -MKShot keyboard -MKLook light -MKTheme c_pixel -MKMode ENGLISH
shot kb-ekushe dark -MKShot keyboard -MKLook dark -MKTheme ekushe -MKMode PHONETIC -MKShape 0 -MKDemo "ekushe"
shot kb-doha dark -MKShot keyboard -MKLook dark -MKTheme q_doha -MKMode PHONETIC -MKShape 8 -MKDemo "doha"
shot kb-neon dark -MKShot keyboard -MKLook dark -MKTheme neon -MKMode PHONETIC -MKShape 12
shot kb-choco dark -MKShot keyboard -MKLook dark -MKTheme c_choco -MKMode PROBHAT
shot kb-cyber dark -MKShot keyboard -MKLook dark -MKTheme c_cyber -MKMode ENGLISH
shot kb-eid dark -MKShot keyboard -MKLook dark -MKTheme eid_fitr -MKMode PHONETIC -MKShape 9
ls -la "$OUT"
