//! ClassicViews.engineLetters: the letters of one picture — every light shape closed in all round by the
//! dark outline (4-connected, not touching the picture's edge), letter-sized and light, on the lines of the
//! tallest letters — as a mask (0xFF000000 letter pixel, −1 not).
//!
//! The shapes are found by runs (a row's stretch of pixels that are not dark) joined to the touching runs of
//! the row above (union–find), instead of Kotlin's pixel-by-pixel BFS. A shape is the same set of pixels either
//! way and its numbers (size, sum of luminance, rows, columns, edge) are sums, minima and maxima over it, so
//! the result is the same whatever the order the pixels are met in. The lines (`bands_of`) do not depend on
//! the shapes' order either (spans sorted, then merged; the rest are "any" / "max" over all shapes).
//!
//! Every buffer lives in [Letters] and is reused frame after frame without allocating; each is cleared or
//! fully written before it is read in a frame, so nothing of a former frame can reach the next one.

use crate::outline::{self, Outline};

pub const OUTLINE: Outline = Outline { outline: LETTERS_OUTLINE, valley: LETTERS_VALLEY, cap: VALLEY_CAP };
pub const LETTERS_OUTLINE: u8 = 90;
pub const LETTERS_VALLEY: u8 = 60;
pub const VALLEY_CAP: u8 = 170;
pub const FILL: u64 = 110;
pub const SPECK: u32 = 8;
pub const MIN_INK: u64 = 60;

/// Kotlin's mask values.
pub const INK: i32 = 0xFF00_0000u32 as i32;
pub const NONE: i32 = -1;

#[derive(Default)]
pub struct Letters {
    dark: Vec<u8>,
    // runs, in row order; the union–find parent of each; the shape's numbers (valid at a root)
    runs: Vec<Run>,
    parent: Vec<u32>,
    stat: Vec<Stat>,
    in_line: Vec<bool>,
    // the shapes that pass as letters: root, top, bottom, left, right, size
    shapes: Vec<Shape>,
    boxes: Vec<[i32; 4]>,
    bands: Bands,
    /// the letter pixels: (first index, length) per run, for [Letters::mask_into]
    ink_runs: Vec<(u32, u32)>,
    mask_n: usize,
    has_mask: bool,
}

/// A row's stretch of pixels that are not dark: columns x0…x1 of row y.
#[derive(Clone, Copy)]
struct Run {
    x0: u32,
    x1: u32,
    y: u32,
}

/// A shape's numbers: Kotlin's qt, sum, top, bottom, left, right and edge of its BFS.
#[derive(Clone, Copy)]
struct Stat {
    size: u32,
    sum: u64,
    top: u32,
    bottom: u32,
    left: u32,
    right: u32,
    edge: bool,
}

#[derive(Clone, Copy)]
struct Shape {
    root: u32,
    top: i32,
    bottom: i32,
    size: u64,
}

impl Letters {
    pub fn new() -> Self {
        Self::default()
    }

    /// The letters of a w × h luminance picture; true when it has some (then [Letters::mask_into] gives them).
    /// `side`: the shorter side of the picture it is a part of, in its pixels, or 0 ([size_in]).
    pub fn find(&mut self, lum: &[u8], w: usize, h: usize, side: usize) -> bool {
        self.has_mask = false;
        self.mask_n = w * h;
        self.ink_runs.clear();
        if w < 16 || h < 16 || lum.len() < w * h {
            return false;
        }
        let (tallest, band) = size_in(w as i64, h as i64, side as i64);
        let largest = tallest * tallest * 4;

        self.runs(lum, w, h);

        // the shapes that pass: closed (not on the edge), neither a speck nor too large, no taller than a line,
        // light enough
        self.shapes.clear();
        let mut total = 0u64;
        for r in 0..self.runs.len() {
            let st = self.stat[r];
            if self.parent[r] as usize != r || st.edge {
                continue;
            }
            let size = st.size as i64;
            let tall = (st.bottom - st.top + 1) as i64;
            if size < SPECK as i64 || size > largest || tall > tallest {
                continue;
            }
            if st.sum / (size as u64) < FILL {
                continue;
            }
            self.shapes.push(Shape { root: r as u32, top: st.top as i32, bottom: st.bottom as i32, size: size as u64 });
            total += size as u64;
        }
        if total < MIN_INK {
            return false;
        }
        // the lines of the tallest letters, and the shapes on them (a third of a line's height around it)
        self.boxes.clear();
        for s in &self.shapes {
            let st = &self.stat[s.root as usize];
            self.boxes.push([s.top, s.bottom, st.left as i32, st.right as i32]);
        }
        self.bands.compute(&self.boxes, h, band as usize);
        self.in_line.clear();
        self.in_line.resize(self.runs.len(), false);
        let mut ink = 0u64;
        for s in &self.shapes {
            if self.bands.holds(s.top, s.bottom, 0.35) {
                self.in_line[s.root as usize] = true;
                ink += s.size;
            }
        }
        if ink < MIN_INK {
            return false;
        }
        for r in 0..self.runs.len() {
            let root = find(&mut self.parent, r as u32) as usize;
            if self.in_line[root] {
                let run = self.runs[r];
                self.ink_runs.push((run.y * w as u32 + run.x0, run.x1 - run.x0 + 1));
            }
        }
        self.has_mask = true;
        true
    }

