"""recpool.py OUT N SEED: N lines to learn reading from, one after another in one long strip."""
import sys, os, json, numpy as np, gen, recgen
out, n, seed = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]); os.nice(3); gen.init(seed); X, Y = [], []
while len(X) < n:
    try: g = recgen.line()
    except Exception: continue
    if g and 8 <= g[0].shape[1] <= 1000 and len(g[1]) * 2 + 4 < g[0].shape[1] / 2 * 1.6: X.append(g[0]); Y.append(g[1])
np.save(out + '.x.tmp.npy', np.concatenate(X, 1)); json.dump({'w': [a.shape[1] for a in X], 'y': Y}, open(out + '.json', 'w'), ensure_ascii=False); os.replace(out + '.x.tmp.npy', out + '.x.npy')
