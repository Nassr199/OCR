"""Lines to learn reading from: Arabic text in many fonts as the page shows it (letters alone), with what a video and the letters' separation do to them."""
import numpy as np, cv2, random, re
from PIL import Image, ImageDraw
import gen
from gen import R, MARKS
CH = 'ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىيپچڤگ' + '0123456789' + '٠١٢٣٤٥٦٧٨٩' + ' .,،؛:؟!-"()«»…~*/%' + 'L'
IDX = {c: i + 1 for i, c in enumerate(CH)}      # 0: nothing
HT, TALL = 56, 26
LET = 'ابتثجحخدذرزسشصضطظعغفقكلمنهويأإآةىئؤء'
FREQ = 'اااااااابببتتتتثجججحححخخددددذرررررزسسسسشششصصضطططظعععغفففقققكككللللللممممممننننننههههوووووويييييييي'
def pseudo():
    """A word that is none: letters as they come, so that shapes are read and words are not guessed."""
    n = R.choices([1, 2, 3, 4, 5, 6, 7, 8], [2, 6, 18, 24, 22, 14, 9, 5])[0]
    if R.random() < 0.6:
        w = ''.join(R.choice(FREQ) for _ in range(n))
        if R.random() < .3: w = R.choice(['ال', 'أ', 'إ', 'آ', 'و', 'لل', 'ل', 'أ', 'ف']) + w
        if R.random() < .3: w += R.choice(['ة', 'ى', 'ه', 'ها', 'اء', 'ئ', 'ؤ', 'ء', 'أ', 'ي', 'ين', 'ون', 'ات', 'يآ', 'اا'])
        return w
    w = list(gen.WORDS[int(len(gen.WORDS) * R.random() ** 1.5)])        # a word with some of its letters changed
    for _ in range(R.choice([1, 1, 2, 3])):
        i = R.randrange(len(w)); k = R.random()
        if k < .7: w[i] = R.choice(LET[:-7] if 0 < i < len(w) - 1 else LET)
        elif k < .85: w.insert(i, R.choice(FREQ))
        elif len(w) > 1: del w[i]
    return ''.join(w)
SAME = [set('بتثنيئ'), set('جحخ'), set('دذ'), set('رز'), set('سش'), set('صض'), set('طظ'), set('عغ'), set('فق'), set('هة'), set('ىي'), set('اأإآ'), set('وؤ'), set('كگ'), set('فمه')]
def twin():
    """A word with a letter turned into one that looks like it."""
    w = list(gen.WORDS[int(len(gen.WORDS) * R.random() ** 1.8)]); at = [i for i, c in enumerate(w) if any(c in s for s in SAME)]
    if at:
        i = R.choice(at); s = sorted(R.choice([s for s in SAME if w[i] in s]) - {w[i]}); c = R.choice(s)
        if not (c in 'ةى' and i < len(w) - 1): w[i] = c
    return ''.join(w)
def text():
    o = []
    for _ in range(R.choices([1, 2, 3, 4, 5, 6, 7, 8, 9], [10, 12, 14, 16, 16, 12, 9, 6, 5])[0]):
        k = R.random()
        w = gen.WORDS[int(len(gen.WORDS) * R.random() ** 2.0)] if k < .42 else twin() if k < .70 else pseudo() if k < .955 else str(R.randint(0, 9999)) if k < .975 else ''.join(R.choice('٠١٢٣٤٥٦٧٨٩') for _ in range(R.randint(1, 4))) if k < .982 else ''.join(R.choice('abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ') for _ in range(R.randint(1, 7)))
        k = R.random()
        if k < .05: w = ''.join(c + (R.choice(MARKS) if c in LET and R.random() < .6 else '') for c in w)
        elif k < .15 and w[-1:] in LET: w += R.choice('\u064b\u064b\u064b\u0651\u064c\u064d\u0652')
        elif k < .19 and len(w) > 2 and w[1] in LET: w = w[:2] + R.choice('\u0651\u064e\u064f\u0650') + w[2:]
        k = R.random()
        if k > .82: w += R.choice(['...', '!', '؟', '.', '،', ',', '،', '؟!', '…', ':', '؛', ' -', '..', '!!', '....'])
        elif k > .79: w = R.choice(['"%s"', '(%s)', '«%s»', '- %s', '-%s', '...%s', '%s-', '"%s', '%s"', '%s,', '~%s~']) % w
        o.append(w)
    t = ''
    for w in o: t += ('' if not t else '' if R.random() < .03 and t[-1] in '.,،!؟' else ' ') + w
    return t