    #[cfg(test)]
    pub fn run_count(&self) -> usize {
        self.runs.len()
    }

    /// Writes the mask of the last [Letters::find] that found letters; false when there is none or the size
    /// differs. The mask is given once.
    pub fn mask_into(&mut self, out: &mut [i32]) -> bool {
        if !self.has_mask || out.len() != self.mask_n {
            return false;
        }
        out.fill(NONE);
        for &(s, l) in &self.ink_runs {
            out[s as usize..(s + l) as usize].fill(INK);
        }
        self.has_mask = false;
        true
    }

    /// The runs of every row and the shapes they make (union–find with the numbers kept at the roots).
    fn runs(&mut self, lum: &[u8], w: usize, h: usize) {
        self.runs.clear();
        self.parent.clear();
        self.stat.clear();
        self.dark.clear();
        // the row's outline, then 8 bytes of 0xFF past its end: the word scan below stops there
        self.dark.resize(w + 8, 0xFF);
        let mut prev = 0..0usize;
        for y in 0..h {
            outline::row(lum, w, h, y, OUTLINE, &mut self.dark[..w]);
            let row = &lum[y * w..y * w + w];
            let start = self.runs.len();
            let mut p = prev.start;
            let mut x = 0;
            loop {
                // the next pixel that is not dark (0x00 among 0xFF), 8 at a time
                x = next_byte(&self.dark, x, 0x00);
                if x >= w {
                    break;
                }
                let a = x;
                // and the next dark one after it: the run is a…b
                let b = next_byte(&self.dark, a, 0xFF).min(w) - 1;
                x = b + 1;
                // ≤ 1920 · 255 per run: u32 (vectorised by the compiler)
                let s: u32 = row[a..=b].iter().map(|&v| v as u32).sum();
                let id = self.runs.len() as u32;
                self.runs.push(Run { x0: a as u32, x1: b as u32, y: y as u32 });
                self.parent.push(id);
                self.stat.push(Stat {
                    size: (b - a + 1) as u32,
                    sum: s as u64,
                    top: y as u32,
                    bottom: y as u32,
                    left: a as u32,
                    right: b as u32,
                    edge: y == 0 || y == h - 1 || a == 0 || b == w - 1,
                });
                // the runs of the row above that touch it (share a column): one shape
                while p < prev.end && (self.runs[p].x1 as usize) < a {
                    p += 1;
                }
                let mut q = p;
                while q < prev.end && (self.runs[q].x0 as usize) <= b {
                    self.union(id, q as u32);
                    q += 1;
                }
            }
            prev = start..self.runs.len();
        }
    }

    fn union(&mut self, a: u32, b: u32) {
        let ra = find(&mut self.parent, a);
        let rb = find(&mut self.parent, b);
        if ra == rb {
            return;
        }
        let (keep, gone) = if ra < rb { (ra as usize, rb as usize) } else { (rb as usize, ra as usize) };
        self.parent[gone] = keep as u32;
        let g = self.stat[gone];
        let k = &mut self.stat[keep];
        k.size += g.size;
        k.sum += g.sum;
        k.top = k.top.min(g.top);
        k.bottom = k.bottom.max(g.bottom);
        k.left = k.left.min(g.left);
        k.right = k.right.max(g.right);
        k.edge |= g.edge;
    }
}

/// The first index ≥ `from` whose byte is `want` (bytes are 0x00 or 0xFF), 8 bytes at a time; `bytes` ends in
/// 8 bytes of 0xFF, so a search for 0x00 always stops by its end and one for 0xFF by its padding.
#[inline(always)]
fn next_byte(bytes: &[u8], from: usize, want: u8) -> usize {
    let mut i = from;
    let flip: u64 = if want == 0 { !0 } else { 0 };
    while i + 8 <= bytes.len() {
        let word = u64::from_le_bytes(bytes[i..i + 8].try_into().unwrap()) ^ flip;
        if word != 0 {
            return i + (word.trailing_zeros() / 8) as usize;
        }
        i += 8;
    }
    while i < bytes.len() && bytes[i] != want {
        i += 1;
    }
    i
}

