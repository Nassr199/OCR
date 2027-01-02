"""near.py OUT SEED FONT…: fonts whose dots and hamzas stand otherwise than the font has them — nearer to their letter, up to touching it, two dots drawn
as one stroke, smaller or larger —, and whose letters are heavier: as subtitles' fonts, bold and small, have them on the screen. Each is one of the open
fonts with the parts of its own letters moved (the fonts' names and licences stay theirs; they are made to teach with, and are not given to anyone)."""
import sys, os, random, math, pathops, cv2, numpy as np
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.varLib import instancer
KEEP = [*range(0x20, 0x7f), *range(0x600, 0x700), 0xab, 0xbb, 0x2013, 0x2014, 0x2026, 0x201c, 0x201d, 0x200c, 0x200d, 0x200e, 0x200f]
def points(c, n=3):
    """points along a contour, its curves among them"""
    o = []; last = None
    for op, q in c.segments:
        if op == 'moveTo': last = q[0]; o.append(last)
        elif op == 'lineTo':
            for i in range(1, 5): o.append((last[0] + (q[0][0] - last[0]) * i / 4, last[1] + (q[0][1] - last[1]) * i / 4))
            last = q[0]
        elif op == 'curveTo':
            a, b, d = q
            for i in range(1, n + 1): t = i / n; u = 1 - t; o.append(tuple(u**3 * last[k] + 3 * u * u * t * a[k] + 3 * u * t * t * b[k] + t**3 * d[k] for k in (0, 1)))
            last = d
        elif op == 'qCurveTo':
            P = [*q]
            if P[-1] is None: P = P[:-1]; last = tuple((P[0][k] + P[-1][k]) / 2 for k in (0, 1)); P.append(last)      # a contour with no point of its own on it
            for i in range(len(P) - 1):
                a = P[i]; d = P[i + 1] if i == len(P) - 2 else ((P[i][0] + P[i + 1][0]) / 2, (P[i][1] + P[i + 1][1]) / 2)
                for j in range(1, n + 1): t = j / n; u = 1 - t; o.append(tuple(u * u * last[k] + 2 * u * t * a[k] + t * t * d[k] for k in (0, 1)))
                last = d
    return np.float32(o)
def islands(p):
    """the parts of a glyph that touch no other: [(its contours, its points, its box)], the largest first"""
    C = [(c, points(c)) for c in p.contours]; C = [(c, q, (*q.min(0), *q.max(0))) for c, q in C if len(q) > 2]; C.sort(key=lambda x: -(x[2][2] - x[2][0]) * (x[2][3] - x[2][1])); o = []
    for c, q, b in C:
        for r in o:
            if cv2.pointPolygonTest(r[1].reshape(-1, 1, 2), (float(q[0][0]), float(q[0][1])), False) > 0: r[0].append(c); break
        else: o.append([[c], q, b])
    return o
