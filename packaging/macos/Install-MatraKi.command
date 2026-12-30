#!/bin/bash
# MatraKi Keyboard for macOS — installer (double-click; if macOS blocks it,
# right-click › Open). Copies the input method to ~/Library/Input Methods and
# the app to /Applications (or ~/Applications), clears the download
# quarantine flag (the build is ad-hoc signed, not notarized) and registers
# the input source.
set -e
DIR="$(cd "$(dirname "$0")" && pwd)"
IM_DIR="$HOME/Library/Input Methods"
echo "MatraKi Keyboard — installing…"
mkdir -p "$IM_DIR"
pkill -x MatraKiIM 2>/dev/null || true
pkill -x MatraKi 2>/dev/null || true
rm -rf "$IM_DIR/MatraKiIM.app"
cp -R "$DIR/MatraKiIM.app" "$IM_DIR/MatraKiIM.app"
xattr -dr com.apple.quarantine "$IM_DIR/MatraKiIM.app" 2>/dev/null || true
APP_DEST="/Applications"
if ! { rm -rf "$APP_DEST/MatraKi.app" 2>/dev/null && cp -R "$DIR/MatraKi.app" "$APP_DEST/MatraKi.app" 2>/dev/null; }; then
  APP_DEST="$HOME/Applications"; mkdir -p "$APP_DEST"
  rm -rf "$APP_DEST/MatraKi.app"; cp -R "$DIR/MatraKi.app" "$APP_DEST/MatraKi.app"
fi
xattr -dr com.apple.quarantine "$APP_DEST/MatraKi.app" 2>/dev/null || true
# Make the new input method known without a log out.
"/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister" -f "$IM_DIR/MatraKiIM.app" 2>/dev/null || true
open "$IM_DIR/MatraKiIM.app" 2>/dev/null || true
echo
echo "Done. Next:"
echo "  1. System Settings › Keyboard › Input Sources › Edit › + › Bengali › MatraKi (মাত্রা-কী) › Add"
echo "     (not listed yet? log out and in once)."
echo "  2. Open MatraKi from $APP_DEST for the top bar, on-screen keyboard and voice typing."
echo "  3. On-screen keyboard typing: allow MatraKi in System Settings › Privacy & Security › Accessibility."
echo "  4. Voice typing: allow the microphone when asked."
open "$APP_DEST/MatraKi.app" 2>/dev/null || true
