"""mean3.py OUT IN…: one reader of what several machines learned from the same start, each weighed by its steps; with $ROWS, how it reads beside two of them."""
import sys, os, glob, pickle, torch
C = [torch.load(f) for f in sys.argv[2:]]; n = sum(c['steps'] for c in C); w = {}
for k, v in C[0]['w'].items(): w[k] = sum(c['w'][k].double() * c['steps'] for c in C).div(n).to(v.dtype) if v.dtype.is_floating_point else v
torch.save({'w': w, 'cfg': C[0]['cfg'], 'steps': n}, sys.argv[1]); print(len(C), 'readers,', [c['steps'] for c in C], 'steps', flush=True)
if os.environ.get('ROWS'):
    from train3 import load, check; V = pickle.load(open(sorted(glob.glob(os.environ['ROWS'] + '/*.pkl'))[0], 'rb'))[:800]
    for f in [sys.argv[1]] + sys.argv[2:4]: print(os.path.basename(os.path.dirname(f)) or f, check(load(f).to(memory_format=torch.channels_last), V), flush=True)
