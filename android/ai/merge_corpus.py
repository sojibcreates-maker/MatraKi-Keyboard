#!/usr/bin/env python3
"""v4.0: merges the Bangla Wikipedia corpus model (data/bn-corpus-model.json, CC BY-SA 4.0, attribution:
Wikipedia contributors) into the Android dictionary sources (app/src/dictsrc/bn_index.txt, bn_bigrams.txt).

* Unicode: the corpus model spells য় ড় ঢ় precomposed (U+09DF/DC/DD); the Android lists use base + nukta
  (U+09AF/U+09A1/U+09A2 + U+09BC), so corpus words are normalised first.
* Words: new words (Bangla letters only, >= 3 characters, log2 count >= 4, no wiki template junk) are appended
  to data/bn_words.txt ("word<TAB>count", the source PhoneticTest.buildIndex turns into dictsrc/bn_index.txt).
  Their count is set a little below what an existing word with the same corpus score has (ln(count+1) ~ 0.68*s + 1.0).
* Next words: corpus pairs are scaled to the existing bigram counts (median ratio ~8) and added to existing
  pairs (at most doubling them); new pairs are kept when the corpus saw them >= 6 times (count = max(80, 8c),
  80 = the binary floor, capped at 1500). New words' counts are capped at 1000: Wikipedia templates (taxonomy boxes,
  date pages) repeat a few words far more often than people type them.
Idempotent: it starts from the pre-merge lists saved in app/src/dictsrc/base/ (gitignored, created on the first run).
Then: gradle :app:testReleaseUnitTest --tests com.sojib.matraki.PhoneticTest (rewrites bn_index.txt), then
MATRAKI_GEN_DICT=1 gradle :app:testReleaseUnitTest --tests com.sojib.matraki.DictBinGen (rewrites the *.bin assets).
"""
import json, math, os, re, shutil, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ANDROID = os.path.dirname(HERE)
SRC = os.path.join(ANDROID, "app", "src", "dictsrc")
BASE = os.path.join(SRC, "base")
MODEL = os.path.join(os.path.dirname(ANDROID), "data", "bn-corpus-model.json")
JUNK = ("অঅ", "উইকি", "টেমপ্লেট", "বিষয়শ্রেণী", "তথ্যছক", "বাএ", "সংরা", "পরাপু")
BN_ONLY = re.compile(r"^[\u0985-\u09B9\u09CE\u09DC-\u09DF][\u0980-\u09FF]*$")
K = 8.0
CAP_WORD = 1000   # ln(1001) = 6.9: a common word, never a top one
CAP_PAIR = 1500   # a new pair never outranks the strong existing ones

def norm(w):
    return w.replace("\u09df", "\u09af\u09bc").replace("\u09dc", "\u09a1\u09bc").replace("\u09dd", "\u09a2\u09bc")

def main():
    os.makedirs(BASE, exist_ok=True)
    WORDS = os.path.join(ANDROID, "data", "bn_words.txt")
    if not os.path.exists(os.path.join(BASE, "bn_words.txt")): shutil.copy(WORDS, os.path.join(BASE, "bn_words.txt"))
    if not os.path.exists(os.path.join(BASE, "bn_bigrams.txt")): shutil.copy(os.path.join(SRC, "bn_bigrams.txt"), os.path.join(BASE, "bn_bigrams.txt"))
    m = json.load(open(MODEL, encoding="utf-8"))
    idx_lines = open(os.path.join(BASE, "bn_words.txt"), encoding="utf-8").read().splitlines()
    have = set(l.split("\t", 1)[0] for l in idx_lines)
    uni = {}
    for w, s in m["unigrams"].items():
        n = norm(w); uni[n] = max(uni.get(n, 0), s)
    added = []
    for w, s in sorted(uni.items(), key=lambda x: -x[1]):
        if w in have or s < 4 or len(w) < 3 or not BN_ONLY.match(w) or any(j in w for j in JUNK): continue
        if w.endswith("\u09cd"): continue  # ends in hasant: a broken token
        if len(w) < 5 and "\u09cd" in w and not any(v in w for v in "\u09be\u09bf\u09c0\u09c1\u09c2\u09c7\u09c8\u09cb\u09cc"): continue  # «র্থ», «ষ্ঠ»: pieces of ৪র্থ, ৬ষ্ঠ
        # capped: Wikipedia templates repeat a few words (taxonomy, dates) far more than people type them
        cnt = min(CAP_WORD, max(1, int(round(math.exp(0.68 * s + 1.0) - 1))))
        added.append(f"{w}\t{cnt}")
    with open(WORDS, "w", encoding="utf-8") as f:
        f.write("\n".join(idx_lines + added) + "\n")
    bg = {}
    order = []
    for l in open(os.path.join(BASE, "bn_bigrams.txt"), encoding="utf-8").read().splitlines():
        a, b, c = l.split("\t"); bg[(a, b)] = int(c); order.append((a, b))
    boosted = new = 0
    for a, foll in m["bigrams"].items():
        a = norm(a)
        if not BN_ONLY.match(a): continue
        for b, c in foll.items():
            b = norm(b)
            if not BN_ONLY.match(b): continue
            if (a, b) in bg: bg[(a, b)] += min(int(c * K), bg[(a, b)]); boosted += 1   # at most doubles a known pair
            elif c >= 6: bg[(a, b)] = min(CAP_PAIR, max(80, int(c * K))); order.append((a, b)); new += 1
    order.sort(key=lambda p: -bg[p])
    with open(os.path.join(SRC, "bn_bigrams.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(f"{a}\t{b}\t{bg[(a, b)]}" for a, b in order) + "\n")
    print(f"words: {len(idx_lines)} + {len(added)} new = {len(idx_lines) + len(added)}; bigram pairs boosted {boosted}, new {new}, total {len(order)}")

if __name__ == "__main__":
    sys.exit(main())
