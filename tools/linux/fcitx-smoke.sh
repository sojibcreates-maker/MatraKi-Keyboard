#!/bin/bash
# Headless fcitx5 test of the MatraKi add-on: types "amar"+Space, "ami"+Enter,
# Backspace, Ctrl+key and Esc through fcitx5's testfrontend and checks the
# committed Bangla text, then the same with the Probhat fixed layout.
#   tools/linux/fcitx-smoke.sh <matraki.so | build dir> <repo> [data dir]
set -euo pipefail
SO="$(readlink -f "$1")"; REPO="$(readlink -f "$2")"; DATA="$(readlink -f "${3:-$REPO/data}")"
[ -d "$SO" ] && SO="$SO/src/engine/fcitx/matraki.so"
T="$(mktemp -d)"
LIBDIR="$(pkg-config --variable=libdir Fcitx5Core)/fcitx5"
[ -f "$LIBDIR/libtestfrontend.so" ] || { echo "fcitx5 testfrontend not available ($LIBDIR) — skipped"; exit 0; }
mkdir -p "$T/home/.config/MatraKi" "$T/data/fcitx5/addon" "$T/data/fcitx5/inputmethod" "$T/addons"
cp "$REPO/src/engine/fcitx/matraki-addon.conf" "$T/data/fcitx5/addon/matraki.conf"
cp "$REPO/src/engine/fcitx/matraki.conf" "$T/data/fcitx5/inputmethod/matraki.conf"
printf '[Addon]\nName=Test Frontend\nCategory=Frontend\nLibrary=libtestfrontend\nType=SharedLibrary\nOnDemand=True\nConfigurable=False\n' > "$T/data/fcitx5/addon/testfrontend.conf"
printf '[Addon]\nName=Test UI\nCategory=UI\nLibrary=libtestui\nType=SharedLibrary\nOnDemand=False\nConfigurable=False\n' > "$T/data/fcitx5/addon/testui.conf"
cp "$SO" "$T/addons/matraki.so"
g++ -std=c++17 -O1 "$REPO/tools/linux/fcitx-smoke.cpp" -o "$T/smoke" $(pkg-config --cflags Fcitx5Core Fcitx5Utils) \
    -I"$(pkg-config --variable=includedir Fcitx5Core)/Fcitx5/Module" $(pkg-config --libs Fcitx5Core Fcitx5Utils)
run() {
  HOME="$T/home" XDG_CONFIG_HOME="$T/home/.config" XDG_DATA_HOME="$T/home/.local/share" XDG_DATA_DIRS="$T/data:/usr/share" \
  MATRAKI_DATA_DIR="$DATA" SKIP_FCITX_PATH=1 FCITX_ADDON_DIRS="$T/addons:$LIBDIR" \
  FCITX_DATA_DIRS="$T/data/fcitx5:/usr/share/fcitx5" "$T/smoke" "$@" 2>&1 | grep -E "^(matraki|current|case|  commit|  =>|failures)"
  return "${PIPESTATUS[0]}"
}
echo "== phonetic"; run
printf '[layout]\npath=%s/data/Probhat.json\n' "$REPO" > "$T/home/.config/MatraKi/Keyboard.conf"
echo "== Probhat"; run fixed
rm -rf "$T"
