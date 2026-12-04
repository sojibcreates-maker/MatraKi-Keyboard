#!/usr/bin/env python3
"""Train the MatraKi on-device language model (v3.14): a small GRU over SentencePiece small tokens.
Embedding 8000x320 (tied with the output layer) -> GRU(320 -> 704) -> Linear(704 -> 320) -> logits.
Usage: python3 train.py out [minutes]   (CPU, 2 threads; checkpoints out/ckpt.pt every 5 min and resumes from it;
writes out/lm.pt at the end)"""
import sys, time, math, os, random
import numpy as np, torch, torch.nn as nn, sentencepiece as spm

V, E, H = 8000, 320, 704
LR = 2e-3
class TinyLM(nn.Module):
    def __init__(s):
        super().__init__()
        s.emb = nn.Embedding(V, E); s.gru = nn.GRU(E, H, batch_first=True); s.proj = nn.Linear(H, E)
        s.bias = nn.Parameter(torch.zeros(V)); s.drop = nn.Dropout(0.1)
    def forward(s, x, h=None):
        y, h = s.gru(s.drop(s.emb(x)), h)
        return s.proj(s.drop(y)) @ s.emb.weight.t() + s.bias, h

def stream(sp, path):
    ids = []
    for line in open(path, encoding='utf-8'):
        line = line.strip()
        if line: ids.append(1); ids.extend(sp.encode(line))
    return np.array(ids, dtype=np.int16)

if __name__ == '__main__':
    out = sys.argv[1]; minutes = float(sys.argv[2]) if len(sys.argv) > 2 else 200
    torch.set_num_threads(2); torch.manual_seed(1); random.seed(1)
    sp = spm.SentencePieceProcessor(model_file=f'{out}/mtk.model'); assert sp.get_piece_size() == V
    if not os.path.exists(f'{out}/train.npy'):
        np.save(f'{out}/train.npy', stream(sp, f'{out}/train.txt')); np.save(f'{out}/valid.npy', stream(sp, f'{out}/valid.txt'))
    tr = torch.from_numpy(np.load(f'{out}/train.npy').astype(np.int64)); va = torch.from_numpy(np.load(f'{out}/valid.npy').astype(np.int64))
    print('train tokens', len(tr), 'valid tokens', len(va), flush=True)
    m = TinyLM(); print('params', sum(p.numel() for p in m.parameters()), flush=True)
    T, B = 64, 64
    opt = torch.optim.AdamW(m.parameters(), lr=LR, weight_decay=0.01)
    lossf = nn.CrossEntropyLoss()
    step, spent = 0, 0.0
    if os.path.exists(f'{out}/ckpt.pt'):
        ck = torch.load(f'{out}/ckpt.pt', weights_only=False); m.load_state_dict(ck['m']); opt.load_state_dict(ck['o']); step, spent = ck['step'], ck['spent']
        torch.manual_seed(step); print('resumed at step', step, 'min %.1f' % (spent / 60), flush=True)
    def evaluate(n=60):
        m.eval(); tot = 0; cnt = 0
        with torch.no_grad():
            for i in range(n):
                s = i * (len(va) - T - 1) // n
                x = va[s:s + T].unsqueeze(0); y = va[s + 1:s + T + 1].unsqueeze(0)
                lo, _ = m(x); tot += lossf(lo.view(-1, V), y.view(-1)).item() * T; cnt += T
        m.train(); return tot / cnt
    t0 = time.time() - spent; budget = minutes * 60; last_save = time.time()
    def save():
        torch.save({'m': m.state_dict(), 'o': opt.state_dict(), 'step': step, 'spent': time.time() - t0}, f'{out}/ckpt.tmp')
        os.replace(f'{out}/ckpt.tmp', f'{out}/ckpt.pt')
    while True:
        el = time.time() - t0
        if el > budget: break
        frac = el / budget
        for g in opt.param_groups: g['lr'] = LR * (0.05 + 0.95 * 0.5 * (1 + math.cos(math.pi * frac))) * min(1, (step + 1) / 300)
        idx = torch.randint(0, len(tr) - T - 1, (B,))
        x = torch.stack([tr[i:i + T] for i in idx]); y = torch.stack([tr[i + 1:i + T + 1] for i in idx])
        lo, _ = m(x); loss = lossf(lo.view(-1, V), y.view(-1))
        opt.zero_grad(); loss.backward(); nn.utils.clip_grad_norm_(m.parameters(), 1.0); opt.step(); step += 1
        if step % 100 == 0:
            print(f'step {step} {el/60:.1f} min loss {loss.item():.3f}', flush=True)
        if step % 1000 == 0:
            vl = evaluate(); print(f'  valid loss {vl:.3f} ppl {math.exp(vl):.1f}', flush=True)
        if time.time() - last_save > 300:
            save(); last_save = time.time()
    save()
    torch.save(m.state_dict(), f'{out}/lm.pt')
    vl = evaluate(200); print(f'FINAL steps {step} valid loss {vl:.3f} token-ppl {math.exp(vl):.1f}', flush=True)
    open(f'{out}/train.done', 'w').write(f'{step} {vl}\n')
