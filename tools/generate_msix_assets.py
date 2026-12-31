#!/usr/bin/env python3
"""Generate the MSIX (Microsoft Store) visual assets from the app icon.

    python3 tools/generate_msix_assets.py

Source: src/frontend/images/MatraKi.png (512 px shapla «ম» app icon, the
same artwork as matraki.ico); tiles of 32 px and smaller start from
src/frontend/images/icons/matraki-32.png, the simplified small-size variant. Output: packaging/msix/Assets/*.png, plain names
(used when no resources.pri is built) plus scale-* and targetsize-*
qualified variants that makepri.exe indexes in CI.
"""
import os
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "src", "frontend", "images", "MatraKi.png")
OUT = os.path.join(ROOT, "packaging", "msix", "Assets")
os.makedirs(OUT, exist_ok=True)
icon = Image.open(SRC).convert("RGBA")
SMALL = os.path.join(ROOT, "src", "frontend", "images", "icons", "matraki-32.png")
small_icon = Image.open(SMALL).convert("RGBA") if os.path.exists(SMALL) else icon


def canvas(w, h, icon_px, name):
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    src = small_icon if icon_px <= 32 else icon
    ic = src.resize((icon_px, icon_px), Image.LANCZOS)
    img.paste(ic, ((w - icon_px) // 2, (h - icon_px) // 2), ic)
    img.save(os.path.join(OUT, name), optimize=True)


# (base name, width, height, icon fraction)
tiles = [
    ("Square44x44Logo", 44, 44, 1.0),
    ("Square71x71Logo", 71, 71, 0.72),
    ("Square150x150Logo", 150, 150, 0.62),
    ("Wide310x150Logo", 310, 150, 0.62 * 150 / 150),
    ("Square310x310Logo", 310, 310, 0.58),
    ("StoreLogo", 50, 50, 1.0),
    ("SplashScreen", 620, 300, 0.6),
]
for base, w, h, frac in tiles:
    for scale in (100, 200):
        k = scale / 100.0
        W, H = int(round(w * k)), int(round(h * k))
        px = int(round(min(W, H) * frac))
        name = f"{base}.png" if scale == 100 else f"{base}.scale-{scale}.png"
        canvas(W, H, px, name)
        if scale == 100:
            canvas(W, H, px, f"{base}.scale-100.png")

# Taskbar / Start list / Explorer icons (unplated = no tile background).
for t in (16, 20, 24, 30, 32, 36, 40, 48, 60, 64, 72, 80, 96, 256):
    canvas(t, t, t, f"Square44x44Logo.targetsize-{t}.png")
    canvas(t, t, t, f"Square44x44Logo.targetsize-{t}_altform-unplated.png")
    canvas(t, t, t, f"Square44x44Logo.targetsize-{t}_altform-lightunplated.png")

print("assets:", len(os.listdir(OUT)))
