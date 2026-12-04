#!/usr/bin/env python3
"""Quantize the trained MatraKi LM to int8 (symmetric, one scale per row) and write the app asset.

Usage: python3 export.py out ../app/src/main/assets/matraki_lm.lm ../app/src/test/resources/lm_vectors.txt [weights.pt]
Asset format "MKLM" v1 (little-endian):
  header 16 ints: magic 0x4D4C4B4D, version 1, V, E, H, pieceBytes, unk, bos, eos, 0...
  int pieceOff[V+1], float score[V], byte type[V] (0 normal, 1 unknown, 2 control), UTF-8 piece bytes, pad to 4
  float sEmb[V], sIh[3H], sHh[3H], bIh[3H], bHh[3H], sP[E], bP[E], bOut[V]
  int8 emb[V*E], Wih[3H*E], Whh[3H*H], P[E*H]            (row-major; GRU gate order r, z, n as in PyTorch)
logits = emb . (P h + bP) + bOut   (the output layer is tied to the embedding)."""
import sys, struct, math, numpy as np, torch, sentencepiece as spm
sys.path.insert(0, __file__.rsplit('/', 1)[0])
from train import TinyLM, V, E, H

def q8(W):
    s = np.abs(W).max(1) / 127.0; s[s == 0] = 1e-8
    return np.clip(np.round(W / s[:, None]), -127, 127).astype(np.int8), s.astype(np.float32)

class QModel:
    """numpy mirror of the Kotlin inference (dequantized int8 weights, float32 math)."""
    def __init__(s, m):
        g = lambda t: t.detach().numpy().astype(np.float32)
        s.qe, s.se = q8(g(m.emb.weight)); s.qih, s.sih = q8(g(m.gru.weight_ih_l0)); s.qhh, s.shh = q8(g(m.gru.weight_hh_l0))
        s.qp, s.sp = q8(g(m.proj.weight)); s.bih = g(m.gru.bias_ih_l0); s.bhh = g(m.gru.bias_hh_l0); s.bp = g(m.proj.bias); s.bo = g(m.bias)
        s.emb = s.qe.astype(np.float32) * s.se[:, None]; s.wih = s.qih.astype(np.float32) * s.sih[:, None]
        s.whh = s.qhh.astype(np.float32) * s.shh[:, None]; s.wp = s.qp.astype(np.float32) * s.sp[:, None]
    def step(s, tok, h):
        x = s.emb[tok]; gi = s.wih @ x + s.bih; gh = s.whh @ h + s.bhh
        r = 1 / (1 + np.exp(-(gi[:H] + gh[:H]))); z = 1 / (1 + np.exp(-(gi[H:2*H] + gh[H:2*H])))
        n = np.tanh(gi[2*H:] + r * gh[2*H:]); return (1 - z) * n + z * h
    def logp(s, h):
        lo = s.emb @ (s.wp @ h + s.bp) + s.bo; mx = lo.max(); return lo - mx - math.log(np.exp(lo - mx).sum())

if __name__ == '__main__':
    out, dst, vec = sys.argv[1:4]
    import os
    src = sys.argv[4] if len(sys.argv) > 4 else f'{out}/lm.pt'   # or a training checkpoint (out/ckpt.pt)
    sd = torch.load(src); sd = sd['m'] if 'm' in sd else sd
    m = TinyLM(); m.load_state_dict(sd); m.eval()
    sp = spm.SentencePieceProcessor(model_file=f'{out}/mtk.model')
    qm = QModel(m)
    pieces = [sp.id_to_piece(i).encode('utf-8') for i in range(V)]
    types = [1 if sp.is_unknown(i) else 2 if sp.is_control(i) else 0 for i in range(V)]
    off = [0]
    for p in pieces: off.append(off[-1] + len(p))
    with open(dst, 'wb') as f:
        f.write(struct.pack('<16i', 0x4D4C4B4D, 1, V, E, H, off[-1], sp.unk_id(), sp.bos_id(), sp.eos_id(), 0, 0, 0, 0, 0, 0, 0))
        f.write(np.array(off, '<i4').tobytes()); f.write(np.array([sp.get_score(i) for i in range(V)], '<f4').tobytes())
        f.write(bytes(types)); blob = b''.join(pieces); f.write(blob)
        f.write(b'\0' * ((-(V + len(blob))) % 4))
        for a in (qm.se, qm.sih, qm.shh, qm.bih, qm.bhh, qm.sp, qm.bp, qm.bo): f.write(a.astype('<f4').tobytes())
        for a in (qm.qe, qm.qih, qm.qhh, qm.qp): f.write(a.tobytes())
    # parity vectors for the Kotlin unit test: tokenization + top-5 next tokens after each sentence
    sents = ['আমি তোমাকে ভালোবাসি', 'বাংলাদেশের রাজধানী ঢাকা', 'আজ আবহাওয়া খুব ভালো', 'how are you doing', 'রবীন্দ্রনাথ ঠাকুর একজন বিখ্যাত']
    with open(vec, 'w', encoding='utf-8') as f:
        for s_ in sents:
            ids = sp.encode(s_); h = np.zeros(H, np.float32)
            for t in [sp.bos_id()] + ids: h = qm.step(t, h)
            lp = qm.logp(h); top = np.argsort(-lp)[:5]
            f.write(s_ + '\t' + ' '.join(map(str, ids)) + '\t' + ' '.join(f'{t}:{lp[t]:.5f}' for t in top) + '\n')
    # token perplexity float vs int8 on the validation stream
    va = np.load(f'{out}/valid.npy').astype(np.int64)
    def ppl(fwd, n=6000):
        tot = 0.0; h = None; cnt = 0
        for i in range(n):
            t, y = int(va[i]), int(va[i + 1])
            if t == 1: h = np.zeros(H, np.float32)   # each sentence starts from a fresh state, as in the keyboard
            if h is None: continue
            h, lp = fwd(t, h); tot -= lp[y]; cnt += 1
        return math.exp(tot / cnt)
    def fq(t, h):
        h = qm.step(t, h); return h, qm.logp(h)
    with torch.no_grad():
        def ff(t, h):
            y, hh = m.gru(m.emb(torch.tensor([[t]])), torch.tensor(h).view(1, 1, H))
            lo = (m.proj(y) @ m.emb.weight.t() + m.bias).view(-1)
            return hh.view(-1).numpy(), torch.log_softmax(lo, 0).numpy()
        print('token perplexity (6000 valid tokens): float %.1f  int8 %.1f' % (ppl(ff), ppl(fq)))
    import os; print('asset bytes', os.path.getsize(dst))
