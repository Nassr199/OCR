//! The reader of a page's letters (3.0.52): the page of a subtitle ([rows]: its rows of text, each brought to one height),
//! what the network sees at every place of them ([Reader::see]), and what that speaks for (`letters_of.rs`).

use crate::letters_of::Top;
use crate::net::{half, Net, Planes};

pub const HIGH: usize = 56;
/// The tallest shape of a row is brought to this height (26 pixels and a quarter, as the lines it was taught with).
const TALL: f32 = 26.0 * 1.25 * 0.985;

pub struct Reader {
    net: Net,
    pub top: Top,
    /// the letters its classes stand for, from class 1 on
    pub letters: String,
}

/// What was seen at the places of a page, right to left, a row after a row: `traits` bytes each, times `by`.
pub struct Seen {
    pub places: usize,
    pub by: f32,
    pub seen: Vec<u8>,
}

/// A row of text, [HIGH] pixels high: 255 where a letter is.
pub struct Row {
    pub w: usize,
    pub px: Vec<u8>,
}

impl Reader {
    /// The app's file: "HSR1", the letters, the network, its last step.
    pub fn load(b: &[u8]) -> Option<Reader> {
        let u32_at = |i: usize| -> Option<usize> { Some(u32::from_le_bytes(b.get(i..i + 4)?.try_into().ok()?) as usize) };
        if b.get(0..4)? != b"HSR1" {
            return None;
        }
        let (a, n, traits) = (u32_at(4)?, u32_at(8)?, u32_at(12)?);
        let letters = std::str::from_utf8(b.get(16..16 + a)?).ok()?.to_string();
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

    /// What the network sees on a page of `w` × `h` (0: ink, 255: paper). None when it has no row of text.
    pub fn see(&self, page: &[u8], w: usize, h: usize) -> Option<Seen> {
        let f = self.top.traits;
        let mut all: Vec<f32> = Vec::new();
        for r in rows(page, w, h) {
            let pw = (r.w + 15) / 8 * 8;
            let mut d = vec![-0.45f32; pw * HIGH];
            for y in 0..HIGH {
                for (o, v) in d[y * pw + pw - r.w..(y + 1) * pw].iter_mut().zip(&r.px[y * r.w..(y + 1) * r.w]) {
                    *o = (*v as f32 / 255.0 - 0.15) * 3.0;
                }
            }
            let p = self.net.run(Planes { c: 1, h: HIGH, w: pw, d })?.into_iter().next()?;
            if p.h != 1 || p.c != f {
                return None;
            }
            let from = all.len();
            for t in (0..p.w).rev() {
                all.extend((0..f).map(|c| p.d[c * p.w + t]));
            }
            // a row of foreign letters — the credits a subtitle lies over — is no part of the subtitle
            if self.foreign(&all[from..]) {
                all.truncate(from);
            }
        }
        if all.is_empty() {
            return None;
        }
        // sums of what the network lets through: none is below nothing
        let most = all.iter().cloned().fold(1e-6, f32::max);
        Some(Seen { places: all.len() / f, by: most / 255.0, seen: all.iter().map(|v| (v / most * 255.0 + 0.5) as u8).collect() })
    }
}

impl Reader {
    /// Whether most letters of what was seen are Latin ones (the class «L»: three or more, and twice as many as all others).
    fn foreign(&self, seen: &[f32]) -> bool {
        let latin = self.letters.chars().position(|c| c == 'L').map_or(usize::MAX, |i| i + 1);
        let quiet: Vec<bool> = std::iter::once(true).chain(self.letters.chars().map(|c| !c.is_alphanumeric())).collect();
        let (mut ours, mut theirs, mut before) = (0, 0, 0);
        for x in seen.chunks_exact(self.top.traits) {
            let mut best = (f32::MIN, 0);
            for k in 0..self.top.classes {
                let v = self.top.b[k] + crate::letters_of::dot(&self.top.w[k * self.top.traits..(k + 1) * self.top.traits], x);
                if v > best.0 {
                    best = (v, k);
                }
            }
            if best.1 != before && !quiet[best.1] {
                if best.1 == latin { theirs += 1 } else { ours += 1 }
            }
            before = best.1;
        }
        theirs >= 3 && theirs >= 2 * ours
    }
}

struct Shape {
    x0: usize,
    y0: usize,
    x1: usize,
    y1: usize,
    n: usize,
}

/// The rows of a page: big shapes that stand beside one another, and every small one with the row it is nearest to.
pub fn rows(page: &[u8], w: usize, h: usize) -> Vec<Row> {
    if w == 0 || h == 0 || page.len() != w * h {
        return Vec::new();
    }
    let (of, shapes) = shapes(page, w, h);
    let t = shapes.iter().filter(|s| s.n >= 6).map(|s| s.y1 - s.y0).max().unwrap_or(0);
    if t == 0 {
        return Vec::new();
    }
    let mut big: Vec<&Shape> = shapes.iter().filter(|s| s.n >= 6 && (s.y1 - s.y0) * 100 >= t * 38 && s.n * 25 >= t * t).collect();
    big.sort_by_key(|s| std::cmp::Reverse(s.n));
    let mut rs: Vec<[usize; 3]> = Vec::new(); // from, to, how much ink
    for s in big {
        let mut best: Option<(usize, usize)> = None;
        for (k, r) in rs.iter().enumerate() {
            let o = s.y1.min(r[1]).saturating_sub(s.y0.max(r[0]));
            if o * 2 > (s.y1 - s.y0).min(r[1] - r[0]) && best.map_or(true, |b| o > b.0) {
                best = Some((o, k));
            }
        }
        match best {
            Some((_, k)) => {
                let r = &mut rs[k];
                r[0] = r[0].min(s.y0.max(r[0].saturating_sub(t / 5)));
                r[1] = r[1].max(s.y1.min(r[1] + t / 5));
                r[2] += s.n;
            }
            None => rs.push([s.y0, s.y1, s.n]),
        }
    }
    rs.retain(|r| r[2] * 6 >= t * t);
    rs.sort_by_key(|r| r[0] + r[1]);
    // the row each shape is nearest to
    let near: Vec<usize> = shapes.iter().map(|s| {
        if s.n < 3 {
            return usize::MAX;
        }
        let mid = s.y0 + s.y1; // twice the middle
        let far = |r: &[usize; 3]| (2 * r[0]).saturating_sub(mid).max(mid.saturating_sub(2 * r[1]));
        match (0..rs.len()).min_by_key(|&k| far(&rs[k])) {
            Some(k) if far(&rs[k]) * 10 < 16 * t => k,
            _ => usize::MAX,
        }
    }).collect();
    (0..rs.len()).filter_map(|k| row(page, w, h, &of, &shapes, &near, k)).collect()
}

/// Every shape of the page (what is more ink than paper, eight neighbours): which one a pixel is of (from 1), and its box.
fn shapes(page: &[u8], w: usize, h: usize) -> (Vec<u32>, Vec<Shape>) {
    let mut of = vec![0u32; w * h];
    let mut out: Vec<Shape> = Vec::new();
    let mut stack: Vec<usize> = Vec::new();
    for s in 0..w * h {
        if of[s] != 0 || page[s] >= 128 {
            continue;
        }
        let id = out.len() as u32 + 1;
        let mut b = Shape { x0: w, y0: h, x1: 0, y1: 0, n: 0 };
        of[s] = id;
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
                    if of[j] == 0 && page[j] < 128 {
                        of[j] = id;
                        stack.push(j);
                    }
                }
            }
        }
        out.push(b);
    }
    (of, out)
}