#[inline]
fn find(parent: &mut [u32], mut i: u32) -> u32 {
    while parent[i as usize] != i {
        let g = parent[parent[i as usize] as usize];
        parent[i as usize] = g;
        i = g;
    }
    i
}

/// 3.0.61, ClassicViews.sizeIn: how tall a letter of a w × h area is at the most, and how high a subtitle's usual area is.
/// `side`: the shorter side of the picture the area is of, in the area's pixels; 0: not known, the area is all there is to go by.
pub fn size_in(w: i64, h: i64, side: i64) -> (i64, i64) {
    if side <= 0 {
        return (if w >= 3 * h { h * 45 / 100 } else { h / 8 }, h);
    }
    let band = h.min(side * 31 / 100);
    (band * 45 / 100, band)
}

/// ClassicViews.bandsOf: the rows of the subtitle's lines among letter shapes (top, bottom, left, right).
#[derive(Default)]
pub struct Bands {
    pub bands: Vec<[i32; 2]>,
    spans: Vec<[i32; 2]>,
    local: Vec<usize>,
    row_max: Vec<i32>,
    band_max: Vec<i32>,
}

impl Bands {
    pub fn compute(&mut self, shapes: &[[i32; 4]], h: usize, band: usize) {
        self.bands.clear();
        self.spans.clear();
        self.local.clear();
        if shapes.is_empty() {
            return;
        }
        let ht = |s: &[i32; 4]| s[1] - s[0] + 1;
        let tallest = shapes.iter().map(ht).max().unwrap_or(0);
        for s in shapes {
            if ht(s) * 10 >= tallest * 4 {
                self.spans.push([s[0], s[1]]);
            }
        }
        // 3.0.61: an area higher than a subtitle's usual one: a shape is measured by the tallest of the usual area around it, the
        // one of those it lies in wholly whose tallest is the least; what stands further off says nothing of it
        if band > 0 && band < h {
            let (hi, b) = (h as i32, band as i32);
            let least = (b / 15).max(6);
            self.band_max.clear();
            self.band_max.resize((hi - b + 1) as usize, 0);
            for o in shapes {
                let t = ht(o);
                let (from, to) = ((o[1] - b + 2).max(0), (hi - b).min(o[0] - 1));
                for a in from..=to {
                    let m = &mut self.band_max[a as usize];
                    if *m < t {
                        *m = t;
                    }
                }
            }
            for s in shapes {
                let t = ht(s);
                if t * 10 >= tallest * 4 || t < least {
                    continue;
                }
                let (from, to) = ((s[1] - b + 2).max(0), (hi - b).min(s[0] - 1));
                if from <= to && self.band_max[from as usize..=to as usize].iter().any(|&m| t * 10 >= m * 4) {
                    self.spans.push([s[0], s[1]]);
                }
            }
        }
        // the tallest shape on each row: the tallest of the shapes a row span meets is the largest of these
        // over its rows (a shape meets rows s0…s1 exactly when it covers one of them)
        self.row_max.clear();
        self.row_max.resize(h, 0);
        for s in shapes {
            let t = ht(s);
            for r in s[0].max(0) as usize..=(s[1].max(0) as usize).min(h - 1) {
                if self.row_max[r] < t {
                    self.row_max[r] = t;
                }
            }
        }
        for (k, s) in shapes.iter().enumerate() {
            let t = ht(s);
            if t * 10 < tallest * 4 && t >= 6 {
                let here = self.row_max[s[0] as usize..=s[1] as usize].iter().copied().max().unwrap_or(0);
                if t * 10 >= here * 4 {
                    self.local.push(k);
                }
            }
        }
        // a shape of its own rows' height with another such beside it: a line of letters
        for &k in &self.local {
            let s = &shapes[k];
            let gap = ht(s) * 3 / 2;
            let beside = self.local.iter().any(|&j| {
                let o = &shapes[j];
                j != k && o[1] >= s[0] && o[0] <= s[1] && o[2] <= s[3] + gap && o[3] >= s[2] - gap
            });
            if beside {
                self.spans.push([s[0], s[1]]);
            }
        }
        self.spans.sort_by_key(|sp| sp[0]);
        for sp in &self.spans {
            match self.bands.last_mut() {
                Some(last) if sp[0] <= last[1] + 2 => last[1] = last[1].max(sp[1]),
                _ => self.bands.push(*sp),
            }
        }
    }

    /// inBand(p, grow): a shape whose rows meet a band grown by `grow` of its height (Kotlin's Float maths).
    pub fn holds(&self, top: i32, bottom: i32, grow: f32) -> bool {
        self.bands.iter().any(|b| {
            let g = ((b[1] - b[0] + 1) as f32 * grow) as i32;
            bottom >= b[0] - g && top <= b[1] + g
        })
    }
}