def label(t):
    """What is seen from right to left: numbers and foreign words run the other way."""
    t = ''.join(c for c in t if c not in MARKS); t = re.sub('[“”„]', '"', re.sub(r'[A-Za-z]', 'L', t))
    t = re.sub(r'[0-9٠-٩L]+(?:[.,:/][0-9٠-٩L]+)*', lambda m: m.group()[::-1], t); return t.strip()
def scene(o):
    """What the scene leaves on a page: strokes in the letters' own colour that touch or cross them, and places where it took a bite of one."""
    h, w = o.shape
    for _ in range(R.choice([1, 1, 2, 2, 3, 4, 6]) if w > 160 else R.choice([1, 1, 2])):
        x, y = R.uniform(0, w), R.uniform(0, h); a = R.uniform(0, 6.283); n = R.uniform(4, 34); t = R.choice([1, 1, 1, 2, 2, 3, 4]); v = R.uniform(.45, 1); k = R.random()
        if k < .62:                                                             # a stroke, straight or bent
            b = R.uniform(-1.6, 1.6); u = np.linspace(0, 1, 9); p = np.stack([x + np.cumsum(np.cos(a + b * u)) * n / 9, y + np.cumsum(np.sin(a + b * u)) * n / 9], 1)
            m = np.zeros_like(o); cv2.polylines(m, [np.int32(p * 16)], False, v, t, cv2.LINE_AA, 4); np.maximum(o, m, out=o)
        elif k < .74:                                                           # a corner of something
            r = R.uniform(3, 9); p = np.int32([[(x + r * np.cos(q + a)) * 16, (y + r * np.sin(q + a) * R.uniform(.3, 1)) * 16] for q in (0, 2.1, 4.2)]); m = np.zeros_like(o); cv2.fillPoly(m, [p], v, cv2.LINE_AA, 4); np.maximum(o, m, out=o)
        else:                                                                   # a bite
            m = np.ones_like(o); q = (int(x + np.cos(a) * n * .6), int(y + np.sin(a) * n * .6)); cv2.line(m, (int(x), int(y)), q, 1 - v, R.choice([1, 1, 2, 3]), cv2.LINE_AA); o *= np.clip(m, 0, 1)
