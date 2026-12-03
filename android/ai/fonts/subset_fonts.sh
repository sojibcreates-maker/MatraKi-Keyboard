#!/bin/sh
# v3.13: subset the optional keyboard-label fonts to Bangla + Latin-1 + digits + punctuation (Tiro Bangla, the
# main UI font, keeps every glyph). v3.14: Tiro Bangla keeps all 1,193 glyphs and every GSUB/GPOS lookup but drops
# the TrueType hinting instructions (fpgm/prep/cvt + glyph programs), 323,776 → 207,260 bytes. Run from matraki/ with the original fonts in app/src/main/assets/fonts/orig/
# (pip install fonttools). All OpenType layout features are kept, so Bangla conjuncts shape exactly as before.
set -e
for f in Atma-Medium Galada-Regular HindSiliguri-Medium Mina-Regular; do
  pyftsubset "${1:-app/src/main/assets/fonts}/$f.ttf" --output-file="app/src/main/assets/fonts/$f.ttf" \
    --unicodes="U+0020-007E,U+00A0-00FF,U+0964-0965,U+0980-09FF,U+200B-200D,U+2013-2014,U+2018-201F,U+2022,U+2026,U+20AC,U+20B9,U+25CC" \
    --layout-features='*' --no-hinting --notdef-outline --name-IDs='*' --name-languages='*'
done
pyftsubset "${1:-app/src/main/assets/fonts}/TiroBangla.ttf" --output-file="app/src/main/assets/fonts/TiroBangla.ttf" \
  --unicodes='*' --glyphs='*' --layout-features='*' --no-hinting --notdef-outline --name-IDs='*' --name-languages='*'
