"""train3.py OUT MINUTES FROM TO [INIT]: teaches the reader (nets.Reader3) with the rows of rows3.py ($ROWS/*.pkl) for so many minutes, the rate going from FROM to TO.
CHANS, DEPTH: its size. Several machines may each teach it from the same INIT with rows of their own: mean3.py makes one of what they learned."""
import sys, os, glob, time, math, pickle, random, threading, queue, re, numpy as np, cv2, torch, torch.nn.functional as F
import recgen; from nets import Reader3
HT = 48; NC = len(recgen.CH) + 1; IDX = recgen.IDX; cv2.setNumThreads(1); HALF = 'avx512_bf16' in open('/proc/cpuinfo').read()
def unpack(j, p): o = cv2.imdecode(np.frombuffer(j, np.uint8), 1); q = cv2.imdecode(np.frombuffer(p, np.uint8), 0); return o, q[:HT], q[HT:]
def stir(o, n, c, R):
    """Another picture of the same row: other colours, a little wider or narrower, a page that is missing, a strip that is hidden."""
    if R.random() < .5: o = np.clip((o.astype(np.float32) - 128) * R.uniform(.6, 1.25) + 128 + R.uniform(-30, 30) + np.float32([R.uniform(-15, 15) for _ in range(3)]), 0, 255).astype(np.uint8)
    if R.random() < .06: o = 255 - o
    if R.random() < .12: o = o[..., R.sample([0, 1, 2], 3)]
    if R.random() < .06: o = np.repeat(o.mean(2, keepdims=True).astype(np.uint8), 3, 2)
    if R.random() < .10: o = cv2.GaussianBlur(o, (0, 0), R.uniform(.4, 1.1))
    if R.random() < .12: o = np.clip(o + np.random.standard_normal(o.shape) * R.uniform(2, 11), 0, 255).astype(np.uint8)
    k = R.random()
    if k < .09: n = np.full_like(n, 255)
    elif k < .20: c = np.full_like(c, 255)
    elif k < .25: n = np.full_like(n, 255); c = np.full_like(c, 255)
    elif k < .29: o = np.full_like(o, R.randint(0, 255))
    if R.random() < .10: n = cv2.GaussianBlur(n, (0, 0), R.uniform(.4, .9))
    if R.random() < .06: c, n = n, c
    if R.random() < .7:
        s = R.uniform(.88, 1.12); w = max(16, int(round(o.shape[1] * s))); M = np.float32([[s, 0, 0], [0, 1, R.choice([0, 0, 0, -1, 1, -2, 2])]])
        o = cv2.warpAffine(o, M, (w, HT), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE); n = cv2.warpAffine(n, M, (w, HT), flags=cv2.INTER_LINEAR, borderValue=255); c = cv2.warpAffine(c, M, (w, HT), flags=cv2.INTER_LINEAR, borderValue=255)
    a = np.dstack([o, n, c])
    if R.random() < .12:
        for _ in range(R.choice([1, 1, 2])): x = R.randint(0, max(0, a.shape[1] - 8)); a[:, x:x + R.randint(3, 9)] = R.randint(0, 255)
    return a
def tens(xs):
    w = (max(x.shape[1] for x in xs) + 63) // 64 * 64; o = np.zeros((len(xs), HT, w, xs[0].shape[2]), np.float32)
    for i, x in enumerate(xs): o[i, :, :x.shape[1]] = x.astype(np.float32) / 127.5 - 1
    return torch.from_numpy(o.transpose(0, 3, 1, 2)).to(memory_format=torch.channels_last)