def line():
    p, k, has = R.choice(gen.FONTS); big = R.uniform(40, 60); f = gen.font(p, max(8, int(round(big / k))))
    t = ''.join(c for c in text() if ord(c) in has or c == ' '); t = re.sub(' +', ' ', t).strip(); y = label(t)
    if not y or any(c not in IDX for c in y): return None
    pad = 6; b = f.getbbox(t, direction='rtl', language='ar'); w, h = b[2] - b[0] + 2 * pad, b[3] - b[1] + 2 * pad
    if w < 8 or h < 8 or w > 2600 or h > 400: return None
    m = Image.new('L', (w, h), 0); ImageDraw.Draw(m).text((pad - b[0], pad - b[1]), t, font=f, fill=255, direction='rtl', language='ar'); m = np.asarray(m).astype(np.float32) / 255
    if R.random() < .25:
        q = R.uniform(-.05, .28); M = np.float32([[1, q, 0 if q > 0 else -q * h], [0, 1, 0]]); m = cv2.warpAffine(m, M, (w + int(abs(q) * h) + 1, h))
    if R.random() < .5:                                                         # thinner or fatter strokes
        s = R.uniform(.5, 1.3); g = cv2.GaussianBlur(m, (0, 0), s); c = R.uniform(.28, .72); m = np.clip((g - c) * R.uniform(1.5, 4) + .5, 0, 1)
    a = R.uniform(.84, 1.2) if R.random() < .4 else 1.0                         # a picture's pixels are not always square
    h, w = m.shape; e = R.uniform(1.0, big / 11) if R.random() < .75 else 1.0      # the video's own size
    lo = cv2.resize(m, (max(4, int(w * a / e)), max(4, int(h / e))), interpolation=cv2.INTER_AREA)
    if R.random() < .5: lo = cv2.GaussianBlur(lo, (0, 0), R.uniform(.25, .75))
    if R.random() < .4: lo = lo + np.random.standard_normal(lo.shape).astype(np.float32) * R.uniform(.01, .10) * (cv2.dilate((lo > .1).astype(np.uint8), np.ones((3, 3), np.uint8)))
    m = cv2.resize(np.clip(lo, 0, 1), (max(4, int(w * a)), h), interpolation=cv2.INTER_CUBIC); h, w = m.shape
    if R.random() < .3:                                                         # faint places
        n = cv2.resize(np.random.random((max(2, h // 20), max(2, w // 20))).astype(np.float32), (w, h), interpolation=cv2.INTER_CUBIC); m = m * np.clip(1.25 - R.uniform(.3, 1.1) * np.clip((n - R.uniform(.5, .8)) * 4, 0, 1), 0, 1)
    c = R.uniform(.12, .55); g = R.uniform(.15, .8); m = np.clip((m - c) / g + (.5 if g < .5 else .2), 0, 1) if R.random() < .7 else np.clip(m, 0, 1)
    # its size, by its tallest shape, as the app takes it
    n, _, st, _ = cv2.connectedComponentsWithStats((m > .5).astype(np.uint8), connectivity=8)
    if n < 2: return None
    tall = max(st[i][3] for i in range(1, n)); on = np.where((m > .4).any(1))[0]; x0 = np.where((m > .4).any(0))[0]
    z = TALL * 1.25 / tall * R.uniform(.82, 1.15); z = min(z, (HT - 4) / (on[-1] - on[0] + 1)); ow = max(8, int(round((x0[-1] - x0[0] + 1) * z)) + R.randint(4, 14))
    cy = (on[0] + on[-1] + 1) / 2 + R.uniform(-3, 3) / z; M = np.float32([[z, 0, -x0[0] * z + R.randint(1, 5)], [0, z, HT / 2 - cy * z]])
    src = cv2.GaussianBlur(m, (0, 0), .45 / z) if z < .8 else m; o = cv2.warpAffine(src, M, (ow, HT), flags=cv2.INTER_LINEAR)
    k = R.random()
    if k < .3:                                                                  # bits of the scene beside the letters
        for _ in range(R.randint(1, 5)):
            x, yy = R.randint(0, ow - 1), R.randint(0, HT - 1); r = R.randint(1, 4); v = R.uniform(.2, .9)
            if o[max(0, yy - r - 3):yy + r + 4, max(0, x - r - 3):x + r + 4].max(initial=0) > .2: continue
            if R.random() < .6: cv2.line(o, (x, yy), (x + R.randint(-5, 5), yy + R.randint(-5, 5)), v, 1, cv2.LINE_AA)
            elif r <= 1: cv2.circle(o, (x, yy), r, v * .6, -1, cv2.LINE_AA)
    elif k < .62: scene(o)
    return (np.clip(o, 0, 1) * 255).round().astype(np.uint8), y
if __name__ == '__main__':
    import time
    gen.init(5); t = time.time(); o = []; bad = 0
    while len(o) < 400:
        try: g = line()
        except Exception as e:
            bad += 1
            if bad < 5: import traceback; traceback.print_exc()
            continue
        if g: o.append(g)
    print('400 in %.1f s, %d bad, %d classes' % (time.time() - t, bad, len(CH) + 1), 'mean width', np.mean([a.shape[1] for a, _ in o]), 'letters', np.mean([len(y) for _, y in o]))
    w = 900; r = []
    for a, y in o[:26]: r.append(cv2.copyMakeBorder(255 - a[:, :w], 0, 3, 0, max(0, w - a.shape[1]), cv2.BORDER_CONSTANT, value=128)); print(y)
    cv2.imwrite('/tmp/rec.png', np.hstack([np.vstack(r[:13]), np.vstack(r[13:26])]))
