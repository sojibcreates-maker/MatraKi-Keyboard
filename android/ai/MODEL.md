# «মাত্রাকি এআই» — MatraKi's on-device language model (v3.13)

A tiny language model that runs **inside the keyboard, offline**. No network, no native code, no TFLite:
pure Kotlin inference (`app/src/main/java/com/sojib/matraki/MatraAi.kt`). Nothing the user types ever leaves
the phone. The project stays open source (GPL-3.0); everything needed to rebuild the model is in this folder.

## What it does in the keyboard

| Use | Where | How it is blended |
|---|---|---|
| Next-word prediction | strip after a space | model words (greedy piece extension) + the dictionary's bigram list, ranked by model log-prob + bigram-rank prior (`AiBlend.next`); the user's own learned word pairs stay on top; model-only words must be dictionary words |
| Phrase completion (2–3 words) | one extra chip in the predictions | greedy continuation of the top word; shown only when the mean log-prob per piece > −1.6 and every word is a dictionary word |
| Word completion | strip while typing (Phonetic, English, Probhat and the other Bangla layouts) | the dictionary words after the auto-pick are re-ordered by position prior + model log-prob (`AiBlend.rerank`); the auto-pick (what space commits) never changes |
| Spell-check candidates | «✓ …» chips after a misspelt Bangla word | corrections re-ordered by how well they fit after the previous words |
| Voice N-best | each recognized utterance (Google recognizer alternatives) | + 0.8 × model log-prob per word of each alternative given the text before it (`AiBlend.voiceBonus`, inside `VoiceRank.pick`) |
| Personal learning | every committed word | see below |

All model work runs on the keyboard's suggestion worker thread; stale work is dropped when a newer key arrives.

## Model

* **Tokenizer:** SentencePiece **BPE, 6,000 pieces** ("small tokens"), identity normalization (Bangla stays
  byte-exact), whitespace-split pieces, digits split; 3,880 pieces contain Bangla letters, 2,048 Latin.
  `tokenizer/mtk.model` / `tokenizer/mtk.vocab`; Bangla averages ≈ 1.9 pieces per word. The Kotlin encoder
  (`MtkTokenizer`) reproduces SentencePiece's merges (checked in `AiTest`).
* **Network:** embedding 6000×256 (tied with the output layer) → GRU 256→384 → linear 384→256 → logits.
  **2,380,144 parameters.**
* **Quantization:** symmetric int8 with one float scale per row for every matrix (embedding, GRU input/hidden
  weights, projection); biases float32. Int8 costs nothing measurable: token perplexity 61.9 float vs 61.9 int8.
* **Asset:** `app/src/main/assets/matraki_lm.lm`, **2,562,824 bytes** (format in `export.py`), stored
  uncompressed in the APK (`noCompress "lm"`) and memory-mapped; weights are copied once into byte arrays
  (~2.4 MB heap) and released on `onTrimMemory`.

## Data and licenses

