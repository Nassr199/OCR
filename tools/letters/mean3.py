"""mean3.py OUT IN…: one reader of what several machines learned from the same start, each weighed by its steps. FROM: what they started from: the way
they all went is then gone further, as far as it reads best the rows kept aside ($ROWS): what each went by itself is lost in the mean, and it is short."""
import sys, os, glob, pickle, torch
from train3 import load, check, parts
def mixed(n):
    """Rows of every kind there is: those found in pictures of several lots, and those made."""
    r, x = parts(); f = [x[i * (len(x) - 1) // 5] for i in range(6)] if len(x) > 5 else x; f += r[:1]; return [q for p in f for q in pickle.load(open(p, 'rb'))[:n // len(f)]]
C = [torch.load(f) for f in sys.argv[2:]]; n = sum(c['steps'] for c in C); w = {}; F = lambda v: v.dtype.is_floating_point
for k, v in C[0]['w'].items(): w[k] = sum(c['w'][k].double() * c['steps'] for c in C).div(n).float() if F(v) else v
def put(w, f): torch.save({'w': {k: v.half() if F(v) and v.numel() > 1 else v for k, v in w.items()}, 'cfg': C[0]['cfg'], 'steps': n}, f)
print(len(C), 'readers,', [c['steps'] for c in C], 'steps', flush=True); V = mixed(1800); best = None; a = torch.load(os.environ['FROM'])['w'] if os.environ.get('FROM') else None
for by in ([1.0, 1.2, 1.4, 1.7] if a else [1.0]):
    q = {k: (a[k].float() + by * (v - a[k].float())) if a and F(v) and 'running' not in k else v for k, v in w.items()}; put(q, '/tmp/try.pt'); e, t = check(load('/tmp/try.pt').to(memory_format=torch.channels_last), V); print('%.2f of the way:' % by, t, flush=True)
    if best is None or e < best[0] - .1: best = (e, by, q)      # (a little better is no better: rows are not the world)
put(best[2], sys.argv[1]); print('kept: %.2f of the way' % best[1])
for f in sys.argv[2:4]: print(os.path.basename(os.path.dirname(f)) or f, check(load(f).to(memory_format=torch.channels_last), V)[1], flush=True)
