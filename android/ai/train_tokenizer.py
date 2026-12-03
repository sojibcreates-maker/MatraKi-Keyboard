#!/usr/bin/env python3
"""Small-token (subword) tokenizer for MatraKi AI: SentencePiece BPE, 6000 pieces, no normalization
(text is NFC already, Bangla must stay byte-exact), whitespace-split so a piece never crosses words.
Usage: python3 train_tokenizer.py out/train.txt out/mtk   ->  out/mtk.model, out/mtk.vocab"""
import sys, sentencepiece as spm
spm.SentencePieceTrainer.train(
    input=sys.argv[1], model_prefix=sys.argv[2], model_type='bpe', vocab_size=6000,
    character_coverage=0.9995, normalization_rule_name='identity', split_digits=True,
    input_sentence_size=600000, shuffle_input_sentence=True, max_sentencepiece_length=12,
    unk_id=0, bos_id=1, eos_id=2, pad_id=-1, num_threads=2)
