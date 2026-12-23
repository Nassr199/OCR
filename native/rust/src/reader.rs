//! The reader of a subtitle's rows (3.0.53). A row is shown to it as three pictures, one upon another: the picture in
//! its own colours, the page the closer made of it, and the page of its closed shapes ([rows]); so what one of them
//! lost or never had — a dot, an outline that runs into the scene — is there in the others. It says of every place of the
//! row, right to left, which letter ends there ([Reader::see]); a line in doubt is looked at again, its letters leant
//! otherwise ([looks]). What it says is learned further from the work's own lines (`letters_of.rs`).

use crate::letters_of::Top;
use crate::net::{half, Net, Planes};

pub const HIGH: usize = 48;
/// A row's tallest letters are brought to this height, and it is made a quarter wider than it is.
const TALL: f32 = 24.0;
const WIDER: f32 = 1.25;
/// What is kept around a row's letters, in the height of the tallest.
const BESIDE: f32 = 0.6;
/// No row is longer (some hundred and fifty letters).
const MOST: usize = 2048;

pub struct Reader {
    net: Net,
    pub top: Top,
    /// the letters its classes stand for, from class 1 on
    pub letters: String,
}

/// What was seen at the places of a line, right to left, a row after a row (`rows`: how many places each has): `traits` bytes
/// each, less 128, times `by`.
pub struct Seen {
    pub rows: Vec<usize>,
    pub by: f32,
    pub seen: Vec<u8>,
}

/// A page of a line: a byte a pixel, 0 where a letter is, 255 paper. It shows what the picture shows, at a size of its own.
#[derive(Clone, Copy)]
pub struct Page<'a> {
    pub px: &'a [u8],
    pub w: usize,
    pub h: usize,
}

/// The line's picture, 0xAARRGGBB a pixel.
#[derive(Clone, Copy)]
pub struct Picture<'a> {
    pub px: &'a [i32],
    pub w: usize,
    pub h: usize,
}

/// A row of text on a page: from where to where, the middle of its height, in the page's pixels.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Band {
    pub x0: f32,
    pub x1: f32,
    pub mid: f32,
}

impl Reader {
    /// The app's file: "HSR3", the letters, the network, its last step.
    pub fn load(b: &[u8]) -> Option<Reader> {
        let u32_at = |i: usize| -> Option<usize> { Some(u32::from_le_bytes(b.get(i..i + 4)?.try_into().ok()?) as usize) };
        if b.get(0..4)? != b"HSR3" {
            return None;
        }
        let (a, n, traits) = (u32_at(4)?, u32_at(8)?, u32_at(12)?);
        let letters = std::str::from_utf8(b.get(16..16usize.checked_add(a)?)?).ok()?.to_string();
        let net = Net::load(b.get(16 + a..(16 + a).checked_add(n)?)?)?;
        let classes = letters.chars().count() + 1;
        let rest = b.get(16 + a + n..)?;
        if traits == 0 || traits > 1024 || rest.len() != 2 * classes * (traits + 1) {
            return None;
        }
        let v: Vec<f32> = rest.chunks_exact(2).map(|q| half(u16::from_le_bytes([q[0], q[1]]))).collect();
        let (w, bias) = v.split_at(classes * traits);
        Some(Reader { net, top: Top { classes, traits, w: w.to_vec(), b: bias.to_vec() }, letters })
    }

    /// What it sees of a line's rows at its `look`th look ([looks]). None when there is no row.
    pub fn see(&self, rows: &[Row], look: usize) -> Option<Seen> {
        let leans = leans_of(rows);
        let f = self.top.traits;
        let mut all: Vec<f32> = Vec::new();
        let mut places = Vec::new();
        for (r, q) in rows.iter().zip(leans) {
            let (lean, wide) = *looks(q).get(look)?;
            let (w, d) = leant(r, lean, wide)?;
            let p = self.net.run(Planes { c: 5, h: HIGH, w: w.div_ceil(4) * 4, d })?.into_iter().next()?;
            if p.h != 1 || p.c != f {
                return None;
            }
            let many = w.div_ceil(4).min(p.w);
            for t in (0..many).rev() {
                all.extend((0..f).map(|c| p.d[c * p.w + t]));
            }
            places.push(many);
        }
        if all.is_empty() {
            return None;
        }
        let most = all.iter().fold(1e-6f32, |a, v| a.max(v.abs()));
        Some(Seen { rows: places, by: most / 127.0, seen: all.iter().map(|v| ((v / most * 127.0).round() + 128.0) as u8).collect() })
    }

}

