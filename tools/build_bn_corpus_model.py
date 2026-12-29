#!/usr/bin/env python3
"""Build data/bn-corpus-model.json and extend data/dictionary.json from Bangla Wikipedia.

MatraKi 1.5.0. Source: the Bangla Wikipedia articles dump (CC BY-SA 4.0,
https://dumps.wikimedia.org/bnwiki/latest/bnwiki-latest-pages-articles-multistream.xml.bz2).
The 1.5.0 data used the first 90 MB of the 2026-12-01 multistream dump
(58,513 articles, 13.4 million Bangla word tokens):

    curl -r 0-89999999 -o bnwiki.part.bz2 <dump url>
    python3 tools/build_bn_corpus_model.py bnwiki.part.bz2

Output (only counts are kept, no article text):
  * data/bn-corpus-model.json   unigrams (log2 frequency) + bigrams (top 8 followers, count >= 3)
  * data/dictionary.json        + Bangla words seen >= 20 times that the phonetic dictionary lacked
"""
import bz2, collections, json, math, re, sys
from multiprocessing import Pool

TPL = re.compile(r'\{\{[^{}]*\}\}')
REF = re.compile(r'<ref[^>]*/>|<ref[^>]*>.*?</ref>', re.S)
TAG = re.compile(r'<[^>]+>')
TBL = re.compile(r'\{\|.*?\|\}', re.S)
FILE = re.compile(r'\[\[(?:চিত্র|File|Image|ফাইল|বিষয়শ্রেণী|Category)[^\]]*\]\]', re.I)
LNK = re.compile(r'\[\[(?:[^\]|]*\|)?([^\]]*)\]\]')
EXT = re.compile(r'\[https?://[^\s\]]*\s?([^\]]*)\]')
ENT = re.compile(r'&[a-z]+;|&#\d+;')
SEG = re.compile(r'[^\u0980-\u09FF\u200C\u200D\s]+')  # punctuation / Latin ends a phrase
WORD = re.compile(r'[\u0980-\u09E3\u09F0-\u09FF\u200C\u200D]+')
SIGNS = tuple('\u09be\u09bf\u09c0\u09c1\u09c2\u09c7\u09c8\u09cb\u09cc\u09cd\u0981\u0982\u0983')
VALID = re.compile(r'^[\u0981-\u0983\u0985-\u098c\u098f\u0990\u0993-\u09a8\u09aa-\u09b0\u09b2\u09b6-\u09b9'
                   r'\u09bc-\u09c4\u09c7\u09c8\u09cb-\u09ce\u09d7\u09dc\u09dd\u09df\u200d]+$')


def unify(w):
    # The dictionary spells য় ড় ঢ় as one code point.
    return w.replace('\u09af\u09bc', '\u09df').replace('\u09a1\u09bc', '\u09dc').replace('\u09a2\u09bc', '\u09dd')


def articles(path):
    f = open(path, 'rb')
    d = bz2.BZ2Decompressor()
    data = b''
    while True:
        blk = f.read(1 << 20)
        if not blk:
            break
        while blk:
            try:
                data += d.decompress(blk)
            except EOFError:
                pass
            if d.eof:
                blk = d.unused_data
                d = bz2.BZ2Decompressor()
            else:
                blk = b''
        while True:
            s = data.find(b'<text')
            if s < 0:
                data = data[-10:]
                break
            e = data.find(b'</text>', s)
            if e < 0:
                data = data[s:]
                break
            t = data[data.find(b'>', s) + 1:e].decode('utf-8', 'ignore')
            data = data[e + 7:]
            if not t.startswith('#'):  # skip redirects
                yield t


def clean(t):
    t = REF.sub(' . ', t)
    for _ in range(4):
        n = TPL.sub(' . ', t)
        if n == t:
            break
        t = n
    t = TBL.sub(' . ', t)
    t = FILE.sub(' . ', t)
    t = LNK.sub(r'\1', t)
    t = EXT.sub(r'\1', t)
    return TAG.sub(' ', ENT.sub(' ', t)).replace('\n', ' . ')


def count(texts):
    uni, bi = collections.Counter(), collections.Counter()
    for text in texts:
        for seg in SEG.split(clean(text)):
            ws = [unify(w.replace('\u200c', '').strip('\u200d')) for w in WORD.findall(seg)]
            ws = [w for w in ws if w and not w.startswith(SIGNS)]
            uni.update(ws)
            bi.update(zip(ws, ws[1:]))
    return uni, bi


def batches(path, n=1500):
    buf = []
    for a in articles(path):
        buf.append(a)
        if len(buf) >= n:
            yield buf
            buf = []
    if buf:
        yield buf


def main(path):
    U, B = collections.Counter(), collections.Counter()
    with Pool() as pool:
        for u, b in pool.imap_unordered(count, batches(path)):
            U.update(u)
            B.update(b)
    top = {w: c for w, c in U.most_common(80000) if c >= 5 and (1 < len(w) <= 24) and VALID.match(w)}
    ctx = collections.defaultdict(list)
    for (a, b), c in B.items():
        if c >= 3 and a in top and b in top:
            ctx[a].append((c, b))
    bigrams = {}
    for a, lst in ctx.items():
        lst.sort(reverse=True)
        bigrams[a] = {b: c for c, b in lst[:8]}
    unigrams = {w: max(1, int(round(math.log2(c)))) for w, c in top.items()}
    model = {
        "name": "MatraKi Bangla corpus model", "version": "1.5.0",
        "source": "Bangla Wikipedia (bnwiki) articles dump of 2026-12-01, first 58,513 articles, 13.4 million Bangla word tokens",
        "license": "CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/) - derived word/bigram counts of Wikipedia text; attribution: Wikipedia contributors",
        "generator": "tools/build_bn_corpus_model.py",
        "stats": {"unigrams": len(unigrams), "bigram_contexts": len(bigrams),
                  "bigram_pairs": sum(len(v) for v in bigrams.values())},
        "unigrams": unigrams, "bigrams": bigrams,
    }
    with open('data/bn-corpus-model.json', 'w', encoding='utf-8') as f:
        json.dump(model, f, ensure_ascii=False, separators=(',', ':'))
    d = json.load(open('data/dictionary.json', encoding='utf-8'))
    first = {}
    for k, lst in d.items():
        for w in lst:
            first.setdefault(w[0], k)
    have = {w for lst in d.values() for w in lst}
    added = 0
    for w, c in U.most_common():
        if c < 20:
            break
        if w in have or len(w) < 2 or not VALID.match(w) or w[0] not in first:
            continue
        d[first[w[0]]].append(w)
        have.add(w)
        added += 1
    with open('data/dictionary.json', 'w', encoding='utf-8') as f:
        json.dump(d, f, ensure_ascii=False, separators=(',', ':'))
    print(model["stats"], "dictionary +", added, "=", sum(len(v) for v in d.values()))


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else 'bnwiki.part.bz2')
