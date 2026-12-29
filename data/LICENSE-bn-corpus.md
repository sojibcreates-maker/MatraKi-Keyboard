# data/bn-corpus-model.json and the 1.5.0 dictionary additions

`data/bn-corpus-model.json` (Bangla word frequencies and next-word pairs) and the
19,854 words added to `data/dictionary.json` in MatraKi 1.5.0 are statistics derived
from the text of the **Bangla Wikipedia** (articles dump of 2026-12-01,
<https://dumps.wikimedia.org/bnwiki/>), written by the Wikipedia contributors.

Wikipedia text is licensed under the **Creative Commons Attribution-ShareAlike 4.0
International License** (CC BY-SA 4.0, <https://creativecommons.org/licenses/by-sa/4.0/>).
These derived data files are made available under the same license (CC BY-SA 4.0).
No article text is included — only word counts and word-pair counts.

Attribution: "Word statistics from Bangla Wikipedia, © Wikipedia contributors, CC BY-SA 4.0".

Rebuild: `tools/build_bn_corpus_model.py` (see its header for the exact source and steps).
