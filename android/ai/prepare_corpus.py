#!/usr/bin/env python3
"""MatraKi AI v3.14: build the training corpus — everyday Bangla web text + conversational sentences + Wikipedia,
with some English. Writes out/train.txt, out/valid.txt (one sentence per line) and three held-out test sets.

Sources (see MODEL.md for licenses):
  * FineWeb-2 ben_Beng (HuggingFaceFW/fineweb-2, ODC-BY 1.0): data/ben_Beng/test/000_00000.parquet
      bn web text (news, blogs, forums, shops); Wikipedia URLs are dropped. The last 4 % of documents are held out.
  * Tatoeba Bangla + English sentences (CC BY 2.0 FR): per_language/{ben,eng}/..._sentences.tsv.bz2
      everyday conversational sentences; 600 Bangla sentences held out.
  * Bangla Wikipedia 20231101.bn and Simple English Wikipedia 20231101.simple (CC BY-SA 4.0), as in v3.13;
      every sentence of the v3.13 validation split (prev_valid.txt) is excluded so the v3.13 Wikipedia test set
      stays held out.
Usage:
  curl -L -o data/fw2_bn.parquet https://huggingface.co/datasets/HuggingFaceFW/fineweb-2/resolve/main/data/ben_Beng/test/000_00000.parquet
  curl -L -o data/ben.tsv.bz2 https://downloads.tatoeba.org/exports/per_language/ben/ben_sentences.tsv.bz2
  curl -L -o data/eng.tsv.bz2 https://downloads.tatoeba.org/exports/per_language/eng/eng_sentences.tsv.bz2
  (+ the two Wikipedia parquets of v3.13 as data/bn1.parquet, data/simple.parquet)
  python3 prepare_corpus.py data out [prev_valid.txt]
"""
import re, sys, random, unicodedata, bz2
import pyarrow.parquet as pq

WEB_MB, WIKI_MB, TAT_REP, WIKI_REP, EN_WIKI_MB, EN_TAT_MB = 160, 30, 4, 2, 6, 6
src, out = sys.argv[1], sys.argv[2]
prev = set(open(sys.argv[3], encoding='utf-8').read().split('\n')) if len(sys.argv) > 3 else set()
BN = re.compile(r'[\u0980-\u09FF]')
SENT = re.compile(r'(?<=[।?!])\s*|(?<=[.?!])\s+(?=[A-Z\u0980-\u09FF])')
JUNK = re.compile(r'\(\s*\)|\[\d+\]|https?://\S+|www\.\S+|\S+@\S+')
ENOK = re.compile(r"[a-z0-9 ,.'\"?!:;()\-%&$/]+")

def clean(s, bangla):
    s = unicodedata.normalize('NFC', re.sub(r'\s+', ' ', s)).strip()
    if len(s) < 8 or len(s) > 400: return None
    nb = len(BN.findall(s))
    if bangla:
        if nb < 0.6 * len(s.replace(' ', '')) or len(s.split()) < 2: return None
        return s
    if nb: return None
    s = s.lower()
    return s if ENOK.fullmatch(s) else None

def doc_sents(doc, bangla, minpara=30):
    for para in doc.split('\n'):
        para = JUNK.sub('', para).strip()
        if len(para) < minpara: continue
        for s in SENT.split(para):
            s = clean(s, bangla)
            if s: yield s

def take(gen, mb, seen):
    res, size = [], 0
    for s in gen:
        if s in seen or s in prev: continue
        seen.add(s); res.append(s); size += len(s.encode()) + 1
        if size > mb * 1e6: break
    return res

random.seed(7)
seen = set()
# --- FineWeb-2 Bangla web: split by document; last 4 % of documents -> web test pool
t = pq.read_table(f'{src}/fw2_bn.parquet', columns=['text', 'url'])
docs = [d for d, u in zip(t.column('text').to_pylist(), t.column('url').to_pylist()) if 'wikipedia.org' not in u]
del t
random.shuffle(docs)
ntest = len(docs) // 25
web_test = take((s for d in docs[:ntest] for s in doc_sents(d, True)), 3, set())
web = take((s for d in docs[ntest:] for s in doc_sents(d, True)), WEB_MB, seen)
del docs
# --- Tatoeba (conversational)
def tat(path, bangla):
    for line in bz2.open(path, 'rt', encoding='utf-8'):
        p = line.rstrip('\n').split('\t')
        if len(p) == 3:
            s = clean(p[2], bangla)
            if s: yield s
tb = sorted(set(tat(f'{src}/ben.tsv.bz2', True))); random.shuffle(tb)
chat_test, tb = tb[:600], tb[600:]
seen.update(chat_test)
te = list(set(tat(f'{src}/eng.tsv.bz2', False))); random.shuffle(te)
te = take(iter(te), EN_TAT_MB, seen)
# --- Wikipedia (as v3.13)
def wiki(path, bangla):
    t = pq.read_table(path, columns=['text'])
    for doc in t.column('text').to_pylist():
        yield from doc_sents(doc, bangla)
bw = take(wiki(f'{src}/bn1.parquet', True), WIKI_MB, seen)
ew = take(wiki(f'{src}/simple.parquet', False), EN_WIKI_MB, seen)

for name, l in (('web', web), ('tatoeba-bn', tb), ('tatoeba-en', te), ('wiki-bn', bw), ('wiki-en', ew)):
    print(name, len(l), 'MB %.1f' % (sum(len(s.encode()) + 1 for s in l) / 1e6))
lines = web + tb * TAT_REP + te + bw * WIKI_REP + ew
random.shuffle(lines)
nv = len(lines) // 100
open(f'{out}/valid.txt', 'w').write('\n'.join(lines[:nv]) + '\n')
open(f'{out}/train.txt', 'w').write('\n'.join(lines[nv:]) + '\n')
random.shuffle(web_test)
open(f'{out}/test_web_bn.txt', 'w').write('\n'.join(web_test) + '\n')
open(f'{out}/test_chat_bn.txt', 'w').write('\n'.join(chat_test) + '\n')
print('sentences', len(lines), 'valid', nv, 'web test pool', len(web_test), 'chat test', len(chat_test))
