"""The same pictures seen by the line's own two colours: along the way from its outline's to its letters' (0: the outline, 1: the letters),
and off that way to either side. Of a line in several colours one is taken, the letters of the others are left out of what is learned."""
import numpy as np, cv2, gen
from gen import R
def turn(F, O, spin=None):
    """The three directions colours are measured along: from outline to letters (in units of that way), and two across it."""
    d = np.float32(F) - np.float32(O); n = float(np.linalg.norm(d)); u = d / max(n, 1e-3); a = np.float32([1, 0, 0]) if abs(u[0]) < .6 else np.float32([0, 1, 0])
    v = a - u * (a @ u); v /= np.linalg.norm(v); w = np.cross(u, v)
    if spin is not None: c, s = np.cos(spin), np.sin(spin); v, w = v * c + w * s, w * c - v * s
    return u / max(n, 1e-3), v, w
def view(img, F, O, spin=None):
    u, v, w = turn(F, O, spin); d = img.astype(np.float32) - np.float32(O)
    return np.clip(np.dstack([(d @ u) * 85 + 85, (d @ v) + 128, (d @ w) + 128]), 0, 255).round().astype(np.uint8)
def sample():
    img, Y, O, K, C, kind, style, tall, _ = gen.sample(True); h, w = Y.shape
    if (Y > 200).sum() < 40: return None if R.random() < .8 else none(img)
    grp = np.zeros((h, w), np.uint8)
    if kind == 'words':
        q = C.astype(np.int32); key = (q[..., 0] // 3) * 65536 + (q[..., 1] // 3) * 256 + q[..., 2] // 3; ks, n = np.unique(key[Y > 200], return_counts=True); ks = ks[n > 25]
        for i, k in enumerate(ks[:6]): grp[key == k] = i + 1
        ids = [i + 1 for i in range(min(6, len(ks)))]
        if not ids: return None
        g = R.choice(ids)
    else: g = 0
    mine = grp == g; on = (Y > 225) & mine
    if on.sum() < 30: on = (Y > 170) & mine
    if on.sum() < 20: return None
    F = np.median(img[on], 0); near = cv2.dilate(((Y > 60) & mine).astype(np.uint8), np.ones((9, 9), np.uint8)) > 0; ring = near & (O > 170)
    if ring.sum() < 30:                                                          # no outline: what lies around the letters
        ring = near & (Y < 20)
    if ring.sum() < 10: return None
    q = img[ring].astype(np.float32); E = np.median(q, 0); F = F + np.float32([R.gauss(0, 5) for _ in range(3)]); E = E + np.float32([R.gauss(0, 9) for _ in range(3)])
    if np.linalg.norm(F - E) < 24: return None
    other = (cv2.dilate(((Y > 20) & ~mine).astype(np.uint8), np.ones((5, 5), np.uint8)) > 0) & ~(mine & (Y > 60)); W = np.where(other, 0, 255).astype(np.uint8)
    y = np.where(mine, Y, 0).astype(np.uint8); m = np.where(mine, K, 0).astype(np.uint8); o = O
    return view(img, F, E, R.uniform(0, 6.283)), y, o, m, W
def none(img):
    """No letters at all: two colours of the scene taken for a line's."""
    h, w = img.shape[:2]; F, E = (img[R.randrange(h), R.randrange(w)].astype(np.float32) for _ in range(2))
    if np.linalg.norm(F - E) < 60: E = 255 - F
    z = np.zeros((h, w), np.uint8); return view(img, F, E, R.uniform(0, 6.283)), z, z, z, z + 255
if __name__ == '__main__':
    import time, traceback
    gen.init(99); o = []; t = time.time(); bad = 0
    while len(o) < 60:
        try: g = sample()
        except Exception:
            bad += 1
            if bad < 4: traceback.print_exc()
            continue
        if g: x, y, e, m, z = g; o.append(np.vstack([x[..., ::-1], np.dstack([m, e, cv2.subtract(y, m)]) // 2 + (255 - z[..., None]) // 3]))
    print('%.1f ms each' % ((time.time() - t) / 60 * 1000), bad); cv2.imwrite('/tmp/try2.jpg', cv2.resize(np.vstack([np.hstack(o[i:i + 4]) for i in range(0, 20, 4)]), None, fx=.78, fy=.78, interpolation=cv2.INTER_AREA))
