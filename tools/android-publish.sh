#!/usr/bin/env bash
# Publish a new MatraKi for Android build to the in-app updater.
#
# Usage (from the repo root):
#   tools/android-publish.sh <versionCode> <versionName> <path/to/signed.apk> <notes_bn.txt> <notes_en.txt>
#
# It copies the APK to android/release/MatraKi-Keyboard-v<versionName>.apk and rewrites
# android/update.json with the real sha256 and size. Then commit and push to main:
# every installed MatraKi (v3.6.1+) finds the update within ~12 hours (or at once via
# Settings > Updates > Check for updates) and shows a notification that opens apkUrl in the browser.
#
# Rules: versionCode must be higher than the one in update.json, and the APK must be
# signed with the same release key as before (otherwise Android and the app refuse it).
set -euo pipefail
[ $# -eq 5 ] || { sed -n '2,13p' "$0"; exit 1; }
CODE="$1"; NAME="$2"; APK="$3"; NBN="$4"; NEN="$5"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="android/release/MatraKi-Keyboard-v${NAME}.apk"
[ -f "$APK" ] || { echo "APK not found: $APK" >&2; exit 1; }
OLD=$(python3 -c "import json,sys;print(json.load(open('$ROOT/android/update.json'))['versionCode'])" 2>/dev/null || echo 0)
[ "$CODE" -gt "$OLD" ] || { echo "versionCode $CODE must be greater than the published $OLD" >&2; exit 1; }
if command -v apksigner >/dev/null 2>&1; then apksigner verify "$APK"; fi
[ "$(realpath "$APK")" = "$ROOT/$OUT" ] || cp "$APK" "$ROOT/$OUT"
SHA=$(sha256sum "$ROOT/$OUT" | cut -d' ' -f1)
SIZE=$(stat -c %s "$ROOT/$OUT" 2>/dev/null || stat -f %z "$ROOT/$OUT")
python3 - "$ROOT/android/update.json" "$CODE" "$NAME" "$OUT" "$SHA" "$SIZE" "$NBN" "$NEN" <<'PY'
import json, sys, datetime
dst, code, name, out, sha, size, nbn, nen = sys.argv[1:]
base = "sojibcreates-maker/MatraKi-Keyboard"
feed = {
    "versionCode": int(code),
    "versionName": name,
    "apkUrl": f"https://github.com/{base}/raw/main/{out}",
    "apkMirror": f"https://cdn.jsdelivr.net/gh/{base}@main/{out}",
    "minSdk": 24,
    "date": datetime.date.today().isoformat(),
    "notes_bn": open(nbn, encoding="utf-8").read().strip(),
    "notes_en": open(nen, encoding="utf-8").read().strip(),
    "sha256": sha,
    "size": int(size),
}
with open(dst, "w", encoding="utf-8") as f:
    json.dump(feed, f, ensure_ascii=False, indent=2); f.write("\n")
print(json.dumps(feed, ensure_ascii=False, indent=2))
PY
echo
echo "Next: add a CHANGELOG entry, update the v${NAME} links, then:"
echo "  git add $OUT android/update.json && git commit -m 'Android v${NAME}' && git push origin main"
