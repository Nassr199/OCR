"""train.py finder|closer NAME CHANNELS STEPS RATE [FROM]: the network that finds a picture's letters (it looks at half the size), or the one
that looks closer, by the line's own colours. Pictures: ring.py's; those it is measured by: val_finder.npy, val_closer.npy (a part of a ring kept aside)."""
import sys, os, glob, time, math, numpy as np, torch, torch.nn.functional as F
from nets import Net3, macs
which, name, chans, steps, lr = sys.argv[1], sys.argv[2], tuple(int(x) for x in sys.argv[3].split(',')), int(sys.argv[4]), float(sys.argv[5]); init = sys.argv[6] if len(sys.argv) > 6 else None
HOME = os.environ.get('LETTERS', '.'); finder = which == 'finder'; B = 24 if finder else 8; torch.manual_seed(1); rng = np.random.default_rng(int(time.time()))
net = Net3(chans)
if init: net.load_state_dict(torch.load(init)['w'])
net = net.to(memory_format=torch.channels_last); print(name, 'MAC per pixel %.0f, weights %d' % macs(net.eval()), flush=True); net.train()
ema = {k: v.detach().clone().float() for k, v in net.state_dict().items()}
opt = torch.optim.AdamW(net.parameters(), lr, weight_decay=1e-4, betas=(0.9, 0.99))
def parts():
    o = []
    for f in sorted(x for x in glob.glob(f'{HOME}/ring_{which}/p*.npy') if '.tmp.' not in x):
        try: o.append(np.load(f, mmap_mode='r'))
        except Exception: pass
    return o
V = np.load(f'{HOME}/val_{which}.npy')
def prep(a):
    a = torch.from_numpy(np.array(a)).permute(0, 3, 1, 2).float() / 255
    if finder: a = F.avg_pool2d(a, 2); a[:, :3] = (a[:, :3] * 255).round() / 255          # letters 12 to 31 high
    y, o, m = a[:, 3:4], a[:, 4:5], a[:, 5:6]; y = (y - m).clamp(0, 1); return a[:, :3], torch.cat([y, m, o, (1 - y - m - o).clamp(0, 1)], 1), a[:, 6] if a.shape[1] > 6 else torch.ones_like(a[:, 0])
def loss_of(z, y, k):
    p = z.log_softmax(1); ce = -(y * p).sum(1); w = 1 + 2.0 * (y[:, 0] + y[:, 2]) + 6.0 * y[:, 1]; ce = (ce * w * k).mean()
    q = p[:, 0].exp() * k; t = y[:, 0] * k; dice = 1 - (2 * (q * t).sum((1, 2)) + 20) / ((q * q).sum((1, 2)) + (t * t).sum((1, 2)) + 20)
    return ce + 0.5 * dice.mean()
def val(w):
    m = Net3(chans); m.load_state_dict(w); m = m.eval().to(memory_format=torch.channels_last); s = []; I = U = 0; J = [0, 0]
    with torch.no_grad():
        for i in range(0, len(V), 16):
            x, y, k = prep(V[i:i + 16])
            with torch.autocast('cpu', dtype=torch.bfloat16): z = m(((x - .5) * 4).to(memory_format=torch.channels_last))
            z = z.float(); s.append(loss_of(z, y, k).item()); z = z.softmax(1) * k[:, None]; q = z[:, 0] > .5; t = y[:, 0] > .5; I += (q & t).sum().item(); U += (q | t).sum().item(); q = z[:, 1] > .5; t = y[:, 1] > .5; J[0] += (q & t).sum().item(); J[1] += (q | t).sum().item()
    return np.mean(s), I / U, J[0] / max(1, J[1])
P = parts(); t0 = time.time(); acc = []
for i in range(1, steps + 1):
    for g in opt.param_groups: g['lr'] = lr * min(1, i / 200) * (0.02 + 0.98 * 0.5 * (1 + math.cos(math.pi * i / steps)))
    if i % 200 == 0: P = parts()
    a = np.stack([p[rng.integers(len(p))] for p in (P[k] for k in rng.integers(len(P), size=B))])
    x, y, k = prep(a)
    if finder:                                                                                # any colours
        if rng.random() < .25: x = x[:, torch.randperm(3)]
        if rng.random() < .15: x = 1 - x
    else:                                                                                     # the way across the line's colours has no side of its own
        if rng.random() < .5: x[:, 1] = 256 / 255 - x[:, 1]
        if rng.random() < .5: x = x[:, [0, 2, 1]]
    x = ((x - .5) * 4).to(memory_format=torch.channels_last)
    with torch.autocast('cpu', dtype=torch.bfloat16): z = net(x)
    l = loss_of(z.float(), y, k); opt.zero_grad(set_to_none=True); l.backward(); torch.nn.utils.clip_grad_norm_(net.parameters(), 2.0); opt.step(); acc.append(l.item())
    with torch.no_grad():
        d = min(0.999, (1 + i) / (10 + i))
        for k, v in net.state_dict().items(): ema[k].mul_(d).add_(v.float(), alpha=1 - d) if v.dtype.is_floating_point else ema[k].copy_(v)
    if i % 1000 == 0 or i == steps:
        w = {k: v.to(net.state_dict()[k].dtype) for k, v in ema.items()}; a, b, c = val(w); print('%6d  %.0f s  loss %.4f  val %.4f  letters %.4f  tashkeel %.4f' % (i, time.time() - t0, np.mean(acc[-1000:]), a, b, c), flush=True); torch.save({'w': w, 'c': chans, 'i': i, 'v': 3}, f'{HOME}/{name}.pt')