fn row(page: &[u8], w: usize, h: usize, of: &[u32], shapes: &[Shape], near: &[usize], k: usize) -> Option<Row> {
    // the row's own shapes, and a pixel around them
    let (mut x0, mut y0, mut x1, mut y1, mut tall) = (w, h, 0, 0, 0);
    for (s, n) in shapes.iter().zip(near) {
        if *n == k {
            x0 = x0.min(s.x0);
            y0 = y0.min(s.y0);
            x1 = x1.max(s.x1);
            y1 = y1.max(s.y1);
            tall = tall.max(s.y1 - s.y0);
        }
    }
    if x1 <= x0 {
        return None;
    }
    let (bx, by) = (x0.saturating_sub(1), y0.saturating_sub(1));
    let (bw, bh) = ((x1 + 1).min(w) - bx, (y1 + 1).min(h) - by);
    let mut m = vec![0f32; bw * bh];
    for y in 0..bh {
        for x in 0..bw {
            let (px, py) = (x + bx, y + by);
            let mine = (py.saturating_sub(1)..(py + 2).min(h)).any(|v| (px.saturating_sub(1)..(px + 2).min(w)).any(|u| {
                let i = of[v * w + u];
                i != 0 && near[i as usize - 1] == k
            }));
            if mine {
                m[y * bw + x] = 1.0 - page[py * w + px] as f32 / 255.0;
            }
        }
    }
    // where its ink begins and ends
    let (mut a, mut b, mut c, mut d) = (bw, bh, 0, 0);
    for y in 0..bh {
        for x in 0..bw {
            if m[y * bw + x] > 0.4 {
                a = a.min(x);
                b = b.min(y);
                c = c.max(x + 1);
                d = d.max(y + 1);
            }
        }
    }
    if c <= a {
        return None;
    }
    let z = (TALL / tall as f32).min((HIGH - 4) as f32 / (d - b) as f32);
    let ow = (((c - a) as f32 * z).round() as usize + 8).max(8);
    let mid = (b + d) as f32 / 2.0;
    if z < 0.8 {
        blur(&mut m, bw, bh, 0.45 / z);
    }
    let at = |x: isize, y: isize| if x < 0 || y < 0 || x >= bw as isize || y >= bh as isize { 0.0 } else { m[y as usize * bw + x as usize] };
    let mut px = vec![0u8; ow * HIGH];
    for y in 0..HIGH {
        let sy = (y as f32 - HIGH as f32 / 2.0) / z + mid;
        let (iy, fy) = (sy.floor(), sy - sy.floor());
        for x in 0..ow {
            let sx = (x as f32 - 4.0) / z + a as f32;
            let (ix, fx) = (sx.floor(), sx - sx.floor());
            let (i, j) = (ix as isize, iy as isize);
            let v = (at(i, j) * (1.0 - fx) + at(i + 1, j) * fx) * (1.0 - fy) + (at(i, j + 1) * (1.0 - fx) + at(i + 1, j + 1) * fx) * fy;
            px[y * ow + x] = (v.clamp(0.0, 1.0) * 255.0 + 0.5) as u8;
        }
    }
    Some(Row { w: ow, px })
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
    fn two_rows_and_their_dots() {
        // a row of three letters with a dot over one, a row of two with a dot under one
        let p = page(200, 120, &[[20, 20, 30, 52], [40, 30, 80, 52], [90, 20, 98, 52], [55, 16, 60, 21], [30, 72, 80, 100], [100, 70, 110, 100], [50, 104, 55, 109]]);
        let r = rows(&p, 200, 120);
        assert_eq!(r.len(), 2);
        // the first row's tallest shape is 32 high: it comes to TALL, and the row is as wide with a margin of four
        assert_eq!(r[0].w, (78.0f32 * TALL / 32.0).round() as usize + 8);
        assert!(r.iter().all(|r| r.px.len() == r.w * HIGH));
        let ink = |r: &Row| r.px.iter().filter(|v| **v > 127).count() as f32;
        let z = TALL / 32.0;
        assert!((ink(&r[0]) / (z * z) - (320 + 880 + 256 + 25) as f32).abs() < 90.0, "{}", ink(&r[0]) / (z * z));
    }

    #[test]
    fn nothing_on_a_page() {
        assert!(rows(&page(50, 40, &[]), 50, 40).is_empty());
        assert!(rows(&page(50, 40, &[[10, 10, 12, 12]]), 50, 40).is_empty());
        assert!(rows(&[], 0, 0).is_empty());
    }
}