/// A row of a line, cut out to be read: `w` wide and [HIGH] high, a byte for each of its five planes (blue, green, red of the
/// picture, and the two pages) at each place, plane after plane.
pub struct Row {
    pub w: usize,
    pub px: Vec<u8>,
}

/// The rows of a line — its `picture`, and one page of it or two —, from the top down. `tall`: the height of the tallest
/// letters on the first page there is.
pub fn rows(picture: Picture, net: Option<Page>, shapes: Option<Page>, tall: f32) -> Vec<Row> {
    let (first, other) = match (net, shapes) {
        (Some(n), s) => (n, s),
        (None, Some(s)) => (s, None),
        _ => return Vec::new(),
    };
    bands(first, other, tall).into_iter().map(|b| row(picture, net, shapes, first, b, tall)).collect()
}

struct Shape {
    x0: usize,
    y0: usize,
    x1: usize,
    y1: usize,
    n: usize,
}

/// The letters of a page: its shapes that are large enough for one (`least`: how many times their pixels make the square of
/// a letter's height), and no higher than one is.
fn letters(p: Page, tall: f32, least: f32) -> Vec<Shape> {
    shapes(p).into_iter().filter(|s| {
        let high = (s.y1 - s.y0) as f32;
        s.n as f32 * least >= tall * tall && high >= tall * 0.3 && high <= tall * 2.4
    }).collect()
}

/// The rows of text of a page, from the top down: letters that stand beside one another. Where either page has more on a row
/// a word further on — a thin «أ» by itself, a word the first page lost —, the row goes on to it.
pub fn bands(page: Page, other: Option<Page>, tall: f32) -> Vec<Band> {
    if !(tall >= 4.0) {
        return Vec::new();
    }
    struct Row {
        y0: f32,
        y1: f32,
        ink: usize,
        // its letters' own bounds, and the middle of each times its ink
        b: [f32; 4],
        at: f32,
    }
    let mut big = letters(page, tall, 20.0);
    big.sort_by_key(|s| std::cmp::Reverse(s.n));
    let mut rows: Vec<Row> = Vec::new();
    for s in &big {
        let (x0, x1, y0, y1) = (s.x0 as f32, s.x1 as f32, s.y0 as f32, s.y1 as f32);
        let beside = |r: &Row| y1.min(r.y1) - y0.max(r.y0);
        match rows.iter_mut().max_by(|a, b| beside(a).total_cmp(&beside(b))) {
            Some(r) if beside(r) * 2.0 >= (y1 - y0).min(r.y1 - r.y0) => {
                r.y0 = r.y0.min(y0.max(r.y0 - tall / 4.0));
                r.y1 = r.y1.max(y1.min(r.y1 + tall / 4.0));
                r.ink += s.n;
                r.at += s.n as f32 * (y0 + y1) / 2.0;
                r.b = [r.b[0].min(x0), r.b[1].min(y0), r.b[2].max(x1), r.b[3].max(y1)];
            }
            _ => rows.push(Row { y0, y1, ink: s.n, b: [x0, y0, x1, y1], at: s.n as f32 * (y0 + y1) / 2.0 }),
        }
    }
    // letters that hang low stand beside no other: they are of the row whose middle is near theirs — two rows' are farther apart than a letter is high
    rows.sort_by_key(|r| std::cmp::Reverse(r.ink));
    let mut k = 1;
    while k < rows.len() {
        let mid = |r: &Row| r.at / r.ink as f32;
        match (0..k).find(|&j| (mid(&rows[j]) - mid(&rows[k])).abs() < tall * 0.7) {
            Some(j) => {
                let q = rows.remove(k);
                let r = &mut rows[j];
                (r.y0, r.y1, r.ink, r.at) = (r.y0.min(q.y0), r.y1.max(q.y1), r.ink + q.ink, r.at + q.at);
                r.b = [r.b[0].min(q.b[0]), r.b[1].min(q.b[1]), r.b[2].max(q.b[2]), r.b[3].max(q.b[3])];
            }
            None => k += 1,
        }
    }
    let most = rows.iter().map(|r| r.ink).max().unwrap_or(0);
    rows.retain(|r| r.ink * 12 >= most || r.ink as f32 >= tall * tall);
    rows.sort_by(|a, b| (a.y0 + a.y1).total_cmp(&(b.y0 + b.y1)));
    let mut more: Vec<[f32; 4]> = Vec::new();
    for o in [Some(page), other].into_iter().flatten() {
        let (kx, ky) = (page.w as f32 / o.w as f32, page.h as f32 / o.h as f32);
        more.extend(letters(o, tall / ky, 60.0).iter().map(|s| [s.x0 as f32 * kx, s.y0 as f32 * ky, s.x1 as f32 * kx, s.y1 as f32 * ky]));
    }
    more.sort_by(|a, b| a[0].total_cmp(&b[0]));
    for r in &mut rows {
        let on = |s: &[f32; 4]| (s[3].min(r.y1) - s[1].max(r.y0)) * 2.0 >= (s[3] - s[1]).min(r.y1 - r.y0);
        for s in more.iter().filter(|s| on(s)) {
            if s[0] <= r.b[2] + tall * 1.3 && s[2] > r.b[2] { r.b[2] = s[2] }
        }
        for s in more.iter().rev().filter(|s| on(s)) {
            if s[2] >= r.b[0] - tall * 1.3 && s[0] < r.b[0] { r.b[0] = s[0] }
        }
    }
    rows.iter().map(|r| Band { x0: r.b[0] - BESIDE * tall, x1: r.b[2] + BESIDE * tall, mid: (r.b[1] + r.b[3]) / 2.0 }).collect()
}

