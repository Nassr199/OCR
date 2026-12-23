"""frames3.py DIR N SEED: whole pictures with subtitles in them, as rows3.py makes them, for the app's own code to find the rows of (RowsOf.kt, rowcli.rs):
DIR/*.jpg, DIR/list, DIR/inks.tsv (what a video's engine would know of the line, for half of them), DIR/lines.json (what is written where)."""
import sys, os, json, numpy as np, cv2, gen, rows3; from gen import R
def inks(img, Y, O, C, kind, tall, L):
    """The line's colours, with the boxes of what is drawn in each."""
    h, w = Y.shape; q = (C.astype(np.int32) // 3); key = q[..., 0] * 65536 + q[..., 1] * 256 + q[..., 2]; out = []
    ks = [None]
    if kind == 'words': a, n = np.unique(key[Y > 200], return_counts=True); ks = list(a[n > 60][:5])
    for k in ks:
        m = np.ones((h, w), bool) if k is None else key == k
        for l in L:
            x0, y0, x1, y1 = int(max(0, l[1])), int(max(0, l[2])), int(l[3]) + 1, int(l[4]) + 1; on = (Y[y0:y1, x0:x1] > 200) & m[y0:y1, x0:x1]
            if on.sum() < 60: continue
            c = np.median(img[y0:y1, x0:x1][on], 0); ys, xs = np.where(on); out.append([*(int(np.clip(v + R.gauss(0, 3), 0, 255)) for v in c), int(round(tall * R.uniform(.92, 1.08))), x0 + int(xs.min()), y0 + int(ys.min()), x0 + int(xs.max()), y0 + int(ys.max())])
    return out
if __name__ == '__main__':
    d, n, seed = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]); os.makedirs(d, exist_ok=True); gen.init(seed); names = []; T = {}; I = []; i = 0
    while i < n:
        try: img, Y, O, K, C, kind, style, tall, L = gen.sample(True)
        except Exception: continue
        L = [l for l in L if l[5]]
        if not L: continue
        # a video's lines are cut out with little around them, a folder's pictures are whole bands of the screen
        k = f'p{seed}_{i:05d}'; h, w = Y.shape; cv2.imwrite(f'{d}/{k}.jpg', img[..., ::-1], [cv2.IMWRITE_JPEG_QUALITY, R.randint(88, 98)]); names.append(f'{d}/{k}.jpg'); T[k] = [[l[0], l[1] / w, l[2] / h, l[3] / w, l[4] / h] for l in L]
        if R.random() < .5:
            q = inks(img, Y, O, C, kind, tall, L)
            if q: I.append(k + '\t' + ';'.join(','.join(map(str, v)) for v in q))
        i += 1
    open(d + '/list', 'w').write('\n'.join(names) + '\n'); open(d + '/inks.tsv', 'w').write('\n'.join(I) + '\n'); json.dump(T, open(d + '/lines.json', 'w'), ensure_ascii=False)