def made(path, out, R, note=[]):
    f = TTFont(path)
    if 'fvar' in f:
        ax = {a.axisTag: a.defaultValue for a in f['fvar'].axes}
        if 'wght' in ax: w = [a for a in f['fvar'].axes if a.axisTag == 'wght'][0]; ax['wght'] = min(w.maxValue, R.choice([400, 500, 600, 700, 700, 800]))
        f = instancer.instantiateVariableFont(f, ax)
    if 'glyf' not in f or 'GSUB' not in f: return 'no outlines of the kind'
    o = subset.Options(); o.layout_features = ['*']; o.glyph_names = True; o.notdef_outline = True; o.hinting = False; o.drop_tables += ['DSIG', 'STAT', 'MVAR', 'HVAR']; s = subset.Subsetter(o); s.populate(unicodes=KEEP); s.subset(f)
    em = f['head'].unitsPerEm; near = R.choice([.35, .6, .8, .95, 1.02, 1.08, 1.15, 1.2]); size = R.uniform(.72, 1.25); one = R.random() < .4; more = R.choice([0, 0, R.uniform(.008, .05)]) * em; gs = f.getGlyphSet(); names = [n for n in f.getGlyphOrder() if n != '.notdef']; new = {}; moved = 0
    for n in names:
        p = pathops.Path(); gs[n].draw(p.getPen(glyphSet=gs))
        try: p.simplify(fix_winding=True)
        except Exception: continue
        I = islands(p)
        if not I: continue
        area = lambda b: (b[2] - b[0]) * (b[3] - b[1]); body = I[0]; marks = [i for i in I[1:] if area(i[2]) < .4 * area(body[2]) and i[2][3] - i[2][1] < .42 * em and i[2][2] - i[2][0] < .5 * em]; rest = [i for i in I if not any(i is m for m in marks)]
        groups = []
        for m in marks:
            c = ((m[2][0] + m[2][2]) / 2, (m[2][1] + m[2][3]) / 2); w = max(m[2][2] - m[2][0], m[2][3] - m[2][1])
            for g in groups:
                if any(math.hypot(c[0] - d[0], c[1] - d[1]) < 1.25 * (w + v) / 2 + .03 * em for _, d, v in g): g.append((m, c, w)); break
            else: groups.append([(m, c, w)])
        whole = pathops.Path(); pen = whole.getPen()
        def put(cs, fn):
            for c in cs:
                for op, q in c.segments: getattr(pen, op)(*[None if x is None else fn(*x) for x in q])
        for i in rest: put(i[0], lambda x, y: (x, y))
        B = np.concatenate([i[1] for i in rest])
        for g in groups:
            P = np.concatenate([m[1] for m, _, _ in g]); c = (P.min(0) + P.max(0)) / 2; k = size * R.uniform(.95, 1.05); sx = .62 if one and len(g) == 2 and abs(g[0][1][1] - g[1][1][1]) < .4 * g[0][2] else 1.
            # each mark about its own middle, the middles about the group's
            def at(m, d):
                e = (c[0] + (d[0] - c[0]) * k * sx, c[1] + (d[1] - c[1]) * k); return lambda x, y: (e[0] + (x - d[0]) * k, e[1] + (y - d[1]) * k)
            F = [(m, at(m, d)) for m, d, _ in g]; Q = np.float32([fn(*x) for m, fn in F for x in m[1]]); D = np.hypot(Q[:, None, 0] - B[None, ::2, 0], Q[:, None, 1] - B[None, ::2, 1]); a, b = np.unravel_index(D.argmin(), D.shape); v = B[::2][b] - Q[a]; l = float(D[a, b])
            if l > .3 * em or l < 1: v = v * 0
            v = v * near if near < 1 else v * (1 + (near - 1) * .12 * em / max(l, 1)); moved += 1
            for m, fn in F: put(m[0], lambda x, y, fn=fn: tuple(np.add(fn(x, y), v)))
        try:
            if more > 0: t = pathops.Path(whole); t.stroke(more, pathops.LineCap.ROUND_CAP, pathops.LineJoin.ROUND_JOIN, 4); whole = pathops.op(whole, t, pathops.PathOp.UNION)
            whole.simplify(fix_winding=True); g = TTGlyphPen(None); whole.draw(Cu2QuPen(g, em / 1000, reverse_direction=False)); new[n] = g.glyph()
        except Exception: continue
    if moved < 40: return f'{moved} marks only'
    for n, g in new.items(): f['glyf'][n] = g; g.recalcBounds(f['glyf']); f['hmtx'][n] = (f['hmtx'][n][0], int(getattr(g, 'xMin', 0) or 0))
    f.save(out); note[:] = [f'near {near} size {size:.2f} one {one} more {more / em:.3f} moved {moved}']; return None
if __name__ == '__main__':
    d, seed = sys.argv[1], sys.argv[2]; os.makedirs(d, exist_ok=True); n = 0
    for p in sys.argv[3:]:
        o = f'{d}/{os.path.splitext(os.path.basename(p))[0]}__nr{seed}.ttf'; note = []
        try: e = made(p, o, random.Random(seed + os.path.basename(p)), note)
        except Exception as x: e = repr(x)[:90]
        n += e is None
        if '-v' in os.environ.get('LH', ''): print(os.path.basename(p), e or note[0])
    print(n, 'of', len(sys.argv) - 3, 'fonts with their marks otherwise')