| Source | Used | License |
|---|---|---|
| Bangla Wikipedia, dump 2023-11-01, via [wikimedia/wikipedia](https://huggingface.co/datasets/wikimedia/wikipedia) `20231101.bn`, file `train-00001-of-00002.parquet` | first 30 MB of cleaned sentences | CC BY-SA 4.0 / GFDL (Wikipedia contributors) |
| Simple English Wikipedia, same dataset, `20231101.simple` | first 6 MB, lower-cased | CC BY-SA 4.0 / GFDL |

Cleaning (`prepare_corpus.py`): paragraphs ≥ 30 chars, split into sentences on । ? ! . , 12–400 chars, Bangla
lines ≥ 60 % Bangla letters, English lines plain ASCII; NFC. 197,133 sentences, 2 % held out for validation
(3,942 sentences). Tokens: 5,028,368 train / 103,132 validation. `eval/valid_sample.txt` is a random sample of
the held-out sentences (300 Bangla + 80 English) — Wikipedia text, CC BY-SA 4.0, attribution: Wikipedia
contributors. The model weights are derived from this text; no user data was used for training.

## Training

`train.py`: CPU only (2 cores, PyTorch 2.x), batch 64 × 64 tokens, AdamW (lr 3e-3, cosine to 5 %, warm-up 200,
weight decay 0.01), dropout 0.1, grad-clip 1.0, 75-minute wall-clock budget → **5,532 steps ≈ 22.7 M tokens
(≈ 4.5 epochs)**. Final validation token perplexity **76.6** (64-token windows, `train_log.txt`); **61.9** with
a fresh state at every sentence start as the keyboard uses it (`export.py`, 6,000 validation tokens).

Rebuild (from `matraki/ai`, outputs in a scratch dir):

```sh
pip install torch --index-url https://download.pytorch.org/whl/cpu; pip install sentencepiece pyarrow numpy
mkdir -p data out
curl -L -o data/bn1.parquet https://huggingface.co/datasets/wikimedia/wikipedia/resolve/main/20231101.bn/train-00001-of-00002.parquet
curl -L -o data/simple.parquet https://huggingface.co/datasets/wikimedia/wikipedia/resolve/main/20231101.simple/train-00000-of-00001.parquet
python3 prepare_corpus.py data out
python3 train_tokenizer.py out/train.txt out/mtk
python3 train.py out 75
python3 export.py out ../app/src/main/assets/matraki_lm.lm ../app/src/test/resources/lm_vectors.txt
```

## Evaluation (honest numbers)

`AiEvalTest` (Kotlin, the code the keyboard runs) on `eval/valid_sample.txt`, no personal learning:

| Task | n | v3.12 dictionary | model only | **v3.13 blend** |
|---|---|---|---|---|
| Bangla next word, top-1 | 2,664 | 7.3 % | 16.7 % | **16.8 %** |
| Bangla next word, top-3 | 2,664 | 13.3 % | 24.5 % | **25.2 %** |
| English next word, top-1 | 773 | 10.2 % | 14.9 % | **15.7 %** |
| English next word, top-3 | 773 | 19.5 % | 24.3 % | **26.0 %** |
| Bangla completion after 2 letters, top-1 | 1,952 | 9.9 % | – | **25.1 %** |
| Bangla completion after 2 letters, top-3 | 1,952 | 30.8 % | – | **40.6 %** |

"v3.12 dictionary" = the bigram list (`WordDict.next`) / prefix completions the keyboard showed before.
**Caveat:** the test sentences are held-out *Wikipedia* sentences — the same domain as the model's training
text, while the dictionary bigrams come from a different (general web/news) corpus. Real chat-style typing
will gain less; personal learning is meant to close that gap on the phone.

Speed (`AiTest`, JVM 17, one thread, x86 sandbox): one model step + full softmax **1.19 ms**; next-word request
median **7.7 ms** (eval: median 8.7 ms, p95 14.3 ms); re-scoring 6 completion candidates **9.0 ms** (cached
states make later keys in the same word cheaper). The target was < 15 ms per inference on a mid-range phone;
ART on a phone is typically 2–3× slower than this JVM, so the per-step cost should stay well under it, and
the work never runs on the UI thread.

## Personal learning (on the phone only)

`AiPersonal`: counts of which small token followed which in text the user committed, decayed by 10 % every
400 learned words (tiny counts dropped), mixed into the model as a cache model:
p′(t | prev) = (1 − λ)·p_model(t) + λ·p_user(t | prev), λ = 0.6 · n/(n + 3) for a previous token seen n times.
Never learns in password, email/URL, number, no-suggestion or incognito fields. Stored as piece strings in
the app-private `ai_personal.txt` (survives model updates), included in the user's own backup file, wiped by
Settings › টাইপিং ও সাজেশন › «এআই-এর শেখা মুছুন» (and by «শেখা শব্দ মুছে ফেলুন»). Toggle: «মাত্রাকি এআই».

## Files

`prepare_corpus.py`, `train_tokenizer.py`, `train.py`, `export.py`, `tokenizer/`, `train_log.txt`,
`eval/valid_sample.txt`, `fonts/subset_fonts.sh` (v3.13 font subsetting). Kotlin: `MatraAi.kt` (tokenizer,
int8 GRU, personal cache, facade), `TypingEngine.kt` (`AiBlend`), tests `AiTest.kt`, `AiEvalTest.kt`.
