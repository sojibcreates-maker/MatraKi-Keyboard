#!/usr/bin/env python3
"""Installer artwork for MatraKi Keyboard (Inno Setup, 1.6.0 design).

Renders the left sidebar (logo, «মাত্রা-কী / MatraKi Keyboard», the four
steps with the active one highlighted and finished ones ticked) for each
step and each Windows scale factor, plus the green tick of the last page and
the feature bullet. Bangla in Tiro Bangla Regular (bundled), Latin in Segoe
UI when present (Windows runner), else a bundled-free fallback.

Bangla needs a shaping engine (Pillow with Raqm). Windows wheels of Pillow
have no Raqm, so the Bangla artwork is rendered once on Linux and kept as
PNG in packaging/windows/art/ (make_installer_art.py <repo> --png); the
build only converts those to BMP and prints the version line (Latin):

Usage: make_installer_art.py <repo root> <out dir> <version>
       make_installer_art.py <repo root> --png
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFont

root = sys.argv[1]
PNG_MODE = sys.argv[2] == "--png"
ART = os.path.join(root, "packaging/windows/art")
if PNG_MODE:
    out, ver = ART, None
    from PIL import features
    if not features.check("raqm"):
        sys.exit("Pillow without Raqm cannot shape Bangla; run on Linux with libraqm")
else:
    out, ver = sys.argv[2], sys.argv[3]
os.makedirs(out, exist_ok=True)
TIRO = os.path.join(root, "src/frontend/fonts/TiroBangla-Regular.ttf")
LATIN = None
for cand in [r"C:\Windows\Fonts\segoeui.ttf", "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf",
             "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"]:
    if os.path.exists(cand):
        LATIN = cand
        break
SYMBOL = None
for cand in [r"C:\Windows\Fonts\seguisym.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"]:
    if os.path.exists(cand):
        SYMBOL = cand
        break

def font(path, px):
    try:
        return ImageFont.truetype(path, int(round(px)), layout_engine=ImageFont.Layout.RAQM)
    except Exception:
        return ImageFont.truetype(path, int(round(px)))

BLUE = (31, 111, 235)
TXT = (20, 24, 31)
SUB = (95, 104, 118)
LINE = (227, 232, 239)
SIDE = (244, 247, 252)
ACTIVE = (229, 238, 253)
OK = (26, 140, 80)
OKBG = (231, 245, 236)
SW, SH = 210, 500  # sidebar at 100 %
logo = Image.open(os.path.join(root, "data/512.png")).convert("RGBA")
STEPS = [("স্বাগতম", "Welcome"), ("অপশন", "Options"), ("ইনস্টল", "Install"), ("শেষ", "Finish")]
DIGITS = "১২৩৪"

def sidebar(step, s):
    W, H = int(round(SW * s)), int(round(SH * s))
    # 3x supersampling for smooth circles and text
    k = 3
    im = Image.new("RGB", (W * k, H * k), SIDE)
    d = ImageDraw.Draw(im)
    S = s * k
    d.line([(W * k - k, 0), (W * k - k, H * k)], fill=LINE, width=max(1, int(S)))
    lg = logo.resize((int(44 * S), int(44 * S)), Image.LANCZOS)
    im.paste(lg, (int(22 * S), int(26 * S)), lg)
    d.text((76 * S, 26 * S), "মাত্রা-কী", font=font(TIRO, 20 * S), fill=TXT)
    d.text((77 * S, 53 * S), "MatraKi Keyboard", font=font(LATIN, 11 * S), fill=SUB)
    y = 108 * S
    for i, (bn, en) in enumerate(STEPS):
        act, done = i == step, i < step
        if act:
            d.rounded_rectangle([14 * S, y - 7 * S, (SW - 14) * S, y + 35 * S], radius=int(10 * S), fill=ACTIVE)
        cx, cy = 36 * S, y + 14 * S
        r = 11 * S
        if act or done:
            d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=BLUE)
        else:
            d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(255, 255, 255), outline=LINE, width=int(2 * S))
        if done:
            # tick drawn as lines (no font dependency)
            w = max(1, int(2.2 * S))
            d.line([(cx - 5 * S, cy + 0.5 * S), (cx - 1.5 * S, cy + 4 * S), (cx + 5.5 * S, cy - 4 * S)], fill=(255, 255, 255), width=w, joint="curve")
        else:
            d.text((cx, cy + 1 * S), DIGITS[i], font=font(TIRO, 12 * S), fill=(255, 255, 255) if act else SUB, anchor="mm")
        d.text((56 * S, y - 4 * S), bn, font=font(TIRO, 15 * S), fill=TXT if act else SUB)
        d.text((56 * S, y + 17 * S), en, font=font(LATIN, 9 * S), fill=SUB)
        y += 52 * S
    return im.resize((W, H), Image.LANCZOS)

def footer(im, s):
    """Version line (Latin only: no shaping needed)."""
    d = ImageDraw.Draw(im)
    d.text((22 * s, (SH - 34) * s), f"v{ver} · GPL-3.0 · free", font=font(LATIN, 9 * s), fill=SUB)
    return im

def tick(s):
    k = 3
    n = int(round(72 * s))
    im = Image.new("RGB", (n * k, n * k), (255, 255, 255))
    d = ImageDraw.Draw(im)
    N = n * k
    d.ellipse([0, 0, N - 1, N - 1], fill=OKBG)
    w = max(2, int(N * 0.07))
    d.line([(N * 0.30, N * 0.52), (N * 0.44, N * 0.66), (N * 0.71, N * 0.36)], fill=OK, width=w, joint="curve")
    return im.resize((n, n), Image.LANCZOS)

def dot(s):
    k = 4
    n = int(round(10 * s))
    im = Image.new("RGB", (n * k, n * k), (255, 255, 255))
    d = ImageDraw.Draw(im)
    m = n * k * 0.15
    d.ellipse([m, m, n * k - m, n * k - m], fill=BLUE)
    return im.resize((n, n), Image.LANCZOS)

SCALES = (100, 125, 150, 175, 200)
if PNG_MODE:
    for pct in SCALES:
        s = pct / 100.0
        for st in range(4):
            sidebar(st, s).save(os.path.join(out, f"sidebar{st + 1}-{pct}.png"), optimize=True)
        tick(s).save(os.path.join(out, f"tick-{pct}.png"), optimize=True)
        dot(s).save(os.path.join(out, f"dot-{pct}.png"), optimize=True)
    print("png ->", out)
    sys.exit(0)

for pct in SCALES:
    s = pct / 100.0
    for st in range(4):
        src = os.path.join(ART, f"sidebar{st + 1}-{pct}.png")
        im = Image.open(src).convert("RGB") if os.path.exists(src) else sidebar(st, s)
        footer(im, s).save(os.path.join(out, f"sidebar{st + 1}-{pct}.bmp"))
    for name, fn in (("tick", tick), ("dot", dot)):
        src = os.path.join(ART, f"{name}-{pct}.png")
        im = Image.open(src).convert("RGB") if os.path.exists(src) else fn(s)
        im.save(os.path.join(out, f"{name}-{pct}.bmp"))
prev = Image.new("RGB", (SW * 4 + 50, SH + 20), (200, 205, 210))
for st in range(4):
    prev.paste(Image.open(os.path.join(out, f"sidebar{st + 1}-100.bmp")), (10 + st * (SW + 10), 10))
prev.save(os.path.join(out, "preview-sidebars.png"))
print("art ->", out)
