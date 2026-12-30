#!/bin/sh
# MatraKi AppImage: put (or remove) the fcitx5 typing engine in the system
# fcitx5 folders. Run through:  MatraKi-Keyboard-*.AppImage --install-engine
set -e
ACTION="$1"; HERE="$2"; SRC="$HERE/usr/lib/matraki-engine"
ADDONDIR=""
for d in /usr/lib/x86_64-linux-gnu/fcitx5 /usr/lib64/fcitx5 /usr/lib/fcitx5; do
  if [ -d "$d" ]; then ADDONDIR="$d"; break; fi
done
if [ -z "$ADDONDIR" ]; then
  echo "fcitx5 is not installed. Install it first (Deepin/Debian/Ubuntu: sudo apt install fcitx5; Fedora: sudo dnf install fcitx5)."
  exit 1
fi
if [ "$ACTION" = "--remove-engine" ]; then
  rm -f "$ADDONDIR/matraki.so" /usr/share/fcitx5/addon/matraki.conf /usr/share/fcitx5/inputmethod/matraki.conf
  echo "MatraKi engine removed. Restart fcitx5."
  exit 0
fi
install -D -m 644 "$SRC/matraki.so" "$ADDONDIR/matraki.so"
install -D -m 644 "$SRC/fcitx5/addon/matraki.conf" /usr/share/fcitx5/addon/matraki.conf
install -D -m 644 "$SRC/fcitx5/inputmethod/matraki.conf" /usr/share/fcitx5/inputmethod/matraki.conf
mkdir -p /usr/share/matraki-keyboard
cp -r "$HERE/usr/share/matraki-keyboard/data" "$HERE/usr/share/matraki-keyboard/layouts" /usr/share/matraki-keyboard/
install -D -m 644 "$HERE/usr/share/fonts/truetype/tirobangla/TiroBangla-Regular.ttf" /usr/share/fonts/truetype/tirobangla/TiroBangla-Regular.ttf
fc-cache -f /usr/share/fonts/truetype/tirobangla >/dev/null 2>&1 || true
echo "MatraKi engine installed in $ADDONDIR. Restart fcitx5 (log out and in), then add 'MatraKi' in the fcitx5 configuration."
