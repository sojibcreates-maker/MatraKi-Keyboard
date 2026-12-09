# «মাত্রাকি এআই» — MatraKi's on-device language model (v3.23; first shipped in v3.13)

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

## Model (v3.23)

* **Tokenizer:** SentencePiece **BPE, 8,000 pieces** ("small tokens"), identity normalization (Bangla stays
  byte-exact), whitespace-split pieces, digits split, trained on the v3.18 corpus (`train_tokenizer.py`,
  `tokenizer/mtk.model` / `tokenizer/mtk.vocab`). The Kotlin encoder (`MtkTokenizer`) reproduces SentencePiece's
  merges (checked in `AiTest` against `lm_vectors.txt`).
* **Network:** embedding 8000×512 (tied with the output layer) → GRU 512→1024 → linear 1024→512 → logits.
  **9,353,536 parameters** (v3.18–v3.22: 4,960,512 with 320/704; v3.13: 2,380,144).
* **Quantization:** symmetric int8 with one float scale per row for every matrix; biases float32. Int8 costs
  nothing measurable: token perplexity 93.1 float vs 93.1 int8 (fresh state per sentence, 6,000 validation tokens).
* **Asset:** `app/src/main/assets/matraki_lm.lm`, **9,637,820 bytes** (v3.18–v3.22: 5,230,012; same "MKLM" v1
  format and loader as v3.13, sizes read from the header, no app code change), stored uncompressed in the APK and
  memory-mapped; APK grows by about 4.4 MB.

## Data and licenses