/// Every shape of the page (what is more ink than paper, eight neighbours): its box, and how many pixels it has.
fn shapes(p: Page) -> Vec<Shape> {
    let (w, h) = (p.w, p.h);
    let mut seen = vec![false; w * h];
    let mut out: Vec<Shape> = Vec::new();
    let mut stack: Vec<usize> = Vec::new();
    for s in 0..w * h {
        if seen[s] || p.px[s] >= 128 {
            continue;
        }
        let mut b = Shape { x0: w, y0: h, x1: 0, y1: 0, n: 0 };
        seen[s] = true;
        stack.push(s);
        while let Some(i) = stack.pop() {
            let (x, y) = (i % w, i / w);
            b.x0 = b.x0.min(x);
            b.y0 = b.y0.min(y);
            b.x1 = b.x1.max(x + 1);
            b.y1 = b.y1.max(y + 1);
            b.n += 1;
            for v in y.saturating_sub(1)..(y + 2).min(h) {
                for u in x.saturating_sub(1)..(x + 2).min(w) {
                    let j = v * w + u;
                    if !seen[j] && p.px[j] < 128 {
                        seen[j] = true;
                        stack.push(j);
                    }
                }
            }
        }
        out.push(b);
    }
    out
}

/// The row `b` of the page `first`, letters [TALL] high and a quarter wider than they are. A page that is missing is paper.
fn row(picture: Picture, net: Option<Page>, shapes: Option<Page>, first: Page, b: Band, tall: f32) -> Row {
    let z = TALL / tall;
    let w = (((b.x1 - b.x0) * z * WIDER).round() as usize).clamp(8, MOST);
    let mut px = Vec::with_capacity(5 * HIGH * w);
    let mut plane = |w0: usize, h0: usize, beyond: Option<f32>, at: &dyn Fn(usize) -> f32| {
        // where the first page's pixels lie in this one, that shows the same
        let (kx, ky) = (w0 as f32 / first.w as f32, h0 as f32 / first.h as f32);
        px.extend(shown([b.x0 * kx, b.mid * ky], [z * WIDER / kx, z / ky], w, w0, h0, beyond, at).iter().map(|v| (v + 0.5).clamp(0.0, 255.0) as u8));
    };
    for k in 0..3 {
        plane(picture.w, picture.h, None, &|i| ((picture.px[i] >> (8 * k)) & 255) as f32);
    }
    for p in [net, shapes] {
        match p {
            Some(p) => plane(p.w, p.h, Some(255.0), &|i| p.px[i] as f32),
            None => plane(1, 1, Some(255.0), &|_| 255.0),
        }
    }
    Row { w, px }
}

