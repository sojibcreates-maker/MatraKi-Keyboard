#!/usr/bin/env python3
"""MatraKi Keyboard Lite: copy the engine data the Lite build needs into
<out>, smaller: keyboard pictures (image0/image1, ~0.8 MB per fixed layout)
are dropped and JSON is written compact. Usage:

    prepare_data.py <repo>/data <out-dir>
"""
import json
import os
import sys

LAYOUTS = ["avrophonetic.json", "Probhat.json", "National_Jatiya.json", "Bijoy.json", "Unijoy.json"]
DATA = ["dictionary.json", "suffix.json", "autocorrect.json"]


def main():
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    total = 0
    for name in LAYOUTS + DATA:
        with open(os.path.join(src, name), encoding="utf-8") as f:
            obj = json.load(f)
        if name in LAYOUTS:
            info = obj.get("info", {}).get("layout", {})
            for k in ("image0", "image1"):
                info.pop(k, None)
            kind = obj.get("info", {}).get("type")
            want = "phonetic" if name == "avrophonetic.json" else "fixed"
            if kind != want:
                sys.exit(f"{name}: type {kind!r}, expected {want!r}")
        dst = os.path.join(out, name)
        with open(dst, "w", encoding="utf-8", newline="\n") as f:
            json.dump(obj, f, ensure_ascii=False, separators=(",", ":"))
        size = os.path.getsize(dst)
        total += size
        print(f"{name:24s} {size:>10,d} B")
    print(f"{'total':24s} {total:>10,d} B")


if __name__ == "__main__":
    main()
