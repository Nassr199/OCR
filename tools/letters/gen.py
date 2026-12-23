"""Pictures to learn from: Arabic subtitle lines drawn over open pictures the way a video shows them (any colours, any words
of a line in others, outline, shadow, box, fading, blending of frames, small sizes, compression), with where the letters are."""
import numpy as np, cv2, random, glob, os, sys, re
from PIL import Image, ImageDraw, ImageFont
cv2.setNumThreads(1)
H, W = 160, 640
HOME = os.environ.get('LETTERS', '.')          # where the open pictures, fonts and words are (sources.py), and all that is made of them
R = random.Random()
AR = re.compile(r'^[\u0621-\u063a\u0641-\u064a]{1,14}$')
WORDS = []
with open(HOME + '/ar_50k.txt', encoding='utf-8') as f:
    for l in f:
        w = l.split(' ')[0]
        if AR.match(w): WORDS.append(w)
WORDS = WORDS[:42000]
MARKS = '\u064b\u064c\u064d\u064e\u064f\u0650\u0651\u0652'
BG = sorted(glob.glob(HOME + '/bg/*.jpg') + glob.glob(HOME + '/bgm/*.jpg'))

def fonts():
    from fontTools.ttLib import TTFont
    out = []
    P = sorted(glob.glob(HOME + '/fonts/*.ttf')) + sorted(glob.glob('/usr/share/fonts/truetype/kacst*/*.ttf')) + sorted(glob.glob('/usr/share/fonts/truetype/fonts-arabeyes/*.ttf')) \
        + sorted(glob.glob('/usr/share/fonts/truetype/farsiweb/*.ttf')) + ['/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', '/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed-Bold.ttf']
    for p in P:
        if re.search(r'Decorative|KacstLetter|Digital|KacstArt|Blaka|Handjet|Vibes', p): continue
        try:
            c = TTFont(p, lazy=True, fontNumber=0).getBestCmap()
            if not all(ord(x) in c for x in 'ابتثجحخدذرزسشصضطظعغفقكلمنهويأإآةىئؤ'): continue
            f = ImageFont.truetype(p, 200, layout_engine=ImageFont.Layout.RAQM)
            b = f.getbbox('لا أل', direction='rtl', language='ar'); m = f.getmask('بيت', direction='rtl', language='ar')
            t = b[3] - b[1]
            if t < 40 or m.size[0] < 20: continue
            out.append((p, t / 200, frozenset(c)))
        except Exception: pass
    return out
FONTS = None
_cache = {}
def font(p, size):
    k = (p, size)
    if k not in _cache:
        if len(_cache) > 400: _cache.clear()
        f = ImageFont.truetype(p, size, layout_engine=ImageFont.Layout.RAQM)
        _cache[k] = f
        try:
            ax = f.get_variation_axes(); f._axes = ax
        except Exception: f._axes = None
    f = _cache[k]
    if f._axes:
        try: f.set_variation_by_axes([R.uniform(max(a['minimum'], 300) if a['name'] in (b'Weight', 'Weight') else a['minimum'], a['maximum']) if a['name'] in (b'Weight', 'Weight') else a['default'] for a in f._axes])
        except Exception: pass
    return f

def words(n):
    o = []
    for _ in range(n):
        k = int(len(WORDS) * R.random() ** 2.2); w = WORDS[k]
        if R.random() < 0.02: w = ''.join(R.choice('abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ') for _ in range(R.randint(1, 8)))
        if R.random() < 0.09: w = ''.join(c + (R.choice(MARKS) if R.random() < 0.6 else '') for c in w)
        elif R.random() < 0.12: w += R.choice('\u064b\u064b\u064b\u0651\u064c')
        o.append(w)
    t = ' '.join(o)
    r = R.random()
    t += '' if r < 0.45 else R.choice(['...', '!', '؟', '.', '،', '!!', '؟!', '…', ','])
    if R.random() < 0.08: t = R.choice(['- ', '"', '(', '«']) + t
    if R.random() < 0.05: t = t.replace(' ', ' ' + str(R.randint(1, 999)) + ' ', 1)
    if R.random() < 0.3 and ' ' in t: i = t.index(' '); t = t[:i] + R.choice([',', '،', '؟', '!', '...']) + t[i:]
    return t

