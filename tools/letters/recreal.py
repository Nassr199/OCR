"""recreal.py NET OUT N SEED: rows of text as the closer itself (NET.pt) leaves them of a scene, with what they say."""
import sys, os, json, numpy as np, cv2, torch, re, gen, recgen
from gen import R; from gen2 import view; from nets import Net3
torch.set_num_threads(1); HT, TALL = 56, 26
def load(name):
    c = torch.load(f'{gen.HOME}/{name}.pt'); n = Net3(c['c']); n.load_state_dict(c['w']); return n.eval().to(memory_format=torch.channels_last)
def rows(page, tall=None):
    """The rows of a page (letters black on white), each as the reader takes it: 56 high, by the height of its tallest shape."""
    m = 1 - page.astype(np.float32) / 255; H, W = m.shape; on = (m > .5).astype(np.uint8); n, lab, st, ce = cv2.connectedComponentsWithStats(on, connectivity=8)
    if n < 2: return []
    C = [st[i] for i in range(1, n) if st[i][4] >= 6]
    if not C: return []
    t = tall or max(c[3] for c in C); big = sorted([c for c in C if c[3] >= .38 * t and c[4] * 25 >= t * t], key=lambda c: -c[4])
    R = []
    for c in big:                                                              # rows by what stands beside what
        a, b = c[1], c[1] + c[3]; best = None
        for r in R:
            o = min(b, r[1]) - max(a, r[0])
            if o > .5 * min(b - a, r[1] - r[0]) and (best is None or o > best[0]): best = (o, r)
        if best: r = best[1]; r[2].append(c); r[0] = min(r[0], max(a, r[0] - t // 5)); r[1] = max(r[1], min(b, r[1] + t // 5))
        else: R.append([a, b, [c]])
    R = [r for r in R if sum(c[4] for c in r[2]) * 6 >= t * t]; R.sort(key=lambda r: r[0] + r[1]); out = []
    for k, r in enumerate(R):                                                  # every shape to its nearest row
        own = np.zeros((H, W), np.uint8)
        for i in range(1, n):
            c = st[i]
            if c[4] < 3: continue
            mid = c[1] + c[3] / 2; d = [max(0, q[0] - mid, mid - q[1]) for q in R]
            if int(np.argmin(d)) == k and d[k] < .8 * t: own[lab == i] = 1
        own = cv2.dilate(own, np.ones((3, 3), np.uint8)); x = m * own; f = x > .4; ys = np.where(f.any(1))[0]; xs = np.where(f.any(0))[0]
        if len(ys) == 0: continue
        T = tall or max(st[i][3] for i in range(1, n) if own[lab == i].any())
        z = TALL * 1.25 / T * .985; z = min(z, (HT - 4) / (ys[-1] - ys[0] + 1)); ow = max(8, int(round((xs[-1] - xs[0] + 1) * z)) + 8); cy = (ys[0] + ys[-1] + 1) / 2
        M = np.float32([[z, 0, -xs[0] * z + 4], [0, z, HT / 2 - cy * z]]); s = cv2.GaussianBlur(x, (0, 0), .45 / z) if z < .8 else x
        out.append((np.clip(cv2.warpAffine(s, M, (ow, HT), flags=cv2.INTER_LINEAR), 0, 1) * 255).round().astype(np.uint8))
    return out
def groups(img, Y, O, C, kind):
    """The line's colours as they would be found: each with the pixels it is drawn on."""
    h, w = Y.shape; out = []
    if kind == 'words':
        q = C.astype(np.int32); key = (q[..., 0] // 3) * 65536 + (q[..., 1] // 3) * 256 + q[..., 2] // 3; ks, n = np.unique(key[Y > 200], return_counts=True); M = [key == k for k in ks[n > 60][:5]]
    else: M = [np.ones((h, w), bool)]
    for m in M:
        on = (Y > 225) & m
        if on.sum() < 30: on = (Y > 170) & m
        if on.sum() < 20: continue
        F = np.median(img[on], 0); near = cv2.dilate(((Y > 60) & m).astype(np.uint8), np.ones((9, 9), np.uint8)) > 0; r = near & (O > 170)
        if r.sum() < 30: r = near & (Y < 20)
        if r.sum() < 10: continue
        E = np.median(img[r], 0); F = F + np.float32([R.gauss(0, 4) for _ in range(3)]); E = E + np.float32([R.gauss(0, 7) for _ in range(3)])
        if np.linalg.norm(F - E) >= 28: out.append((F, E))
    return out
def one(net):
    img, Y, O, K, C, kind, style, tall, L = gen.sample(True); L = [l for l in L]
    if not L or len(L) > 2 or not all(l[5] for l in L): return []
    ys = sorted(L, key=lambda l: l[2])
    if len(ys) == 2 and ys[0][4] - ys[1][2] > .25 * tall: return []                 # rows run into one another
    G = groups(img, Y, O, C, kind)
    if not G: return []
    x = np.stack([view(img, F, E, R.uniform(0, 6.283)) for F, E in G]); x = ((torch.from_numpy(x).permute(0, 3, 1, 2).float() / 255 - .5) * 4).to(memory_format=torch.channels_last)
    with torch.no_grad(), torch.autocast('cpu', dtype=torch.bfloat16): z = net(x)
    q = z.float().softmax(1); t = (q[:, 0] + q[:, 1]).max(0)[0].numpy()
    got = t[Y > 200].mean() if (Y > 200).any() else 0
    if got < .55: return []                                                          # nobody could read this
    lo, hi = R.choice([(.2, .8), (.15, .7), (.3, .8)]); page = (255 * (1 - np.clip((t - lo) / (hi - lo), 0, 1))).astype(np.uint8)
    rs = rows(page)
    if len(rs) != len(ys): return []
    out = []
    for r, l in zip(rs, ys):
        y = recgen.label(re.sub(' +', ' ', ''.join(c for c in l[0])).strip())
        if y and all(c in recgen.IDX for c in y) and len(y) * 1.1 < r.shape[1] / 2: out.append((r, y))
    return out
if __name__ == '__main__':
    name, out, n, seed = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); gen.init(seed); net = load(name); X, Y = [], []
    while len(X) < n:
        try: g = one(net)
        except Exception as e: continue
        for r, y in g: X.append(r); Y.append(y)
    np.save(out + '.x.tmp.npy', np.concatenate(X, 1)); json.dump({'w': [a.shape[1] for a in X], 'y': Y}, open(out + '.json', 'w'), ensure_ascii=False); os.replace(out + '.x.tmp.npy', out + '.x.npy')