/// The reader's looks at a row whose letters lean by `lean` ([leans_of]): how far they are leant to the left at the top, as a
/// part of their height, and how much wider they are made. The first is the one it reads best by itself. Most subtitles'
/// letters are upright or lean to the right, as in italics; those that lean to the left are leant the other way.
pub fn looks(lean: f32) -> [(f32, f32); 3] {
    let q = lean.max(-0.4);
    if q < -0.08 { [(q / 2.0, 1.12), (0.0, 1.0), (q, 1.0)] } else { [(0.1, 1.12), (0.0, 1.0), (0.2, 1.0)] }
}

/// The leans a row is tried at: 25 of them, from 0.6 of its height to the left on, 0.05 from one to the next.
const LEANS: usize = 25;

/// How far the letters of each of a line's rows lean to the right at the top, as a part of their height. The rows lean alike,
/// unless one plainly does not: a subtitle over the names of a film's credits.
pub fn leans_of(rows: &[Row]) -> Vec<f32> {
    let e: Vec<[f64; LEANS]> = rows.iter().map(unequal).collect();
    // of two that are the same, the one nearer to upright
    let far = |k: usize| k.abs_diff(LEANS / 2);
    let most = |f: &dyn Fn(usize) -> f64| (0..LEANS).max_by(|&a, &b| f(a).total_cmp(&f(b)).then(far(b).cmp(&far(a)))).unwrap_or(LEANS / 2);
    let all = most(&|k| e.iter().map(|q| q[k]).sum());
    e.iter()
        .map(|q| {
            let own = most(&|k| q[k]);
            let k = if q[all] >= 0.9 * q[own] { all } else { own };
            (k as f32 - (LEANS / 2) as f32) * 0.05
        })
        .collect()
}

/// How unlike its neighbours each column of a row is, at each of the leans: put upright, its upright strokes stand over themselves.
fn unequal(r: &Row) -> [f64; LEANS] {
    const BELL: f32 = 1.2;
    let bell: Vec<f32> = (-5..=5).map(|i: i32| (-0.5 * (i as f32 / BELL).powi(2)).exp()).collect();
    let mut o = [0f64; LEANS];
    if r.px.len() != 5 * HIGH * r.w {
        return o;
    }
    let half = (HIGH / 2) as f32;
    let ink: Vec<(f32, f32)> = (0..HIGH * r.w).filter(|i| r.px[3 * HIGH * r.w + i].min(r.px[4 * HIGH * r.w + i]) < 127).map(|i| ((i % r.w) as f32, half - (i / r.w) as f32)).collect();
    for (k, v) in o.iter_mut().enumerate() {
        let q = (k as f32 - (LEANS / 2) as f32) * 0.05;
        let mut c = vec![0f32; r.w + HIGH + 2];
        for &(x, y) in &ink {
            // (not whole places: letters that are not leant would be the sharper for it)
            let to = x - q * y + half + 0.29;
            let i = to as usize;
            c[i] += 1.0 - (to - i as f32);
            c[i + 1] += to - i as f32;
        }
        let soft: Vec<f32> = (0..c.len()).map(|i| bell.iter().enumerate().map(|(j, b)| c.get((i + j).wrapping_sub(5)).map_or(0.0, |v| v * b)).sum()).collect();
        *v = soft.windows(2).map(|w| ((w[1] - w[0]) as f64).powi(2)).sum();
    }
    o
}