| Source | Used | License |
|---|---|---|
| [FineWeb-2](https://huggingface.co/datasets/HuggingFaceFW/fineweb-2) `ben_Beng`, file `data/ben_Beng/test/000_00000.parquet` (Bangla web: news, blogs, forums, shops; Wikipedia URLs dropped) | 160 MB of cleaned sentences (737,939); the last 4 % of documents held out for the web test set | ODC-BY 1.0 (and the terms of the original web pages / Common Crawl) |
| [Tatoeba](https://tatoeba.org) Bangla + English sentence exports (`ben_sentences.tsv.bz2`, `eng_sentences.tsv.bz2`) | everyday conversational sentences: 15,077 Bangla (×4 in the mix) and 6 MB English; 600 Bangla sentences held out | CC BY 2.0 FR (Tatoeba contributors) |
| Bangla Wikipedia, dump 2023-11-01, via [wikimedia/wikipedia](https://huggingface.co/datasets/wikimedia/wikipedia) `20231101.bn`, `train-00001-of-00002.parquet` | 30 MB (119,551 sentences, ×2); every sentence of the v3.13 validation split excluded | CC BY-SA 4.0 / GFDL (Wikipedia contributors) |
| Simple English Wikipedia, same dataset, `20231101.simple` | 6 MB (74,213 sentences), lower-cased | CC BY-SA 4.0 / GFDL |

Cleaning (`prepare_corpus.py`): paragraphs ≥ 30 chars, sentences split on । ? ! . , 8–400 chars, Bangla lines
≥ 60 % Bangla letters and ≥ 2 words, English lines plain ASCII, links/emails/citation marks removed, NFC,
de-duplicated. 1 % held out for validation. Tokens: 26,788,153 train / 272,245 validation. The model weights are
derived from this text; no user data was used for training.

Test sets (none used in training or tuning): `eval/valid_sample.txt` (the v3.13 Wikipedia set: 300 Bangla + 80
English sentences, CC BY-SA 4.0), `eval/web_sample.txt` (300 sentences from held-out FineWeb-2 documents, ODC-BY),
`eval/chat_sample.txt` (400 held-out Tatoeba Bangla sentences, CC BY 2.0 FR). The blend weights in `AiBlend` were
refitted on a separate development sample (held-out web/chat/Wikipedia sentences, not the test sets):
bigram-rank prior 2.2 − 0.3·rank → 1.0 − 0.1·rank, completion position prior 0.45 → 0.15.

## Training

`train.py`: CPU only (2 cores, PyTorch 2.x), batch 64 × 64 tokens, AdamW (lr 2e-3, cosine to 5 %, warm-up 300,
weight decay 0.01), dropout 0.1, grad-clip 1.0, 450-minute wall-clock budget (checkpointed every 5 min and resumed
after sandbox restarts) → **15,136 steps ≈ 62 M tokens (≈ 2.3 epochs)**. Final validation token perplexity
**92.0** (64-token windows, `train_log.txt`); 93.1 with a fresh state at every sentence start as the keyboard uses
it. (Not comparable with v3.13's 61.9: different tokenizer and a much harder, mostly web validation set.)

**v3.23 ("big") training:** the v3.22 model (same corpus: 33.7 M train tokens of the sources below) was widened
net2wider-style to 512/1024 (old weights copied into the top-left block of every matrix, new rows/columns small noise,
so step 0 predicts like the small model), then trained 60 hours on CPU: AdamW peak lr 1e-3, 500 warm-up steps,
time-based cosine to 5 %, weight decay 0.01, dropout 0.1, batch 64 × 64 → **99,674 steps ≈ 408 M tokens**.
Final validation token perplexity **59.2** (64-token windows; v3.18: 92.0 on its own validation split).
The `AiBlend` weights are unchanged from v3.18.

Rebuild (from `ai/`, outputs in a scratch dir):

```sh
pip install torch --index-url https://download.pytorch.org/whl/cpu; pip install sentencepiece pyarrow numpy
mkdir -p data out
curl -L -o data/fw2_bn.parquet https://huggingface.co/datasets/HuggingFaceFW/fineweb-2/resolve/main/data/ben_Beng/test/000_00000.parquet
curl -L -o data/ben.tsv.bz2 https://downloads.tatoeba.org/exports/per_language/ben/ben_sentences.tsv.bz2
curl -L -o data/eng.tsv.bz2 https://downloads.tatoeba.org/exports/per_language/eng/eng_sentences.tsv.bz2
curl -L -o data/bn1.parquet https://huggingface.co/datasets/wikimedia/wikipedia/resolve/main/20231101.bn/train-00001-of-00002.parquet
curl -L -o data/simple.parquet https://huggingface.co/datasets/wikimedia/wikipedia/resolve/main/20231101.simple/train-00000-of-00001.parquet
python3 prepare_corpus.py data out [v3.13 valid.txt]
python3 train_tokenizer.py out/train.txt out/mtk
python3 train.py out 450
python3 export.py out ../app/src/main/assets/matraki_lm.lm ../app/src/test/resources/lm_vectors.txt
```

## Evaluation (honest numbers)

`AiEvalTest` (Kotlin, the code the keyboard runs), no personal learning, top-3 hit rate (top-1 in brackets).
"v3.12 dictionary" = the bigram list / prefix completions without any model.

| Test set | Task | v3.12 dictionary | v3.18 model | v3.22 model | **v3.23 model** |
|---|---|---|---|---|---|
| Chat (Tatoeba, 400) | Bangla next word | 12.3 % | 18.4 % (10.8) | 19.5 % (11.3) | **23.5 %** (13.7) |
| Chat | Bangla completion after 2 letters | 30.1 % | 41.8 % (25.3) | 42.8 % (26.2) | **45.1 %** (29.0) |
| Web (FineWeb-2, 300) | Bangla next word | 15.0 % | 18.8 % (10.6) | 19.2 % (11.0) | **22.6 %** (13.7) |
| Web | Bangla completion after 2 letters | 32.5 % | 43.6 % (27.6) | 44.1 % (28.7) | **44.9 %** (31.5) |
| Wikipedia (v3.13 set) | Bangla next word | 13.3 % | 24.6 % (15.5) | 25.3 % (15.6) | **28.0 %** (18.1) |
| Wikipedia | Bangla completion after 2 letters | 30.8 % | 43.3 % (29.0) | 44.0 % (29.7) | **45.6 %** (31.4) |
| Wikipedia | English next word | 19.5 % | 25.2 % (15.1) | 26.0 % (15.0) | **27.8 %** (17.1) |

v3.13 model (Wikipedia-only training), same sets, top-3: chat next 11.4 %, chat completion 33.4 %, web next 12.0 %,
web completion 35.0 %, Wikipedia next 25.2 %, Wikipedia completion 40.6 %, English next 26.0 %.

The v3.13 model was trained on Wikipedia only, so it did well on the Wikipedia set and worse than the plain
dictionary on everyday chat and web text. The v3.18 model gives up 0.6–0.8 points of next-word accuracy on
Wikipedia in exchange for large gains on chat and web text (what people actually type) and better completions everywhere.

Speed, v3.23 model (same eval): next-word request median **25–32 ms** (v3.18/v3.22: 14–16 ms), about 1.9× the
smaller model, matching its 1.9× parameter count; still on the suggestion worker thread.

Speed, v3.18 model (JVM 17, one thread, x86 sandbox): one model step + full softmax **2.5 ms** (v3.13: 1.2 ms); next-word request
median **13.5–15.7 ms** in the eval (p95 23.5–31.8 ms), 15.3 ms in `AiTest`; re-scoring 6 completion candidates
7.1 ms. ART on a phone is typically 2–3× slower; all model work stays on the suggestion worker thread and stale
work is dropped when a newer key arrives.

## Personal learning (on the phone only)

`AiPersonal`: counts of which small token followed which in text the user committed, decayed by 10 % every
400 learned words (tiny counts dropped), mixed into the model as a cache model:
p′(t | prev) = (1 − λ)·p_model(t) + λ·p_user(t | prev), λ = 0.6 · n/(n + 3) for a previous token seen n times.
Never learns in password, email/URL, number, no-suggestion or incognito fields. Stored as piece strings in
the app-private `ai_personal.txt` (survives model updates), included in the user's own backup file, wiped by
Settings › টাইপিং ও সাজেশন › «এআই-এর শেখা মুছুন» (and by «শেখা শব্দ মুছে ফেলুন»). Toggle: «মাত্রাকি এআই».

## Files

`prepare_corpus.py`, `train_tokenizer.py`, `train.py`, `export.py`, `tokenizer/`, `train_log.txt`,
`eval/valid_sample.txt`, `eval/web_sample.txt`, `eval/chat_sample.txt`, `fonts/subset_fonts.sh` (v3.13 font subsetting). Kotlin: `MatraAi.kt` (tokenizer,
int8 GRU, personal cache, facade), `TypingEngine.kt` (`AiBlend`), tests `AiTest.kt`, `AiEvalTest.kt`.
