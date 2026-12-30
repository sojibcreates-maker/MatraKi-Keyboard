#!/bin/bash
# MatraKi 1.6.3 AppImage (x86_64): the app (top bar, on-screen keyboard,
# voice typing, settings, tools) with its own Qt. The typing engine has to
# live in the system's fcitx5 folder, so the AppImage carries it and puts
# it there on request:  ./MatraKi-Keyboard-*.AppImage --install-engine
#   packaging/linux/make-appimage.sh <cmake build dir> <repo> <out dir> <version>
set -euo pipefail
BUILD="$(readlink -f "$1")"; REPO="$(readlink -f "$2")"; OUT="$(readlink -f "$3")"; VER="$4"
APPDIR="$(mktemp -d)/AppDir"
DESTDIR="$APPDIR" cmake --install "$BUILD" --prefix /usr >/dev/null
# AppImage layout: binary in usr/bin, data beside it in usr/share/matraki-keyboard
rm -f "$APPDIR/usr/bin/matraki-gui"
mv "$APPDIR/usr/share/matraki-keyboard/matraki-gui" "$APPDIR/usr/bin/matraki-gui"
# Engine payload for --install-engine (not loaded from inside the AppImage)
mkdir -p "$APPDIR/usr/lib/matraki-engine/fcitx5/addon" "$APPDIR/usr/lib/matraki-engine/fcitx5/inputmethod"
find "$APPDIR/usr/lib" -path "*fcitx5/matraki.so" -exec mv {} "$APPDIR/usr/lib/matraki-engine/matraki.so" \;
mv "$APPDIR/usr/share/fcitx5/addon/matraki.conf" "$APPDIR/usr/lib/matraki-engine/fcitx5/addon/"
mv "$APPDIR/usr/share/fcitx5/inputmethod/matraki.conf" "$APPDIR/usr/lib/matraki-engine/fcitx5/inputmethod/"
rm -rf "$APPDIR/usr/share/fcitx5" "$APPDIR/usr/share/ibus" "$APPDIR/usr/share/matraki-keyboard/ibus-matraki" "$APPDIR/usr/lib/x86_64-linux-gnu"
install -m 755 "$REPO/packaging/linux/install-engine.sh" "$APPDIR/usr/lib/matraki-engine/install-engine.sh"
sed -i 's|^Exec=.*matraki-gui|Exec=matraki-gui|' "$APPDIR/usr/share/applications/matraki-keyboard.desktop"
cat > "$APPDIR/AppRun.sh" <<'RUN'
#!/bin/sh
HERE="$(dirname "$(readlink -f "$0")")"
if [ "$1" = "--install-engine" ] || [ "$1" = "--remove-engine" ]; then
  if [ "$(id -u)" = "0" ]; then exec sh "$HERE/usr/lib/matraki-engine/install-engine.sh" "$1" "$HERE"; fi
  if command -v pkexec >/dev/null 2>&1; then exec pkexec sh "$HERE/usr/lib/matraki-engine/install-engine.sh" "$1" "$HERE"; fi
  exec sudo sh "$HERE/usr/lib/matraki-engine/install-engine.sh" "$1" "$HERE"
fi
# The system engine (.deb or --install-engine) reads layouts from
# /usr/share/matraki-keyboard: use the same files so both agree.
if [ -z "$MATRAKI_DATA_DIR" ] && [ -f /usr/share/matraki-keyboard/layouts/avrophonetic.json ] && [ -d /usr/share/matraki-keyboard/data ]; then
  export MATRAKI_DATA_DIR=/usr/share/matraki-keyboard/data
fi
exec "$HERE/usr/bin/matraki-gui" "$@"
RUN
chmod +x "$APPDIR/AppRun.sh"
cd "$(dirname "$APPDIR")"
TOOLS="${TOOLS_DIR:-$HOME/.cache/matraki-appimage}"
mkdir -p "$TOOLS"
for t in linuxdeploy-x86_64.AppImage linuxdeploy-plugin-qt-x86_64.AppImage; do
  [ -x "$TOOLS/$t" ] || { curl -fsSL -o "$TOOLS/$t" "https://github.com/linuxdeploy/${t%-x86_64.AppImage}/releases/download/continuous/$t"; chmod +x "$TOOLS/$t"; }
done
export PATH="$TOOLS:$PATH" APPIMAGE_EXTRACT_AND_RUN=1 NO_STRIP=1
export QMAKE="${QMAKE:-$(command -v qmake || echo /usr/lib/qt5/bin/qmake)}"
export EXTRA_QT_PLUGINS="multimedia"
export LINUXDEPLOY_OUTPUT_VERSION="$VER" VERSION="$VER"
export OUTPUT="MatraKi-Keyboard-${VER}-x86_64.AppImage"
"$TOOLS/linuxdeploy-x86_64.AppImage" --appdir "$APPDIR" \
  -e "$APPDIR/usr/bin/matraki-gui" \
  -d "$APPDIR/usr/share/applications/matraki-keyboard.desktop" \
  -i "$REPO/data/512.png" --icon-filename matraki-keyboard \
  --custom-apprun "$APPDIR/AppRun.sh" \
  --plugin qt --output appimage
rm -f "$APPDIR/AppRun.sh"
mv "$OUTPUT" "$OUT/"
ls -la "$OUT/$OUTPUT"