/// A row as the network takes it: its width, and its planes, each as wide as that made whole fours; leant and widened ([looks]).
fn leant(r: &Row, lean: f32, wide: f32) -> Option<(usize, Vec<f32>)> {
    if r.w == 0 || r.px.len() != 5 * HIGH * r.w || !(0.5..=2.0).contains(&wide) || lean.abs() > 1.0 {
        return None;
    }
    let half = (HIGH / 2) as f32;
    let more = if lean == 0.0 { 0 } else { (lean.abs() * half) as usize + 1 };
    let w = (((r.w + 2 * more) as f32 * wide).round() as usize).max(8);
    let pw = w.div_ceil(4) * 4;
    let mut d = vec![0f32; 5 * HIGH * pw];
    for k in 0..5 {
        for y in 0..HIGH {
            let from = &r.px[(k * HIGH + y) * r.w..(k * HIGH + y + 1) * r.w];
            // beyond the row's ends the picture is as it is there, and a page is paper
            let at = |i: isize| -> f32 {
                if k < 3 { from[i.clamp(0, r.w as isize - 1) as usize] as f32 } else { from.get(i as usize).map_or(255.0, |&v| v as f32) }
            };
            let to = &mut d[(k * HIGH + y) * pw..][..w];
            let begin = (half - y as f32) * lean - more as f32;
            for (x, o) in to.iter_mut().enumerate() {
                let sx = x as f32 / wide + begin;
                let i = sx.floor();
                let f = sx - i;
                let v = if f == 0.0 { at(i as isize) } else { at(i as isize) * (1.0 - f) + at(i as isize + 1) * f };
                *o = v * (1.0 / 127.5) - 1.0;
            }
        }
    }
    Some((w, d))
}

/// [HIGH] rows of `w` pixels of a plane of w0 × h0: from the column `from[0]`, around the row `from[1]`, `by` times its size.
/// Beyond its edges is `beyond`, or its edge.
fn shown(from: [f32; 2], by: [f32; 2], w: usize, w0: usize, h0: usize, beyond: Option<f32>, at: &dyn Fn(usize) -> f32) -> Vec<f32> {
    let bell = if by[1] < 0.8 { 0.42 / by[1] } else { 0.0 };
    let more = (bell * 4.0).ceil() as isize + 1;
    let (ax, ay) = (from[0].floor() as isize - more, (from[1] - HIGH as f32 / 2.0 / by[1]).floor() as isize - more);
    let cw = (w as f32 / by[0]).ceil() as usize + 2 * more as usize + 2;
    let ch = (HIGH as f32 / by[1]).ceil() as usize + 2 * more as usize + 2;
    let mut part = vec![0f32; cw * ch];
    for y in 0..ch {
        for x in 0..cw {
            let (u, v) = (ax + x as isize, ay + y as isize);
            let out = u < 0 || v < 0 || u >= w0 as isize || v >= h0 as isize;
            part[y * cw + x] = match beyond {
                Some(b) if out => b,
                _ => at(v.clamp(0, h0 as isize - 1) as usize * w0 + u.clamp(0, w0 as isize - 1) as usize),
            };
        }
    }
    if bell > 0.0 {
        blur(&mut part, cw, ch, bell);
    }
    let mut o = vec![0f32; w * HIGH];
    for y in 0..HIGH {
        let sy = (y as f32 - HIGH as f32 / 2.0) / by[1] + from[1] - ay as f32;
        let (j, fy) = (sy.floor() as usize, sy - sy.floor());
        for x in 0..w {
            let sx = x as f32 / by[0] + from[0] - ax as f32;
            let (i, fx) = (sx.floor() as usize, sx - sx.floor());
            let (a, b) = (j * cw + i, (j + 1) * cw + i);
            o[y * w + x] = (part[a] * (1.0 - fx) + part[a + 1] * fx) * (1.0 - fy) + (part[b] * (1.0 - fx) + part[b + 1] * fx) * fy;
        }
    }
    o
}