def bgcrop(h, w):
    a = cv2.imread(R.choice(BG)); z = np.exp(R.uniform(np.log(0.5), np.log(3.2)))
    ch, cw = min(a.shape[0], max(8, int(h * z))), min(a.shape[1], max(8, int(w * z)))
    y, x = R.randint(0, a.shape[0] - ch), R.randint(0, a.shape[1] - cw)
    c = cv2.resize(a[y:y + ch, x:x + cw], (w, h), interpolation=cv2.INTER_AREA if z > 1 else cv2.INTER_LINEAR)
    if R.random() < 0.5: c = c[:, ::-1].copy()
    if R.random() < 0.25: c = np.clip(c.astype(np.float32) * R.uniform(0.4, 1.5) + R.uniform(-40, 40), 0, 255).astype(np.uint8)
    if R.random() < 0.12: c = c[..., R.sample([0, 1, 2], 3)].copy()
    return c

def flat(h, w):
    c = np.empty((h, w, 3), np.uint8); c[:] = [R.randint(0, 255) for _ in range(3)]
    if R.random() < 0.6:
        g = np.linspace(0, 1, w if R.random() < .5 else h); d = np.array([R.randint(-90, 90) for _ in range(3)])
        c = np.clip(c + (g[None, :, None] if len(g) == w else g[:, None, None]) * d, 0, 255).astype(np.uint8)
    return c

def lum(c): return 0.114 * c[0] + 0.587 * c[1] + 0.299 * c[2]
def colour(kind):
    if kind == 'white': v = R.randint(215, 255); return [v + R.randint(-8, 0) for _ in range(3)]
    if kind == 'black': return [R.randint(0, 45) for _ in range(3)]
    hsv = np.uint8([[[R.randint(0, 179), R.randint(60, 255), R.randint(110, 255) if kind == 'bright' else R.randint(30, 150)]]])
    return cv2.cvtColor(hsv, cv2.COLOR_HSV2BGR)[0, 0].tolist()

