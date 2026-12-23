"""rectrain.py NAME CHANNELS WIDTH STEPS RATE [FROM]: the network that reads a row of a page. Lines: recpool.py's, in rpool/; those it is measured by: rval."""
import sys, os, glob, json, time, math, numpy as np, torch, torch.nn.functional as F
from nets import Rec; import recgen, gen
name, chans, t, steps, lr = sys.argv[1], tuple(int(x) for x in sys.argv[2].split(',')), int(sys.argv[3]), int(sys.argv[4]), float(sys.argv[5]); init = sys.argv[6] if len(sys.argv) > 6 else None
B = 32; N = len(recgen.CH) + 1; torch.manual_seed(1); rng = np.random.default_rng(int(time.time())); D = gen.HOME + '/rpool'
net = Rec(N, chans, t)
if init: net.load_state_dict(torch.load(init)['w'])
net = net.to(memory_format=torch.channels_last); ema = {k: v.detach().clone().float() for k, v in net.state_dict().items()}; opt = torch.optim.AdamW(net.parameters(), lr, weight_decay=1e-3, betas=(.9, .99))
def load(f):
    m = json.load(open(f + '.json')); x = np.load(f + '.x.npy', mmap_mode='r'); o = np.concatenate([[0], np.cumsum(m['w'])]); return x, o, m['w'], [[recgen.IDX[c] for c in y] for y in m['y']], m['y']
def batches(files):
    P = [load(f) for f in files]; I = [(k, i) for k, p in enumerate(P) for i in range(len(p[2]))]; rng.shuffle(I)
    for s in range(0, len(I) - 2047, 2048):                                          # lines of like width together
        c = sorted(I[s:s + 2048], key=lambda q: P[q[0]][2][q[1]]); q = [c[j:j + B] for j in range(0, len(c), B)]; rng.shuffle(q)
        for b in q: yield P, b
def tensor(P, b):
    w = max(P[k][2][i] for k, i in b); w = (w + 15) // 8 * 8; x = np.zeros((len(b), 1, 56, w), np.float32); L = []
    for j, (k, i) in enumerate(b):
        p = P[k]; a = p[0][:, p[1][i]:p[1][i] + p[2][i]]; x[j, 0, :, w - a.shape[1]:] = a; L.append(p[3][i])      # the right end is where reading begins
    return torch.from_numpy(x / 255), L, [min(w // 2, P[k][2][i] // 2 + 3) for k, i in b]
def lev(a, b):
    p = list(range(len(b) + 1))
    for i, c in enumerate(a, 1):
        q = [i]
        for j, d in enumerate(b, 1): q.append(min(p[j] + 1, q[-1] + 1, p[j - 1] + (c != d)))
        p = q
    return p[-1]
def val(w, f=gen.HOME + '/rval'):
    m = Rec(N, chans, t); m.load_state_dict(w); m = m.eval().to(memory_format=torch.channels_last); P = [load(f)]; I = sorted([(0, i) for i in range(len(P[0][2]))], key=lambda q: P[0][2][q[1]]); e = n = ok = 0
    with torch.no_grad():
        for j in range(0, len(I), B):
            b = I[j:j + B]; x, L, T = tensor(P, b)
            with torch.autocast('cpu', dtype=torch.bfloat16): z = m(((x - .15) * 3).to(memory_format=torch.channels_last))
            z = z.float().argmax(1).numpy()
            for r, l, T1 in zip(z, L, T):
                g = [c for i, c in enumerate(r) if c and (i == 0 or c != r[i - 1])]; sp = recgen.IDX[' ']; g = [c for c in g if c != sp]; l = [c for c in l if c != sp]; d = lev(g, l); e += d; n += len(l); ok += d == 0
    return e / n, ok / len(I)
i = 0; t0 = time.time(); acc = []; bad = 0
while i < steps:
    files = sorted(f[:-6] for f in glob.glob(D + '/*.x.npy'))
    for P, b in batches(files):
        x, L, T = tensor(P, b); i += 1
        for g in opt.param_groups: g['lr'] = lr * min(1, i / 300) * (.02 + .98 * .5 * (1 + math.cos(math.pi * i / steps)))
        with torch.autocast('cpu', dtype=torch.bfloat16): z = net(((x - .15) * 3).to(memory_format=torch.channels_last))
        l = F.ctc_loss(z.float().permute(2, 0, 1).log_softmax(2), torch.tensor(sum(L, [])), torch.tensor(T), torch.tensor([len(y) for y in L]), zero_infinity=True)
        opt.zero_grad(set_to_none=True); l.backward(); torch.nn.utils.clip_grad_norm_(net.parameters(), 2.0); opt.step(); acc.append(l.item())
        with torch.no_grad():
            d = min(.999, (1 + i) / (10 + i))
            for k, v in net.state_dict().items(): ema[k].mul_(d).add_(v.float(), alpha=1 - d) if v.dtype.is_floating_point else ema[k].copy_(v)
        if i % 1000 == 0 or i == steps:
            w = {k: v.to(net.state_dict()[k].dtype) for k, v in ema.items()}; c, o = val(w); print('%6d  %.0f s  loss %.4f  letters wrong %.2f %%  lines right %.1f %%' % (i, time.time() - t0, np.mean(acc[-1000:]), 100 * c, 100 * o), flush=True); torch.save({'w': w, 'c': chans, 't': t, 'i': i}, f'{gen.HOME}/{name}.pt')
        if i >= steps: break