/// Softened by a bell of width `s`, so that making it smaller loses no thin stroke.
fn blur(m: &mut [f32], w: usize, h: usize, s: f32) {
    let r = (s * 4.0).ceil() as isize;
    let mut k: Vec<f32> = (-r..=r).map(|i| (-(i * i) as f32 / (2.0 * s * s)).exp()).collect();
    let sum: f32 = k.iter().sum();
    k.iter_mut().for_each(|v| *v /= sum);
    let fold = |i: isize, n: usize| -> usize {
        // the edge is a mirror
        let n = n as isize;
        if n == 1 { return 0; }
        let p = 2 * (n - 1);
        let q = i.rem_euclid(p);
        (if q < n { q } else { p - q }) as usize
    };
    let mut t = vec![0f32; w * h];
    for y in 0..h {
        for x in 0..w {
            t[y * w + x] = (-r..=r).map(|i| k[(i + r) as usize] * m[y * w + fold(x as isize + i, w)]).sum();
        }
    }
    for y in 0..h {
        for x in 0..w {
            m[y * w + x] = (-r..=r).map(|i| k[(i + r) as usize] * t[fold(y as isize + i, h) * w + x]).sum();
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn page(w: usize, h: usize, boxes: &[[usize; 4]]) -> Vec<u8> {
        let mut p = vec![255u8; w * h];
        for b in boxes {
            for y in b[1]..b[3] {
                for x in b[0]..b[2] {
                    p[y * w + x] = 0;
                }
            }
        }
        p
    }

    #[test]
    fn two_rows_from_the_top_down() {
        // a row of three letters with a dot over one, a row of two with a dot under one, and a spot far from both
        let p = page(200, 120, &[[20, 20, 30, 52], [40, 30, 80, 52], [90, 20, 98, 52], [55, 16, 60, 21], [30, 72, 80, 100], [100, 70, 110, 100], [50, 104, 55, 109], [190, 2, 193, 5]]);
        let r = bands(Page { px: &p, w: 200, h: 120 }, None, 30.0);
        assert_eq!(r, vec![Band { x0: 20.0 - 18.0, x1: 98.0 + 18.0, mid: 36.0 }, Band { x0: 30.0 - 18.0, x1: 110.0 + 18.0, mid: 85.0 }]);
        assert!(bands(Page { px: &page(50, 40, &[]), w: 50, h: 40 }, None, 20.0).is_empty());
        // «ضي»: a word that hangs under its row's others is of that row
        let p = page(200, 80, &[[20, 20, 80, 44], [84, 20, 92, 44], [100, 34, 150, 62]]);
        assert_eq!(bands(Page { px: &p, w: 200, h: 80 }, None, 28.0).len(), 1);
        // «أ-أنا»: a thin letter by itself, a dash away from the rest
        let p = page(300, 80, &[[20, 20, 120, 60], [150, 38, 170, 42], [178, 26, 182, 58]]);
        assert_eq!(bands(Page { px: &p, w: 300, h: 80 }, None, 45.0)[0].x1, 182.0 + 27.0);
    }

    #[test]
    fn a_word_only_the_other_page_has() {
        let a = page(200, 60, &[[60, 20, 100, 50]]);
        // the other page, half as large: the same word, one on either side of it a space away, and one far off
        let b = page(100, 30, &[[30, 10, 50, 25], [12, 10, 24, 25], [55, 10, 70, 25], [92, 10, 99, 25]]);
        let r = bands(Page { px: &a, w: 200, h: 60 }, Some(Page { px: &b, w: 100, h: 30 }), 30.0);
        assert_eq!(r.len(), 1);
        assert_eq!((r[0].x0, r[0].x1), (24.0 - 18.0, 140.0 + 18.0));
    }

    #[test]
    fn a_row_in_its_five_planes() {
        let (w, h) = (96, 48);
        let argb: Vec<i32> = (0..w * h).map(|i| if i % w < 48 { 0x00ff_8000u32 as i32 } else { 0x0000_00ff }).collect();
        let p = page(w, h, &[[10, 12, 86, 36]]);
        let first = Page { px: &p, w, h };
        let b = bands(first, None, 24.0)[0];
        assert!((b.x0 + 4.4).abs() < 1e-3 && (b.x1 - 100.4).abs() < 1e-3 && b.mid == 24.0);
        let r = row(Picture { px: &argb, w, h }, Some(first), None, first, b, 24.0);
        assert_eq!(r.w, (104.8f32 * 1.25).round() as usize);
        let (rw, d) = leant(&r, 0.0, 1.0).unwrap();
        assert_eq!(rw, r.w);
        let pw = rw.div_ceil(4) * 4;
        let at = |k: usize, x: usize, y: usize| d[(k * HIGH + y) * pw + x];
        // left of the middle no blue, half the green, all the red; right of it blue alone
        assert!((at(0, 40, 20) + 1.0).abs() < 1e-5 && (at(1, 40, 20) - (128.0 / 127.5 - 1.0)).abs() < 1e-5 && (at(2, 40, 20) - 1.0).abs() < 1e-5);
        assert!((at(0, 100, 20) - 1.0).abs() < 1e-5 && (at(2, 100, 20) + 1.0).abs() < 1e-5);
        // the page's ink is dark, its paper light, and so is a page that is missing
        assert!((at(3, 60, 24) + 1.0).abs() < 1e-5 && (at(3, 60, 5) - 1.0).abs() < 1e-5 && (at(3, 2, 24) - 1.0).abs() < 1e-5 && (at(4, 60, 24) - 1.0).abs() < 1e-5);
        // beyond the row's end there is nothing
        assert_eq!(at(3, pw - 1, 24), 0.0);
    }

    #[test]
    fn a_row_that_leans_is_put_upright() {
        // a stroke that leans to the right at the top by a quarter of its height, on one page; the other is paper
        let w = 60;
        let mut px = vec![255u8; 5 * HIGH * w];
        for y in 0..HIGH {
            let x = (30.0 + (24.0 - y as f32) * 0.25).round() as usize;
            for q in x - 2..=x + 2 {
                px[(3 * HIGH + y) * w + q] = 0;
            }
        }
        let r = Row { w, px };
        let (rw, d) = leant(&r, 0.25, 1.0).unwrap();
        let pw = rw.div_ceil(4) * 4;
        assert_eq!(rw, w + 2 * 7);
        // seven more places on either side, and the stroke over the same place from top to foot
        assert!((2..HIGH - 2).all(|y| d[(3 * HIGH + y) * pw + 37] < -0.9 && d[(3 * HIGH + y) * pw + 32] > 0.9 && d[(3 * HIGH + y) * pw + 42] > 0.9));
        assert!((0..HIGH).all(|y| d[(4 * HIGH + y) * pw + 3] > 0.99 && d[(HIGH + y) * pw + 3] > 0.99));
        let one = || Row { w, px: r.px.clone() };
        assert!((leans_of(&[one()])[0] - 0.25).abs() < 0.06 && looks(0.25)[2].0 == 0.2);
        // one that leans to the left
        let back = || Row { w, px: (0..5 * HIGH * w).map(|i| r.px[i / w * w + w - 1 - i % w]).collect() };
        let q = leans_of(&[back(), one()]);
        assert!((q[0] + 0.25).abs() < 0.06 && (q[1] - 0.25).abs() < 0.06, "{q:?}");
        let l = looks(leans_of(&[back(), back()])[1]);
        assert!((l[2].0 + 0.25).abs() < 0.06 && l[1].0 == 0.0 && l[0].0 == l[2].0 / 2.0);
        assert_eq!(leans_of(&[Row { w: 8, px: vec![255; 5 * HIGH * 8] }]), vec![0.0]);
        // twice as wide
        let (rw, d) = leant(&r, 0.0, 2.0).unwrap();
        assert!(rw == 2 * w && d[(3 * HIGH + 24) * rw + 60] < -0.9 && d[(3 * HIGH + 24) * rw + 50] > 0.9);
        assert!(leant(&Row { w: 3, px: vec![0; 5] }, 0.0, 1.0).is_none());
    }

    /// Timing only: a row of the app's own reader (cargo test --release -- --ignored --nocapture timing), of the usual length.
    #[test]
    #[ignore]
    fn timing_a_row() {
        let r = Reader::load(&std::fs::read("../../app/src/main/assets/nets/reader.bin").unwrap()).unwrap();
        let (w, h) = (820, 90);
        let boxes: Vec<[usize; 4]> = (0..18).map(|k| [20 + k * 43, 28, 44 + k * 43, 60]).collect();
        let px = page(w, h, &boxes);
        let argb: Vec<i32> = px.iter().map(|&v| (0xFF00_0000u32 | 0x0001_0101 * v as u32) as i32).collect();
        let p = Page { px: &px, w, h };
        let mut best = (f64::MAX, vec![]);
        for _ in 0..5 {
            let t = std::time::Instant::now();
            let s = r.see(&rows(Picture { px: &argb, w, h }, Some(p), Some(p), 40.0), 0).unwrap();
            let ms = t.elapsed().as_secs_f64() * 1000.0;
            if ms < best.0 {
                best = (ms, s.rows.clone());
            }
        }
        println!("the reader: a row of {:?} places in {:.0} ms on one core", best.1, best.0);
    }
}
