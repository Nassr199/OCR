"""lamheh.py OUT FONT…: fonts of which «له» at a word's beginning is one shape, as in many a subtitle: the «ه» of a word's beginning with the stem of the «ل»
rising from its top. None of the open fonts draws it so; each of these is one of them with that shape made of its own two letters (the fonts' names and
licences stay theirs; they are made to teach with, and are not given to anyone)."""
import sys, os, random, uharfbuzz as hb, pathops
from fontTools.ttLib import TTFont, newTable
from fontTools.ttLib.tables import otTables as ot
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.varLib import instancer
def shaped(data, text):
    f = hb.Font(hb.Face(data)); b = hb.Buffer(); b.add_str(text); b.guess_segment_properties(); hb.shape(f, b); return [i.codepoint for i in b.glyph_infos][::-1]      # as they are read
def made(path, out, R):
    f = TTFont(path)
    if 'fvar' in f:
        ax = {a.axisTag: a.defaultValue for a in f['fvar'].axes}
        if 'wght' in ax: w = [a for a in f['fvar'].axes if a.axisTag == 'wght'][0]; ax['wght'] = min(w.maxValue, R.choice([400, 600, 700, 700, 800]))
        f = instancer.instantiateVariableFont(f, ax)
    if 'glyf' not in f or 'GSUB' not in f: return 'no outlines of the kind'
    tmp = out + '.tmp'; f.save(tmp); data = open(tmp, 'rb').read(); os.remove(tmp); order = f.getGlyphOrder(); a = [order[g] for g in shaped(data, 'هد')]; b = [order[g] for g in shaped(data, 'لهد')]; c = [order[g] for g in shaped(data, 'لد')]
    if len(a) != 2 or len(b) != 3 or len(c) != 2: return f'letters of several parts {a} {b}'
    heh, lam, mid = a[0], b[0], b[1]; gs = f.getGlyphSet(); P = {}
    for n in (heh, lam): p = pathops.Path(); gs[n].draw(p.getPen(glyphSet=gs)); p.simplify(); P[n] = p
    hx0, hy0, hx1, hy1 = P[heh].bounds; lx0, ly0, lx1, ly1 = P[lam].bounds
    if ly1 < hy1 * 1.15: return 'the ل is no higher than the ه'
    # the top of the «ه»: where along it the highest place is
    top = max((q[1], q[0]) for _, pts in P[heh].segments for q in pts); cut = top[0] - .28 * (hy1 - max(0, hy0)); box = pathops.Path(); pen = box.getPen(); pen.moveTo((lx0 - 9, cut)); pen.lineTo((lx1 + 9, cut)); pen.lineTo((lx1 + 9, ly1 + 9)); pen.lineTo((lx0 - 9, ly1 + 9)); pen.closePath()
    stem = pathops.op(P[lam], box, pathops.PathOp.INTERSECTION); sx0, _, sx1, _ = stem.bounds
    if sx1 - sx0 > .8 * (hx1 - hx0): return 'no stem'
    d = top[1] - (sx0 + sx1) / 2 + R.uniform(-.06, .10) * (hx1 - hx0); d = min(d, hx1 - sx1 + .03 * (hx1 - hx0)); moved = pathops.Path(); q = moved.getPen(); 
    for op, pts in stem.segments: getattr(q, op)(*[(x + d, y) for x, y in pts])
    whole = pathops.op(P[heh], moved, pathops.PathOp.UNION); g = TTGlyphPen(None); whole.draw(Cu2QuPen(g, 1.0, reverse_direction=False)); name = 'lamheh.init'; f.setGlyphOrder(order + [name]); f['glyf'][name] = g.glyph(); f['glyf'][name].recalcBounds(f['glyf']); f['hmtx'][name] = (f['hmtx'][heh][0], int(f['glyf'][name].xMin))
    if 'GDEF' in f and f['GDEF'].table.GlyphClassDef: f['GDEF'].table.GlyphClassDef.classDefs[name] = 2
    # «ل» then «ه», once their shapes in the word are chosen, are that one
    t = f['GSUB'].table; l = ot.Lookup(); l.LookupType = 4; l.LookupFlag = 9; s = ot.LigatureSubst(); g = ot.Ligature(); g.LigGlyph = name; g.Component = [mid]; g.CompCount = 2; s.ligatures = {lam: [g]}; l.SubTable = [s]; l.SubTableCount = 1; t.LookupList.Lookup.append(l); t.LookupList.LookupCount = len(t.LookupList.Lookup); k = t.LookupList.LookupCount - 1
    rec = ot.FeatureRecord(); rec.FeatureTag = 'rlig'; rec.Feature = ot.Feature(); rec.Feature.FeatureParams = None; rec.Feature.LookupListIndex = [k]; rec.Feature.LookupCount = 1; F = t.FeatureList; F.FeatureRecord.append(rec); F.FeatureCount = len(F.FeatureRecord); n = F.FeatureCount - 1
    for sr in t.ScriptList.ScriptRecord:
        for ls in ([sr.Script.DefaultLangSys] if sr.Script.DefaultLangSys else []) + [x.LangSys for x in sr.Script.LangSysRecord]:
            have = [i for i in ls.FeatureIndex if F.FeatureRecord[i].FeatureTag == 'rlig']
            if have:
                for i in have:
                    q = F.FeatureRecord[i].Feature
                    if k not in q.LookupListIndex: q.LookupListIndex = sorted(q.LookupListIndex + [k]); q.LookupCount = len(q.LookupListIndex)
            else: ls.FeatureIndex = ls.FeatureIndex + [n]; ls.FeatureCount = len(ls.FeatureIndex)
    f.save(out); got = shaped(open(out, 'rb').read(), 'لهد')
    if len(got) != 2: os.remove(out); return 'the font does not join them'
    return None
if __name__ == '__main__':
    d = sys.argv[1]; os.makedirs(d, exist_ok=True); n = 0
    for p in sys.argv[2:]:
        o = f'{d}/{os.path.splitext(os.path.basename(p))[0]}__lh.ttf'
        try: e = made(p, o, random.Random(os.path.basename(p)))
        except Exception as x: e = repr(x)[:90]
        n += e is None
        if e and '-v' in os.environ.get('LH', ''): print(os.path.basename(p), e)
    print(n, 'of', len(sys.argv) - 2, 'fonts with «له» in one shape')
