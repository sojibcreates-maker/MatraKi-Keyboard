# Offline voice typing test clips

Three Bangla (bn_in) clips from the **FLEURS** test split
(https://huggingface.co/datasets/google/fleurs, `data/bn_in/audio/test.tar.gz`,
transcripts from `data/bn_in/test.tsv`), licensed **CC BY 4.0** by Google.
Converted from 32-bit float to 16 kHz mono 16-bit PCM WAV; audio otherwise unchanged.

`refs.tsv`: file name <TAB> reference transcript. Used by
`src/frontend/tests/OfflineAsrTest.cpp` (offline-asr-test) to print the
tinyasr transcript and a word error rate.