def line_masks(tall, box):
    """The letters of one line and the shape of its outline, both at twice the picture's final size."""
    p, k, has = R.choice(FONTS); f = font(p, max(8, int(round(2 * tall / k))))
    t = ''.join(c for c in words(R.choices([1, 2, 3, 4, 5, 6, 7, 8], [8, 10, 14, 18, 18, 14, 10, 8])[0]) if ord(c) in has)
    if not t.strip(): return None
    for _ in range(4):
        L = f.getlength(t, direction='rtl', language='ar')
        if L <= 2 * W * 1.15 or ' ' not in t: break
        t = t.rsplit(' ', max(1, t.count(' ') // 3))[0]
    st = 0 if R.random() < 0.10 else max(1, int(round(2 * tall * R.choice([R.uniform(0.03, 0.09), R.uniform(0.05, 0.14)]))))
    pad = st + 4; b = f.getbbox(t, direction='rtl', language='ar', stroke_width=st)
    w, h = b[2] - b[0] + 2 * pad, b[3] - b[1] + 2 * pad
    if w < 6 or h < 6 or w > 4000 or h > 900: return None
    m = Image.new('L', (w, h), 0); ImageDraw.Draw(m).text((pad - b[0], pad - b[1]), t, font=f, fill=255, direction='rtl', language='ar')
    m = np.asarray(m).copy(); k = np.zeros_like(m); u = ''.join(c for c in t if c not in MARKS)
    if u != t:
        q = Image.new('L', (w, h), 0); ImageDraw.Draw(q).text((pad - b[0], pad - b[1]), u, font=f, fill=255, direction='rtl', language='ar'); q = np.asarray(q)
        if np.maximum(q.astype(int) - m, 0).sum() > .03 * q.sum(): return None                 # the letters themselves moved: their marks cannot be told
        k = cv2.subtract(m, q)
    if R.random() < 0.10: e = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (3, 3)); m = cv2.dilate(m, e); k = cv2.min(m, cv2.dilate(k, e))
    if st:
        s = Image.new('L', (w, h), 0); ImageDraw.Draw(s).text((pad - b[0], pad - b[1]), t, font=f, fill=255, stroke_width=st, stroke_fill=255, direction='rtl', language='ar')
        s = np.maximum(np.asarray(s), m)
    else: s = m
    if R.random() < 0.12:
        q = R.uniform(0.08, 0.25); M = np.float32([[1, q, 0], [0, 1, 0]]); nw = w + int(q * h) + 1
        m = cv2.warpAffine(m, M, (nw, h)); s = cv2.warpAffine(s, M, (nw, h)); k = cv2.warpAffine(k, M, (nw, h))
    return m, s, st, k, t

def paint(m, cols, h, w):
    """A colour for each place of the letters [m]: one, a run of colours, or one for each word."""
    kind, c = cols
    if kind == 'one': o = np.empty((h, w, 3), np.float32); o[:] = c[0]; return o
    if kind == 'grad':
        g = (np.linspace(0, 1, h)[:, None, None] if R.random() < 0.7 else np.linspace(0, 1, w)[None, :, None]).astype(np.float32)
        return np.broadcast_to(np.float32(c[0]) * (1 - g) + np.float32(c[1]) * g, (h, w, 3)).copy()
    # by words: the gaps between them
    on = m.max(0) > 60; gap = max(3, int(h * 0.10)); o = np.empty((h, w, 3), np.float32); o[:] = c[0]
    runs = []; x = 0
    while x < w:
        if on[x]:
            y = x; z = 0
            while y < w and z < gap: z = 0 if on[y] else z + 1; y += 1
            runs.append((x, y)); x = y
        else: x += 1
    if runs:
        for a, b in R.sample(runs, max(1, min(len(runs), R.choice([1, 1, 2, 3])))): o[:, a:b] = R.choice(c[1:])
    return o

def over(dst, col, a): dst += (col - dst) * a[..., None]

def shapes(img):
    """Things of the scene that are no letters: outlined shapes, strokes, stars, hatching."""
    h, w = img.shape[:2]
    for _ in range(R.randint(1, 7)):
        c, d = colour(R.choice(['white', 'bright', 'dark', 'black'])), colour(R.choice(['black', 'dark', 'bright', 'white'])); t = R.randint(1, max(1, h // 24)); k = R.randint(0, 4)
        x, y = R.randint(-20, w + 20), R.randint(-20, h + 20); r = R.randint(3, max(4, h // 2))
        if k == 0: cv2.ellipse(img, (x, y), (r, R.randint(3, r + 1)), R.randint(0, 180), 0, 360, c, -1, cv2.LINE_AA); cv2.ellipse(img, (x, y), (r, max(3, r // 2)), 0, 0, R.randint(90, 360), d, t, cv2.LINE_AA)
        elif k == 1:
            p = np.int32([[x + R.randint(-r, r), y + R.randint(-r, r)] for _ in range(R.randint(3, 6))]); cv2.fillPoly(img, [p], c, cv2.LINE_AA); cv2.polylines(img, [p], True, d, t, cv2.LINE_AA)
        elif k == 2:
            p = [[x, y]]
            for _ in range(R.randint(3, 12)): p.append([p[-1][0] + R.randint(-r, r) // 2, p[-1][1] + R.randint(-r, r) // 2])
            p = np.int32(p); cv2.polylines(img, [p], False, d, t + R.randint(1, 4), cv2.LINE_AA); cv2.polylines(img, [p], False, c, t, cv2.LINE_AA)
        elif k == 3:
            s = R.randint(4, 24)
            for i in range(R.randint(3, 14)): cv2.line(img, (x + i * s, y), (x + i * s + R.randint(-3, 3), y + r), c, t, cv2.LINE_AA)
        else: cv2.rectangle(img, (x, y), (x + 2 * r, y + R.randint(2, r + 2)), c, -1)

CJK = ['/usr/share/fonts/opentype/noto/NotoSansCJK-Black.ttc', '/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc', '/usr/share/fonts/opentype/noto/NotoSerifCJK-Bold.ttc', '/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc']
CJK = [p for p in CJK if os.path.exists(p)]
def signs(img):
    """Writing of the scene: Japanese, Chinese, Korean — never a part of an Arabic subtitle."""
    h, w = img.shape[:2]
    for _ in range(R.randint(1, 3)):
        z = int(np.exp(R.uniform(np.log(7), np.log(max(9, h * .9))))); f = _cache.get(('cjk', z)) or ImageFont.truetype(R.choice(CJK), z); _cache[('cjk', z)] = f
        t = ''.join(chr(R.choice([R.randint(0x3041, 0x3093), R.randint(0x30a1, 0x30f3), R.randint(0x4e00, 0x9fa0), R.randint(0x4e00, 0x7000), R.randint(0xac00, 0xd000)])) for _ in range(R.randint(1, 12)))
        st = R.choice([0, 0, 1, 2, 3]) if z > 12 else R.choice([0, 1]); b = f.getbbox(t, stroke_width=st); a = Image.new('L', (b[2] - b[0] + 4, b[3] - b[1] + 4), 0); o = a.copy()
        ImageDraw.Draw(a).text((2 - b[0], 2 - b[1]), t, font=f, fill=255); ImageDraw.Draw(o).text((2 - b[0], 2 - b[1]), t, font=f, fill=255, stroke_width=st, stroke_fill=255)
        a, o = np.asarray(a).astype(np.float32) / 255, np.asarray(o).astype(np.float32) / 255; ah, aw = a.shape
        if R.random() < .3: M = cv2.getRotationMatrix2D((aw / 2, ah / 2), R.uniform(-35, 35), 1); a = cv2.warpAffine(a, M, (aw, ah)); o = cv2.warpAffine(o, M, (aw, ah))
        x, y = R.randint(-aw // 2, w - aw // 2), R.randint(-ah // 2, h - ah // 2); x0, y0, x1, y1 = max(0, x), max(0, y), min(w, x + aw), min(h, y + ah)
        if x1 <= x0 or y1 <= y0: continue
        q = img[y0:y1, x0:x1].astype(np.float32); c, d = np.float32(colour(R.choice(['white', 'bright', 'dark', 'black']))), np.float32(colour(R.choice(['black', 'dark', 'white', 'bright'])))
        if st: q += (d - q) * o[y0 - y:y1 - y, x0 - x:x1 - x, None]
        q += (c - q) * a[y0 - y:y1 - y, x0 - x:x1 - x, None]; img[y0:y1, x0:x1] = np.clip(q, 0, 255).astype(np.uint8)
def curls(img):
    """Ornament: rows of outlined curls, leaves and berries."""
    h, w = img.shape[:2]; c, d = colour(R.choice(['bright', 'white', 'dark'])), colour(R.choice(['black', 'dark', 'dark', 'white'])); t = R.randint(1, max(1, h // 26)); e = R.randint(1, 2); z = R.randint(max(5, h // 14), max(7, h // 4))
    y0 = R.randint(0, h); g = colour(R.choice(['bright', 'dark']))
    for x0 in range(R.randint(-z, 0), w + z, max(6, int(z * R.uniform(1.2, 2.6)))):
        y = y0 + R.randint(-z, z); k = R.random()
        if k < .55:
            a = np.linspace(0, R.uniform(3, 11), 28); r = z * (1 - a / 13); ph = R.uniform(0, 6.3); s = R.choice([-1, 1])
            p = np.int32(np.stack([(x0 + r * np.cos(s * a + ph)) * 16, (y + r * np.sin(s * a + ph)) * 16], 1))
            cv2.polylines(img, [p], False, d, t + 2 * e, cv2.LINE_AA, 4); cv2.polylines(img, [p], False, c, t, cv2.LINE_AA, 4)
        elif k < .8:
            p = np.int32([[x0 + z * np.cos(q) * (1 if i % 2 else .55), y + z * .8 * np.sin(q) * (1 if i % 2 else .55)] for i, q in enumerate(np.linspace(0, 6.28, R.randint(7, 11)))])
            cv2.fillPoly(img, [p], c, cv2.LINE_AA); cv2.polylines(img, [p], True, d, e, cv2.LINE_AA)
        else:
            r = max(1, z // 5)
            for i in range(R.randint(3, 9)): q = (x0 + R.randint(-z, z) // 2, y + R.randint(-z, z) // 2); cv2.circle(img, q, r, g, -1, cv2.LINE_AA); cv2.circle(img, q, r, d, 1, cv2.LINE_AA)

def alike(img, base, edge, tall, at):
    """The scene drawn in the letters' own two colours: stripes of a dress, a collar, a sheet's lines, a corner of a wall — the outline's
    colour along them as along a letter. What tells them from letters is their shape, and that a letter's outline runs over them."""
    h, w = img.shape[:2]; ys, xs = np.where(at > .5); near = lambda c, d: [int(np.clip(v + R.gauss(0, d), 0, 255)) for v in c]
    for _ in range(R.choice([1, 1, 2, 2, 3, 4, 6])):
        c, d = near(base, 9), near(edge, 16); t = max(1, int(round(tall * np.exp(R.uniform(np.log(.05), np.log(.45)))))); e = max(1, int(round(tall * R.uniform(.03, .09)))); k = R.random(); x, y = R.uniform(-20, w + 20), R.uniform(-10, h + 10); a = R.uniform(0, 6.283)
        if len(ys) and R.random() < .75: i = R.randrange(len(ys)); x, y = xs[i] + R.gauss(0, 1.2) * tall, ys[i] + R.gauss(0, .7) * tall     # behind the letters, or at their side
        if k < .62:                                                             # one to four stripes side by side, straight or bent
            n = R.uniform(1, 9) * tall; b = R.uniform(-1.3, 1.3); u = np.linspace(0, 1, 24); q = np.stack([x + np.cumsum(np.cos(a + b * u)) * n / 24, y + np.cumsum(np.sin(a + b * u)) * n / 24], 1); m = R.choice([1, 1, 2, 2, 3, 4]); g = t + e + tall * R.uniform(.05, .4)
            side = np.stack([-np.sin(a + b * u), np.cos(a + b * u)], 1); P = [np.int32((q + side * g * i) * 16) for i in range(m)]
            if R.random() < .75:
                for p in P: cv2.polylines(img, [p], False, d, t + 2 * e, cv2.LINE_AA, 4)
            for p in P: cv2.polylines(img, [p], False, c, t, cv2.LINE_AA, 4)
        elif k < .85:                                                           # a wide area of the letters' colour, its edge drawn
            r = tall * R.uniform(.6, 4); p = np.int32([[(x + r * np.cos(v) * R.uniform(.5, 1.2)) * 16, (y + r * np.sin(v) * R.uniform(.4, 1)) * 16] for v in np.sort(np.random.uniform(0, 6.283, R.randint(3, 7)))])
            cv2.fillPoly(img, [p], c, cv2.LINE_AA, 4); 
            if R.random() < .8: cv2.polylines(img, [p], True, d, e, cv2.LINE_AA, 4)
        else:                                                                   # lines in the outline's colour alone
            for i in range(R.randint(1, 4)): q = (int(x + R.uniform(-4, 4) * tall), int(y + R.uniform(-2, 2) * tall)); cv2.line(img, (int(x), int(y)), q, d, e, cv2.LINE_AA); x, y = q

def sample(full=False):
    tall = float(np.exp(R.uniform(np.log(24), np.log(62))))                     # the tallest letters, in the picture shown to the network
    s = 1.0 if R.random() < 0.3 else R.uniform(1, 3.2); s = min(s, tall / 11)   # how much it was enlarged from the video's own size
    h, w = int(round(H / s)), int(round(W / s))
    n = R.choices([0, 1, 2, 3], [6, 66, 24, 4])[0]
    style = R.choices(['light', 'colour', 'dark', 'soft', 'box', 'bare'], [40, 28, 8, 9, 8, 7])[0]
    if style in ('light', 'soft', 'box', 'bare'): base, edge = colour('white' if R.random() < 0.75 else 'bright'), colour('black')
    elif style == 'colour': base, edge = colour('bright'), colour(R.choice(['black', 'dark', 'dark', 'bright', 'white']))
    else: base, edge = colour(R.choice(['black', 'dark'])), colour(R.choice(['white', 'bright']))
    k = R.random()
    if k < 0.66: cols = ('one', [base])
    elif k < 0.92: cols = ('words', [base] + [colour(R.choice(['bright', 'bright', 'white', 'dark'])) for _ in range(3)])
    else: cols = ('grad', [base, colour('bright')])
    for _ in range(6):
        if style in ('soft', 'box') or abs(lum(base) - lum(edge)) > 45 or np.abs(np.subtract(base, edge)).max() > 110: break
        edge = colour(R.choice(['black', 'white', 'dark']))
    F2 = np.zeros((2 * H, 2 * W), np.uint8); S2 = np.zeros_like(F2); K2 = np.zeros_like(F2); LINES = []; C = np.zeros((2 * H, 2 * W, 3), np.float32); C[:] = base; stroke = 0
    y = R.randint(-int(tall * .4), max(1, int(2 * H - 2 * tall * 1.6 * n)))
    for i in range(n):
        g = line_masks(tall, None)
        if g is None: continue
        m, q, st, mk, text = g; stroke = max(stroke, st)
        if style in ('soft', 'box', 'bare'): q = m
        a, b = m.shape; x = (2 * W - b) // 2 + R.randint(-W // 3, W // 3) if b < 2 * W or R.random() < .5 else R.randint(2 * W - b, 0)
        p = paint(m, cols, a, b)
        y0, y1, x0, x1 = max(0, y), min(2 * H, y + a), max(0, x), min(2 * W, x + b)
        if y1 > y0 and x1 > x0:
            LINES.append((text, x0 / 2, y0 / 2, x1 / 2, y1 / 2, y0 == y and x0 == x and y1 == y + a and x1 == x + b))
            sm, sq, sp = m[y0 - y:y1 - y, x0 - x:x1 - x], q[y0 - y:y1 - y, x0 - x:x1 - x], p[y0 - y:y1 - y, x0 - x:x1 - x]
            K2[y0:y1, x0:x1] = np.where(sm > F2[y0:y1, x0:x1], mk[y0 - y:y1 - y, x0 - x:x1 - x], K2[y0:y1, x0:x1]); F2[y0:y1, x0:x1] = np.maximum(F2[y0:y1, x0:x1], sm); S2[y0:y1, x0:x1] = np.maximum(S2[y0:y1, x0:x1], sq); C[y0:y1, x0:x1][sq > 0] = sp[sq > 0]
        y += int(2 * tall * R.uniform(1.35, 1.9))
    # the picture at the video's own size
    F = cv2.resize(F2, (w, h), interpolation=cv2.INTER_AREA).astype(np.float32) / 255; S = cv2.resize(S2, (w, h), interpolation=cv2.INTER_AREA).astype(np.float32) / 255
    col = cv2.resize(C, (w, h), interpolation=cv2.INTER_AREA)
    img = flat(h, w) if R.random() < 0.08 else bgcrop(h, w)
    img = np.ascontiguousarray(img)
    if R.random() < 0.22: shapes(img)
    if R.random() < 0.10: curls(img)
    if CJK and R.random() < 0.14: signs(img)
    if R.random() < 0.5: alike(img, base, edge, tall / s, F)
    img = img.astype(np.float32)
    if R.random() < 0.35:                                                       # frames of the line laid over one another
        k = R.randint(2, 10); acc = img.copy(); o = bgcrop(h, w).astype(np.float32) if R.random() < 0.4 else None; dx, dy = R.uniform(-9, 9) / s * 2, R.uniform(-3, 3) / s * 2
        for i in range(1, k): acc += o if o is not None and i > k * R.uniform(.3, .9) else cv2.warpAffine(img, np.float32([[1, 0, dx * i], [0, 1, dy * i]]), (w, h), borderMode=cv2.BORDER_REFLECT)
        img = acc / k
    al = R.uniform(0.35, 0.95) if R.random() < 0.10 else 1.0
    if style == 'box' and n:
        ys, xs = np.where(F > .1)
        if len(ys):
            m = np.zeros((h, w), np.float32); e = int(4 / s) + 2; m[max(0, ys.min() - e):ys.max() + e, max(0, xs.min() - 2 * e):xs.max() + 2 * e] = 1; over(img, np.float32(colour(R.choice(['black', 'black', 'dark', 'white']))), m * R.uniform(0.3, 1) * al)
            if abs(lum(img[ys, xs].mean(0)) - lum(base)) < 60: over(img, np.float32([255 - v for v in base]), m * 0.75)
    if n and (style == 'soft' or R.random() < 0.35):                            # a shadow
        d = max(1, int(round(tall / s * R.uniform(0.02, 0.10)))); q = cv2.warpAffine(S, np.float32([[1, 0, R.choice([d, d, 0, -d])], [0, 1, d]]), (w, h)); sg = R.uniform(0, 0.08) * tall / s
        if style == 'soft': q = np.maximum(q, cv2.GaussianBlur(S, (0, 0), max(0.6, tall / s * 0.07)) * 1.6)
        if sg > 0.4: q = cv2.GaussianBlur(q, (0, 0), sg)
        over(img, np.float32(colour('black')), np.clip(q, 0, 1) * R.uniform(0.45, 1) * al)
    if style in ('light', 'colour', 'dark') and n and R.random() < 0.12:
        r = max(1, int(round(tall / s * R.uniform(.04, .12)))); over(img, np.float32(colour(R.choice(['white', 'bright', 'dark', 'black']))), np.clip(cv2.GaussianBlur(cv2.dilate(S, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * r + 1, 2 * r + 1))), (0, 0), max(.3, r * R.uniform(.1, .7))), 0, 1) * al * R.uniform(.6, 1))
    if style in ('light', 'colour', 'dark'): over(img, np.float32(edge), S * al * (1 if R.random() < .85 else R.uniform(.5, 1)))
    if style == 'bare' and n and (F > .5).any():                                # no outline: it must stand out from the scene by itself
        d = np.abs(img[F > .5].mean(0) - base).max()
        if d < 70: over(img, np.float32([255 - v for v in base]), np.full((h, w), .6, np.float32))
    over(img, col, F * al)
    img = np.clip(img, 0, 255)
    # what a video does to it
    if R.random() < 0.55: img = cv2.GaussianBlur(img, (0, 0), R.uniform(0.25, 0.9))
    if R.random() < 0.25:
        k = R.uniform(0.6, 0.95); img = cv2.resize(cv2.resize(img, (max(8, int(w * k)), max(8, int(h * k))), interpolation=cv2.INTER_AREA), (w, h), interpolation=R.choice([cv2.INTER_LINEAR, cv2.INTER_CUBIC]))
    if R.random() < 0.15: img = img + (img - cv2.GaussianBlur(img, (0, 0), 1.2)) * R.uniform(0.3, 1.0)
    img = np.clip(img, 0, 255).astype(np.uint8)
    for _ in range(R.choice([0, 1, 1, 1, 2])): img = cv2.imdecode(cv2.imencode('.jpg', img, [cv2.IMWRITE_JPEG_QUALITY, R.randint(38, 95)])[1], 1)
    if s != 1 or (h, w) != (H, W): img = cv2.resize(img, (W, H), interpolation=R.choice([cv2.INTER_LINEAR, cv2.INTER_CUBIC, cv2.INTER_CUBIC, cv2.INTER_LANCZOS4]))
    Y = cv2.resize(F2, (W, H), interpolation=cv2.INTER_AREA); O = cv2.subtract(cv2.resize(S2, (W, H), interpolation=cv2.INTER_AREA), Y)
    if full: return img[..., ::-1], Y, O, cv2.min(Y, cv2.resize(K2, (W, H), interpolation=cv2.INTER_AREA)), C[::2, ::2, ::-1], cols[0], style, tall, LINES
    return img[..., ::-1], Y, O, cv2.min(Y, cv2.resize(K2, (W, H), interpolation=cv2.INTER_AREA))   # RGB, the letters, their outline, the tashkeel among the letters

def init(seed):
    global FONTS
    R.seed(seed); np.random.seed(seed % 2**32)
    if FONTS is None: FONTS = fonts()

if __name__ == '__main__':
    n, seed, out = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
    init(seed); print(len(FONTS), 'fonts', len(WORDS), 'words', len(BG), 'pictures', flush=True)
    X = np.lib.format.open_memmap(out + '_x.npy', 'w+', np.uint8, (n, H, W, 3)); Y = np.lib.format.open_memmap(out + '_y.npy', 'w+', np.uint8, (n, H, W, 2)); i = bad = 0
    import time; t = time.time()
    while i < n:
        try: a, b, c, _ = sample()
        except Exception as e:
            bad += 1
            if bad < 4: import traceback; traceback.print_exc()
            continue
        X[i] = a; Y[i, ..., 0] = b; Y[i, ..., 1] = c; i += 1
    print(n, 'made in %.0f s' % (time.time() - t), bad, 'failed', flush=True)
