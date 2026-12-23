"""ring.py finder|closer K N PARTS SEED [once]: training pictures without end, in a ring of parts of N, each made again in its turn (K: this process's number)."""
import sys, os, time, numpy as np, gen, gen2
which, k, n, parts, seed = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), [int(x) for x in sys.argv[4].split(',')], int(sys.argv[5])
once = len(sys.argv) > 6; D = f'{gen.HOME}/ring_{which}'
os.nice(5); gen.init(seed + k * 1000); os.makedirs(D, exist_ok=True); i = 0
while not once or i < len(parts):
    p = parts[i % len(parts)]; t = time.time(); m = 3 if which == 'finder' else 4; A = np.empty((n, gen.H, gen.W, 3 + m), np.uint8); j = 0
    while j < n:
        try: g = gen.sample() if which == 'finder' else gen2.sample()
        except Exception: continue
        if g is None: continue
        A[j, ..., :3] = g[0]
        for q in range(m): A[j, ..., 3 + q] = g[q + 1]
        j += 1
    np.save(f'{D}/p{p}.tmp.npy', A); os.replace(f'{D}/p{p}.tmp.npy', f'{D}/p{p}.npy'); i += 1
    print(p, '%.0f s' % (time.time() - t), flush=True)
