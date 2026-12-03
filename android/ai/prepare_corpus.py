#!/usr/bin/env python3
"""MatraKi AI: build the training corpus (Bangla primary + some English).

Sources (openly licensed, CC BY-SA 4.0 / GFDL, see MODEL.md):
  * Bangla Wikipedia  : https://huggingface.co/datasets/wikimedia/wikipedia  config 20231101.bn  (train-00001-of-00002.parquet)
  * Simple English Wikipedia : same dataset, config 20231101.simple
Usage:
  curl -L -o data/bn1.parquet https://huggingface.co/datasets/wikimedia/wikipedia/resolve/main/20231101.bn/train-00001-of-00002.parquet
  curl -L -o data/simple.parquet https://huggingface.co/datasets/wikimedia/wikipedia/resolve/main/20231101.simple/train-00000-of-00001.parquet
  python3 prepare_corpus.py data out   # writes out/train.txt, out/valid.txt (one sentence per line)
"""
import re, sys, random, unicodedata
import pyarrow.parquet as pq

BN_MB, EN_MB = 30, 6
src, out = sys.argv[1], sys.argv[2]
BN = re.compile(r'[\u0980-\u09FF]')
SENT = re.compile(r'(?<=[।?!])\s+|(?<=[.?!])\s+(?=[A-Z\u0980-\u09FF])')
JUNK = re.compile(r'\(\s*\)|\[\d+\]|https?://\S+')

def sentences(path, bangla):
    t = pq.read_table(path, columns=['text'])
    for doc in t.column('text').to_pylist():
        for para in doc.split('\n'):
            para = JUNK.sub('', para).strip()
            if len(para) < 30: continue             # headings, category lines, list stubs
            for s in SENT.split(para):
                s = unicodedata.normalize('NFC', re.sub(r'\s+', ' ', s)).strip()
                if len(s) < 12 or len(s) > 400: continue
                nb = len(BN.findall(s))
                if bangla and nb < 0.6 * len(s.replace(' ', '')): continue
                if not bangla:
                    if nb: continue
                    s = s.lower()
                    if not re.fullmatch(r"[a-z0-9 ,.'\"?!:;()\-%&$/]+", s): continue
                yield s

random.seed(7)
lines = []
for path, bangla, mb in ((f'{src}/bn1.parquet', True, BN_MB), (f'{src}/simple.parquet', False, EN_MB)):
    size = 0
    for s in sentences(path, bangla):
        lines.append(s); size += len(s.encode()) + 1
        if size > mb * 1_000_000: break
    print(path, 'MB', round(size / 1e6, 1))
random.shuffle(lines)
nv = len(lines) // 50
open(f'{out}/valid.txt', 'w').write('\n'.join(lines[:nv]) + '\n')
open(f'{out}/train.txt', 'w').write('\n'.join(lines[nv:]) + '\n')
print('sentences', len(lines), 'valid', nv)