def logps(m, xs, bs=16):
    """What each row's places speak for: natural logarithms, places × classes."""
    m.eval(); out = [None] * len(xs); o = sorted(range(len(xs)), key=lambda i: xs[i].shape[1])
    with torch.no_grad(), torch.autocast('cpu', dtype=torch.bfloat16, enabled=HALF):
        for s in range(0, len(o), bs):
            b = o[s:s + bs]; z = m(tens([xs[i] for i in b])).float().log_softmax(2).numpy()
            for i, q in zip(b, z): out[i] = q[:max(1, -(-xs[i].shape[1] // 4))]
    return out
def greedy(p): a = p.argmax(1); return ''.join(recgen.CH[c - 1] for i, c in enumerate(a) if c and (i == 0 or a[i - 1] != c))[::-1]
def lev(a, b):
    p = list(range(len(b) + 1))
    for i, c in enumerate(a, 1):
        q = [i]
        for j, d in enumerate(b, 1): q.append(min(p[j] + 1, q[-1] + 1, p[j - 1] + (c != d)))
        p = q
    return p[-1]
bare = lambda s: re.sub(r'[^\u0621-\u064a0-9٠-٩L]', '', s)
def check(m, V):
    P = logps(m, [np.dstack(unpack(j, p)) for j, p, _, _ in V]); G = [bare(greedy(p)) for p in P]; Y = [bare(y) for _, _, y, _ in V]
    e = 100 * sum(lev(a, b) for a, b in zip(Y, G)) / sum(map(len, Y)); return e, 'letters wrong %.2f %%, rows right %.1f %%' % (e, 100 * np.mean([a == b for a, b in zip(Y, G)]))
def parts():
    """The rows at hand: those rows3.py made (r_*), and those the app's own code found (x_*: frames3.py, match3.py)."""
    f = sorted(glob.glob(os.environ['ROWS'] + '/*.pkl')); x = [q for q in f if os.path.basename(q).startswith('x_')]; return [q for q in f if q not in x], x
def kept(n):
    """Rows no one is taught with: the first parts' of those the app found, if there are any."""
    r, x = parts(); V = []
    for f in x[:4] or r[:1]: V += pickle.load(open(f, 'rb'))
    return V[:n]
def load(path):
    c = torch.load(path); m = Reader3(NC, *c['cfg']); m.load_state_dict({k: v.float() if v.dtype.is_floating_point else v for k, v in c['w'].items()}); return m
if __name__ == '__main__':
    out, minutes, A, Z = sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), float(sys.argv[4]); INIT = sys.argv[5] if len(sys.argv) > 5 else None; B = 32; seed = int(os.environ.get('SEED', '1')); rng = random.Random(seed); np.random.seed(seed); torch.manual_seed(1)
    torch.set_num_threads(int(os.environ.get('THREADS', '2'))); m = load(INIT) if INIT else Reader3(NC, tuple(int(v) for v in os.environ.get('CHANS', '40,80,144,256').split(',')), int(os.environ.get('DEPTH', '3'))); m = m.to(memory_format=torch.channels_last)
    W = sum(p.numel() for p in m.parameters()); ema = {k: v.detach().clone().float() for k, v in m.state_dict().items()}; opt = torch.optim.AdamW([{'params': [p for p in m.parameters() if p.dim() > 1], 'weight_decay': 1e-3}, {'params': [p for p in m.parameters() if p.dim() <= 1], 'weight_decay': 0.}], A, betas=(.9, .99))
    made, found = parts(); V = kept(600); made, found = (made, found[4:]) if found else (made[1:], []); Q = queue.Queue(32); torch.manual_seed(seed); print(f'{W} weights, {len(made)} and {len(found)} parts, half precision {HALF}', flush=True)
    def feed(R):
        while True:
            # two of three rows are such as the app itself found
            D = [r for f in R.sample(made, 1 if found else min(3, len(made))) for r in pickle.load(open(f, 'rb'))]; n = 2 * len(D)
            while found and n > 0: q = pickle.load(open(R.choice(found), 'rb')); D += q; n -= len(q)
            D = [r for r in D if r[3] <= 760]; R.shuffle(D)
            for s in range(0, len(D) - 1023, 1024):
                c = sorted(D[s:s + 1024], key=lambda r: r[3]); bs = [c[j:j + B] for j in range(0, 1024, B)]; R.shuffle(bs)
                for b in bs: Q.put(([stir(*unpack(j, p), R) for j, p, _, _ in b], [[IDX[c] for c in y][::-1] for _, _, y, _ in b]))
    for k in range(int(os.environ.get('FEED', '2'))): threading.Thread(target=feed, args=(random.Random(seed * 100 + k),), daemon=True).start()
    def mean(): return {k: v.to(m.state_dict()[k].dtype) for k, v in ema.items()}
    def save(i): torch.save({'w': {k: v.half() if v.dtype.is_floating_point and v.numel() > 1 else v for k, v in mean().items()}, 'cfg': m.cfg, 'steps': i}, out)
    t0 = time.time(); i = 0; acc = []; warm = int(os.environ.get('WARM', '150' if INIT else '400')); told = 0
    while time.time() - t0 < minutes * 60:
        X, L = Q.get(); i += 1; u = (time.time() - t0) / (minutes * 60); lr = min(1, i / warm) * (Z + (A - Z) * .5 * (1 + math.cos(math.pi * u)))
        for g in opt.param_groups: g['lr'] = lr
        m.train()
        with torch.autocast('cpu', dtype=torch.bfloat16, enabled=HALF): z, first = m(tens(X), True)
        T = torch.tensor([min(z.shape[1], -(-x.shape[1] // 4)) for x in X]); N = torch.tensor([len(y) for y in L]); Y = torch.tensor(sum(L, [])); ctc = lambda z: F.ctc_loss(z.float().transpose(0, 1).log_softmax(2), Y, T, N, zero_infinity=True)
        l = ctc(z); acc.append(l.item()); opt.zero_grad(set_to_none=True); (l * .7 + ctc(first) * .3).backward(); torch.nn.utils.clip_grad_norm_(m.parameters(), 2.); opt.step()
        if i % 2 == 0:
            with torch.no_grad():
                d = min(.998, (1 + i) / (10 + i))
                for k, v in m.state_dict().items(): ema[k].mul_(d).add_(v.float(), alpha=1 - d) if v.dtype.is_floating_point else ema[k].copy_(v)
        if time.time() - told > 300: told = time.time(); print('%6d %5.0f s  rate %.1e  loss %.3f  %d parts of 32 ready' % (i, time.time() - t0, lr, np.mean(acc[-300:]), Q.qsize()), flush=True)
    q = Reader3(NC, *m.cfg); q.load_state_dict(mean()); print('%6d steps, loss %.3f; never seen: %s' % (i, np.mean(acc[-300:]), check(q.to(memory_format=torch.channels_last), V)[1]), flush=True); save(i); os._exit(0)
