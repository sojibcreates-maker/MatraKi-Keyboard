#!/usr/bin/env python3
"""MatraKi Daily Self-Training AI Daemon.

Automatically consolidates the user's real-time typing memory
(user-ai-memory.json), custom snippets, and updated dictionaries into the
multi-million-parameter MatraKi AI language model, then installs the
freshly trained model for immediate use.
"""

import datetime
import json
import os
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA_DIR = os.path.join(ROOT, "data")
USER_DIR = os.path.expanduser("~/.local/share/matraki-keyboard")
USER_MEMORY = os.path.join(USER_DIR, "user-ai-memory.json")
LOG_FILE = os.path.join(USER_DIR, "ai-training.log")
TRAIN_SCRIPT = os.path.join(ROOT, "tools", "train_matraki_ai.py")


def main():
    os.makedirs(USER_DIR, exist_ok=True)
    ts = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")

    # 1. Run core bilingual AI training
    proc = subprocess.run(
        [sys.executable, TRAIN_SCRIPT],
        cwd=ROOT,
        capture_output=True,
        text=True,
    )

    # 2. Merge user's personal online-learned memory on top of phonetic-next-word.json
    next_word_path = os.path.join(DATA_DIR, "phonetic-next-word.json")
    merged_user_keys = 0
    if os.path.exists(USER_MEMORY) and os.path.exists(next_word_path):
        try:
            with open(USER_MEMORY, "r", encoding="utf-8") as f:
                umem = json.load(f)
            with open(next_word_path, "r", encoding="utf-8") as f:
                bg = json.load(f)
            for w1, nxt in umem.items():
                if not isinstance(nxt, dict):
                    continue
                target = bg.setdefault(w1, {})
                for w2, wt in nxt.items():
                    target[w2] = max(int(target.get(w2, 0)), int(wt) * 10)
                merged_user_keys += 1
            with open(next_word_path, "w", encoding="utf-8") as f:
                json.dump(bg, f, ensure_ascii=False, separators=(",", ":"))
        except Exception as exc:
            with open(LOG_FILE, "a", encoding="utf-8") as lf:
                lf.write(f"[{ts}] warning merging user memory: {exc}\n")

    # 3. Deploy updated AI model files to user's active MatraKi data directory
    for fname in ("ai-language-model.json", "ai-language-model-shard2.json", "phonetic-next-word.json"):
        src = os.path.join(DATA_DIR, fname)
        if os.path.exists(src):
            shutil.copy2(src, os.path.join(USER_DIR, fname))

    # 4. Append training report to log
    with open(LOG_FILE, "a", encoding="utf-8") as lf:
        lf.write(f"=== [{ts}] Daily AI Self-Train (exit={proc.returncode}, user_keys={merged_user_keys}) ===\n")
        if proc.stdout:
            lf.write(proc.stdout.strip() + "\n")
        if proc.stderr:
            lf.write("STDERR: " + proc.stderr.strip() + "\n")

    print(f"[{ts}] Daily AI self-training completed (exit={proc.returncode}, user_keys={merged_user_keys}).")
    return proc.returncode


if __name__ == "__main__":
    raise SystemExit(main())
