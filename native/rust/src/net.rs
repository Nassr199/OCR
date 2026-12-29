//! Small networks on the phone's processor (3.0.52): what the separation of a subtitle's letters from the scene and
//! the check of what was read need, and nothing more. No library: planes of f32, one channel after another.
//!
//! A network is a list of steps read from the app's asset (tools: bench/letters, `export.py`), each step's result
//! kept until the last step that uses it. The one step that costs is the convolution: every row of every plane that
//! comes out is the sum of rows of the planes that go in, each times a weight ([taps]).

/// Planes: `c` of them, `h` rows of `w` each.
pub struct Planes {
    pub c: usize,
    pub h: usize,
    pub w: usize,
    pub d: Vec<f32>,
}

struct Conv {
    ci: usize,
    co: usize,
    k: [usize; 2],
    s: [usize; 2],
    p: [usize; 2],
    d: [usize; 2],
    /// each plane by itself (ci = co)
    apart: bool,
    /// what every value that comes out goes through ([bent])
    act: usize,
    w: Vec<f32>,
    b: Vec<f32>,
}

/// The gain and the bias of each trait, after every place's traits are brought to one mean and one spread.
struct Even {
    g: Vec<f32>,
    b: Vec<f32>,
}

enum Op {
    Conv(usize, Conv),
    Add(usize, usize),
    /// a + b drawn twice as large
    AddUp(usize, usize),
    Cat(usize, usize),
    /// four pixels of a plane as four planes
    Unshuffle(usize),
    Shuffle(usize),
    /// the mean of all places, weighed by how much each looks like what is sought, added to every place
    Whole(usize, Conv, Conv, Conv),
    /// nothing below nothing (3.0.53, as the two below)
    Above(usize),
    /// the traits of every place brought to one mean and one spread
    Even(usize, Even),
    /// every place of a row looks at every other (`heads` looks at once): what it seeks, what each has, what it gives
    Look(usize, usize, Conv, Conv),
}

impl Op {
    fn uses(&self) -> [Option<usize>; 2] {
        match *self {
            Op::Conv(a, _) | Op::Unshuffle(a) | Op::Shuffle(a) | Op::Whole(a, ..) | Op::Above(a) | Op::Even(a, _) | Op::Look(a, ..) => [Some(a), None],
            Op::Add(a, b) | Op::AddUp(a, b) | Op::Cat(a, b) => [Some(a), Some(b)],
        }
    }
}

pub struct Net {
    ops: Vec<Op>,
    /// the last step that uses each result
    last: Vec<usize>,
    /// the steps whose results are asked for besides the last one's
    pub also: Vec<usize>,
}

struct Read<'a> {
    b: &'a [u8],
    at: usize,
}

impl Read<'_> {
    fn u16(&mut self) -> Option<usize> {
        let v = self.b.get(self.at..self.at + 2)?;
        self.at += 2;
        Some(u16::from_le_bytes([v[0], v[1]]) as usize)
    }
    fn halves(&mut self, n: usize) -> Option<Vec<f32>> {
        let v = self.b.get(self.at..self.at.checked_add(n.checked_mul(2)?)?)?;
        self.at += n * 2;
        Some(v.chunks_exact(2).map(|q| half(u16::from_le_bytes([q[0], q[1]]))).collect())
    }
    /// [n] weights of a byte each, for [by] planes; before them the factor of each plane's.
    fn bytes(&mut self, n: usize, by: usize) -> Option<Vec<f32>> {
        let f = self.b.get(self.at..self.at + 4 * by)?;
        let v = self.b.get(self.at + 4 * by..self.at + 4 * by + n)?;
        self.at += 4 * by + n;
        let each = n / by;
        Some(v.iter().enumerate().map(|(i, &q)| q as i8 as f32 * f32::from_le_bytes(f[i / each * 4..i / each * 4 + 4].try_into().unwrap())).collect())
    }
    fn conv(&mut self) -> Option<Conv> {
        let mut v = [0usize; 12];
        for x in v.iter_mut() {
            *x = self.u16()?;
        }
        let [ci, co, kh, kw, sh, sw, ph, pw, dh, dw, apart, act] = v;
        // a weight in one byte, with what it is to be multiplied by for each plane that comes out
        let (act, small) = (act & 15, act & 16 != 0);
        if act > 2 || ci == 0 || co == 0 || ci > 1024 || co > 1024 || kh * kw == 0 || kh * kw > 64 || !(1..=2).contains(&sh) || !(1..=2).contains(&sw) || dh == 0 || dw == 0 || (apart == 1 && ci != co) {
            return None;
        }
        let n = co * kh * kw * if apart == 1 { 1 } else { ci };
        let w = if small { self.bytes(n, co)? } else { self.halves(n)? };
        let b = self.halves(co)?;
        Some(Conv { ci, co, k: [kh, kw], s: [sh, sw], p: [ph, pw], d: [dh, dw], apart: apart == 1, act, w, b })
    }
}

/// A half-precision number.
pub fn half(v: u16) -> f32 {
    let s = ((v >> 15) as u32) << 31;
    let e = ((v >> 10) & 31) as u32;
    let m = (v & 1023) as u32;
    match e {
        0 => f32::from_bits(s | 0x3f80_0000) * (m as f32) * 2f32.powi(-24),
        31 => f32::from_bits(s | 0x7f80_0000 | (m << 13)),
        _ => f32::from_bits(s | ((e + 112) << 23) | (m << 13)),
    }
}

impl Net {
    pub fn load(b: &[u8]) -> Option<Net> {
        if b.get(0..4)? != b"HSN1" {
            return None;
        }
        let mut r = Read { b, at: 4 };
        let n = r.u16()?;
        let many = r.u16()?;
        let also = (0..many).map(|_| r.u16()).collect::<Option<Vec<_>>>()?;
        let mut ops = Vec::with_capacity(n);
        for i in 0..n {
            let kind = r.u16()?;
            let a = r.u16()?;
            let c = r.u16()?;
            if a > i || c > i {
                return None;
            }
            ops.push(match kind {
                1 => Op::Conv(a, r.conv()?),
                2 => Op::Add(a, c),
                3 => Op::AddUp(a, c),
                4 => Op::Cat(a, c),
                5 => Op::Unshuffle(a),
                6 => Op::Shuffle(a),
                7 => Op::Whole(a, r.conv()?, r.conv()?, r.conv()?),
                8 => Op::Above(a),
                9 => {
                    let n = r.u16()?;
                    Op::Even(a, Even { g: r.halves(n)?, b: r.halves(n)? })
                }
                10 => {
                    let heads = r.u16()?;
                    let (p, q) = (r.conv()?, r.conv()?);
                    if heads == 0 || p.co != 3 * q.ci || q.ci % heads != 0 {
                        return None;
                    }
                    Op::Look(a, heads, p, q)
                }
                _ => return None,
            });
        }
        if n == 0 || r.at != b.len() || also.iter().any(|&x| x == 0 || x > n) {
            return None;
        }
        let mut last = vec![0usize; n + 1];
        for (i, o) in ops.iter().enumerate() {
            for a in o.uses().into_iter().flatten() {
                last[a] = i + 1;
            }
        }
        for &x in &also {
            last[x] = n + 1;
        }
        last[n] = n + 1;
        Some(Net { ops, last, also })
    }

    /// What comes out for `x`: the last step's planes, then those of [Net::also].
    pub fn run(&self, x: Planes) -> Option<Vec<Planes>> {
        let mut got: Vec<Option<Planes>> = Vec::with_capacity(self.ops.len() + 1);
        got.push(Some(x));
        for (i, o) in self.ops.iter().enumerate() {
            let of = |k: usize| got[k].as_ref();
            let y = match o {
                Op::Conv(a, c) => conv(of(*a)?, c)?,
                Op::Add(a, b) => {
                    let (p, q) = (of(*a)?, of(*b)?);
                    if p.d.len() != q.d.len() {
                        return None;
                    }
                    Planes { c: p.c, h: p.h, w: p.w, d: p.d.iter().zip(&q.d).map(|(x, y)| x + y).collect() }
                }
                Op::AddUp(a, b) => add_up(of(*a)?, of(*b)?)?,
                Op::Cat(a, b) => {
                    let (p, q) = (of(*a)?, of(*b)?);
                    if p.h != q.h || p.w != q.w {
                        return None;
                    }
                    let mut d = Vec::with_capacity(p.d.len() + q.d.len());
                    d.extend_from_slice(&p.d);
                    d.extend_from_slice(&q.d);
                    Planes { c: p.c + q.c, h: p.h, w: p.w, d }
                }
                Op::Unshuffle(a) => unshuffle(of(*a)?)?,
                Op::Shuffle(a) => shuffle(of(*a)?)?,
                Op::Whole(a, w, p, q) => whole(of(*a)?, w, p, q)?,
                Op::Above(a) => {
                    let p = of(*a)?;
                    Planes { c: p.c, h: p.h, w: p.w, d: p.d.iter().map(|v| v.max(0.0)).collect() }
                }
                Op::Even(a, e) => even(of(*a)?, e)?,
                Op::Look(a, heads, p, q) => looked(of(*a)?, *heads, p, q)?,
            };
            got.push(Some(y));
            for a in o.uses().into_iter().flatten() {
                if self.last[a] == i + 1 {
                    got[a] = None;
                }
            }
        }
        let mut out = vec![got.pop()??];
        for &k in &self.also {
            out.push(got.get_mut(k)?.take()?);
        }
        Some(out)
    }
}

fn add_up(p: &Planes, q: &Planes) -> Option<Planes> {
    if p.c != q.c || p.h != q.h * 2 || p.w != q.w * 2 {
        return None;
    }
    let mut d = p.d.clone();
    for c in 0..p.c {
        for y in 0..p.h {
            let from = (c * q.h + y / 2) * q.w;
            let row = &q.d[from..from + q.w];
            let to = (c * p.h + y) * p.w;
            for (o, v) in d[to..to + p.w].chunks_exact_mut(2).zip(row) {
                o[0] += v;
                o[1] += v;
            }
        }
    }
    Some(Planes { c: p.c, h: p.h, w: p.w, d })
}

fn unshuffle(p: &Planes) -> Option<Planes> {
    if p.h % 2 != 0 || p.w % 2 != 0 {
        return None;
    }
    let (h, w) = (p.h / 2, p.w / 2);
    let mut d = vec![0f32; p.d.len()];
    for c in 0..p.c {
        for k in 0..4 {
            for y in 0..h {
                let from = (c * p.h + 2 * y + k / 2) * p.w;
                let to = ((c * 4 + k) * h + y) * w;
                for (o, v) in d[to..to + w].iter_mut().zip(p.d[from + k % 2..from + p.w].iter().step_by(2)) {
                    *o = *v;
                }
            }
        }
    }
    Some(Planes { c: p.c * 4, h, w, d })
}

fn shuffle(p: &Planes) -> Option<Planes> {
    if p.c % 4 != 0 {
        return None;
    }
    let (c4, h, w) = (p.c / 4, p.h * 2, p.w * 2);
    let mut d = vec![0f32; p.d.len()];
    for c in 0..c4 {
        for k in 0..4 {
            for y in 0..p.h {
                let from = ((c * 4 + k) * p.h + y) * p.w;
                let to = (c * h + 2 * y + k / 2) * w;
                for (o, v) in d[to + k % 2..to + w].iter_mut().step_by(2).zip(&p.d[from..from + p.w]) {
                    *o = *v;
                }
            }
        }
    }
    Some(Planes { c: c4, h, w, d })
}

fn whole(x: &Planes, w: &Conv, p: &Conv, q: &Conv) -> Option<Planes> {
    let mut a = conv(x, w)?;
    let most = a.d.iter().cloned().fold(f32::MIN, f32::max);
    let mut sum = 0f32;
    for v in a.d.iter_mut() {
        *v = (*v - most).exp();
        sum += *v;
    }
    let n = x.h * x.w;
    let g: Vec<f32> = (0..x.c).map(|c| x.d[c * n..(c + 1) * n].iter().zip(&a.d).map(|(v, k)| v * k).sum::<f32>() / sum).collect();
    let g = conv(&conv(&Planes { c: x.c, h: 1, w: 1, d: g }, p)?, q)?;
    let mut d = x.d.clone();
    for c in 0..x.c {
        let v = g.d[c];
        d[c * n..(c + 1) * n].iter_mut().for_each(|o| *o += v);
    }
    Some(Planes { c: x.c, h: x.h, w: x.w, d })
}

/// What a value becomes: itself (0), nothing below nothing (1), or x / (1 + e⁻ˣ), which lets a little through below it (2).
fn bent(d: &mut [f32], act: usize) {
    match act {
        1 => d.iter_mut().for_each(|v| *v = v.max(0.0)),
        2 => d.iter_mut().for_each(|v| *v /= 1.0 + (-*v).exp()),
        _ => {}
    }
}

fn even(x: &Planes, e: &Even) -> Option<Planes> {
    if e.g.len() != x.c {
        return None;
    }
    let n = x.h * x.w;
    let (mut m, mut v) = (vec![0f32; n], vec![0f32; n]);
    for p in x.d.chunks_exact(n) {
        m.iter_mut().zip(p).for_each(|(a, b)| *a += b);
    }
    m.iter_mut().for_each(|a| *a /= x.c as f32);
    for p in x.d.chunks_exact(n) {
        for i in 0..n {
            let q = p[i] - m[i];
            v[i] += q * q;
        }
    }
    v.iter_mut().for_each(|a| *a = 1.0 / (*a / x.c as f32 + 1e-5).sqrt());
    let mut d = vec![0f32; x.d.len()];
    for c in 0..x.c {
        let (g, b) = (e.g[c], e.b[c]);
        for (i, (o, p)) in d[c * n..(c + 1) * n].iter_mut().zip(&x.d[c * n..(c + 1) * n]).enumerate() {
            *o = (p - m[i]) * v[i] * g + b;
        }
    }
    Some(Planes { c: x.c, h: x.h, w: x.w, d })
}

fn looked(x: &Planes, heads: usize, p: &Conv, q: &Conv) -> Option<Planes> {
    let a = conv(x, p)?;
    let (t, c) = (x.h * x.w, q.ci);
    let z = c / heads;
    let by = 1.0 / (z as f32).sqrt();
    let mut d = vec![0f32; c * t];
    let mut s = vec![0f32; t];
    for h in 0..heads {
        let plane = |k: usize, i: usize| &a.d[((k * c + h * z + i) * t)..((k * c + h * z + i + 1) * t)];
        for u in 0..t {
            // how much each place has of what the place u seeks
            s.fill(0.0);
            for i in 0..z {
                let k = plane(0, i)[u] * by;
                s.iter_mut().zip(plane(1, i)).for_each(|(o, v)| *o += k * v);
            }
            let most = s.iter().cloned().fold(f32::MIN, f32::max);
            let mut sum = 0f32;
            for v in s.iter_mut() {
                *v = (*v - most).exp();
                sum += *v;
            }
            let k = 1.0 / sum;
            for i in 0..z {
                d[(h * z + i) * t + u] = crate::letters_of::dot(&s, plane(2, i)) * k;
            }
        }
    }
    conv(&Planes { c, h: x.h, w: x.w, d }, q)
}

fn conv(x: &Planes, k: &Conv) -> Option<Planes> {
    let [kh, kw] = k.k;
    let [sh, sw] = k.s;
    let [ph, pw] = k.p;
    let [dh, dw] = k.d;
    if x.c != k.ci || x.h + 2 * ph < dh * (kh - 1) + 1 || x.w + 2 * pw < dw * (kw - 1) + 1 {
        return None;
    }
    let oh = (x.h + 2 * ph - dh * (kh - 1) - 1) / sh + 1;
    let ow = (x.w + 2 * pw - dw * (kw - 1) - 1) / sw + 1;
    // the rows that go in, with room at their ends; every second column by itself where every second is taken
    let lw = (x.w + 2 * pw).div_ceil(sw) + 8;
    let bare = pw == 0 && sw == 1;
    let mut rows = Vec::new();
    if !bare {
        rows = vec![0f32; x.c * x.h * lw * sw];
        for r in 0..x.c * x.h {
            let from = &x.d[r * x.w..(r + 1) * x.w];
            let to = &mut rows[r * lw * sw..(r + 1) * lw * sw];
            if sw == 1 {
                to[pw..pw + x.w].copy_from_slice(from);
            } else {
                for (i, v) in from.iter().enumerate() {
                    let q = i + pw;
                    to[(q & 1) * lw + q / 2] = *v;
                }
            }
        }
    }
    let none = vec![0f32; ow + 8];
    let mut d = vec![0f32; k.co * oh * ow];
    let per = if k.apart { kh * kw } else { k.ci * kh * kw };
    // where each of the rows a row is made of begins: for all planes that come out the same, or for each its own
    let start = |c: usize, y: usize, ky: usize, kx: usize| -> *const f32 {
        let iy = y * sh + ky * dh;
        if iy < ph || iy - ph >= x.h {
            return none.as_ptr();
        }
        let r = c * x.h + iy - ph;
        let q = kx * dw;
        // inside the row: q + (ow - 1) * sw < x.w + 2 * pw
        if bare {
            x.d[r * x.w + q..r * x.w + q + ow].as_ptr()
        } else {
            let at = r * lw * sw + (q % sw) * lw + q / sw;
            rows[at..at + ow].as_ptr()
        }
    };
    let mut from: Vec<*const f32> = Vec::with_capacity(per);
    let mut out: Vec<*mut f32> = (0..k.co).map(|_| core::ptr::null_mut()).collect();
    for y in 0..oh {
        for (o, p) in out.iter_mut().enumerate() {
            let row = &mut d[(o * oh + y) * ow..(o * oh + y + 1) * ow];
            row.fill(k.b[o]);
            *p = row.as_mut_ptr();
        }
        if k.apart {
            for o in 0..k.co {
                from.clear();
                for ky in 0..kh {
                    for kx in 0..kw {
                        from.push(start(o, y, ky, kx));
                    }
                }
                // SAFETY: every pointer of `from` has `ow` values after it, and `out[o]` is a row of `d` by itself
                unsafe { taps(&out[o..o + 1], &from, &k.w[o * per..(o + 1) * per], per, ow) }
            }
        } else {
            from.clear();
            for c in 0..k.ci {
                for ky in 0..kh {
                    for kx in 0..kw {
                        from.push(start(c, y, ky, kx));
                    }
                }
            }
            for o in (0..k.co).step_by(4) {
                let e = (o + 4).min(k.co);
                // SAFETY: as above; the rows of `out` do not overlap
                unsafe { taps(&out[o..e], &from, &k.w[o * per..e * per], per, ow) }
            }
        }
    }
    bent(&mut d, k.act);
    Some(Planes { c: k.co, h: oh, w: ow, d })
}

/// Adds to each row of `out` the rows `from`, each times its weight (`w`: `per` weights for each of `out`).
/// # Safety
/// `n` values can be read after every pointer of `from` and written after every pointer of `out`; those of `out` are apart.
pub(crate) unsafe fn taps(out: &[*mut f32], from: &[*const f32], w: &[f32], per: usize, n: usize) {
    debug_assert!(from.len() == per && w.len() == per * out.len());
    #[cfg(target_arch = "aarch64")]
    if out.len() == 4 {
        return four(out, from, w, per, n);
    }
    for (o, p) in out.iter().enumerate() {
        let w = &w[o * per..(o + 1) * per];
        let to = core::slice::from_raw_parts_mut(*p, n);
        let mut t = 0;
        while t + 8 <= per {
            let r: [&[f32]; 8] = core::array::from_fn(|i| core::slice::from_raw_parts(from[t + i], n));
            let k: [f32; 8] = core::array::from_fn(|i| w[t + i]);
            for x in 0..n {
                let mut v = to[x];
                v = mla(v, r[0][x], k[0]);
                v = mla(v, r[1][x], k[1]);
                v = mla(v, r[2][x], k[2]);
                v = mla(v, r[3][x], k[3]);
                v = mla(v, r[4][x], k[4]);
                v = mla(v, r[5][x], k[5]);
                v = mla(v, r[6][x], k[6]);
                v = mla(v, r[7][x], k[7]);
                to[x] = v;
            }
            t += 8;
        }
        while t < per {
            let r = core::slice::from_raw_parts(from[t], n);
            let k = w[t];
            for x in 0..n {
                to[x] = mla(to[x], r[x], k);
            }
            t += 1;
        }
    }
}

#[inline(always)]
pub(crate) fn mla(a: f32, b: f32, c: f32) -> f32 {
    if cfg!(any(target_arch = "aarch64", target_feature = "fma")) {
        b.mul_add(c, a)
    } else {
        a + b * c
    }
}

/// [taps] for four rows at once: what goes in is loaded once for the four.
#[cfg(target_arch = "aarch64")]
unsafe fn four(out: &[*mut f32], from: &[*const f32], w: &[f32], per: usize, n: usize) {
    use core::arch::aarch64::*;
    let mut t = 0;
    while t + 4 <= per {
        let f = [from[t], from[t + 1], from[t + 2], from[t + 3]];
        let k = [vld1q_f32(w.as_ptr().add(t)), vld1q_f32(w.as_ptr().add(per + t)), vld1q_f32(w.as_ptr().add(2 * per + t)), vld1q_f32(w.as_ptr().add(3 * per + t))];
        let mut x = 0;
        while x + 8 <= n {
            let mut a = [vld1q_f32(out[0].add(x)), vld1q_f32(out[1].add(x)), vld1q_f32(out[2].add(x)), vld1q_f32(out[3].add(x))];
            let mut b = [vld1q_f32(out[0].add(x + 4)), vld1q_f32(out[1].add(x + 4)), vld1q_f32(out[2].add(x + 4)), vld1q_f32(out[3].add(x + 4))];
            macro_rules! tap {
                ($l:literal) => {
                    let (p, q) = (vld1q_f32(f[$l].add(x)), vld1q_f32(f[$l].add(x + 4)));
                    a[0] = vfmaq_laneq_f32::<$l>(a[0], p, k[0]);
                    b[0] = vfmaq_laneq_f32::<$l>(b[0], q, k[0]);
                    a[1] = vfmaq_laneq_f32::<$l>(a[1], p, k[1]);
                    b[1] = vfmaq_laneq_f32::<$l>(b[1], q, k[1]);
                    a[2] = vfmaq_laneq_f32::<$l>(a[2], p, k[2]);
                    b[2] = vfmaq_laneq_f32::<$l>(b[2], q, k[2]);
                    a[3] = vfmaq_laneq_f32::<$l>(a[3], p, k[3]);
                    b[3] = vfmaq_laneq_f32::<$l>(b[3], q, k[3]);
                };
            }
            tap!(0);
            tap!(1);
            tap!(2);
            tap!(3);
            for o in 0..4 {
                vst1q_f32(out[o].add(x), a[o]);
                vst1q_f32(out[o].add(x + 4), b[o]);
            }
            x += 8;
        }
        while x < n {
            for o in 0..4 {
                let mut v = *out[o].add(x);
                for i in 0..4 {
                    v = (*f[i].add(x)).mul_add(w[o * per + t + i], v);
                }
                *out[o].add(x) = v;
            }
            x += 1;
        }
        t += 4;
    }
    while t < per {
        for o in 0..4 {
            let k = w[o * per + t];
            for x in 0..n {
                *out[o].add(x) = (*from[t].add(x)).mul_add(k, *out[o].add(x));
            }
        }
        t += 1;
    }
}

/// How much of each pixel of a picture is a letter, tashkeel and outline (0..255 each), by the letters network. The
/// picture is given a margin of its own edge, and its sides made whole sixteens, as in training.
pub fn shares(net: &Net, argb: &[i32], w: usize, h: usize, letters: &mut [u8], marks: &mut [u8], outline: &mut [u8]) -> bool {
    const BY: usize = 16;
    if w == 0 || h == 0 || argb.len() != w * h || letters.len() != w * h || marks.len() != w * h || outline.len() != w * h {
        return false;
    }
    let (pw, ph) = ((w + 2 * BY).div_ceil(16) * 16, (h + 2 * BY).div_ceil(16) * 16);
    let mut d = vec![0f32; 3 * pw * ph];
    for y in 0..ph {
        let sy = y.saturating_sub(BY).min(h - 1) * w;
        for x in 0..pw {
            let v = argb[sy + x.saturating_sub(BY).min(w - 1)];
            for c in 0..3 {
                d[(c * ph + y) * pw + x] = ((v >> (16 - 8 * c)) & 255) as f32 * (4.0 / 255.0) - 2.0;
            }
        }
    }
    let Some(out) = net.run(Planes { c: 3, h: ph, w: pw, d }) else { return false };
    let p = &out[0];
    if p.c != 4 || p.h != ph || p.w != pw {
        return false;
    }
    let n = pw * ph;
    for y in 0..h {
        for x in 0..w {
            let i = (y + BY) * pw + x + BY;
            let v = [p.d[i], p.d[n + i], p.d[2 * n + i], p.d[3 * n + i]];
            let most = v[0].max(v[1]).max(v[2]).max(v[3]);
            let e = [(v[0] - most).exp(), (v[1] - most).exp(), (v[2] - most).exp(), (v[3] - most).exp()];
            let s = 255.0 / (e[0] + e[1] + e[2] + e[3]);
            let o = y * w + x;
            letters[o] = (e[0] * s + 0.5) as u8;
            marks[o] = (e[1] * s + 0.5) as u8;
            outline[o] = (e[2] * s + 0.5) as u8;
        }
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    struct Rng(u64);
    impl Rng {
        fn next(&mut self) -> u64 {
            self.0 ^= self.0 << 13;
            self.0 ^= self.0 >> 7;
            self.0 ^= self.0 << 17;
            self.0
        }
        fn f(&mut self) -> f32 {
            (self.next() % 2001) as f32 / 1000.0 - 1.0
        }
        fn below(&mut self, n: usize) -> usize {
            (self.next() % n as u64) as usize
        }
    }

    /// A convolution as its definition says it.
    fn plain(x: &Planes, k: &Conv) -> Planes {
        let oh = (x.h + 2 * k.p[0] - k.d[0] * (k.k[0] - 1) - 1) / k.s[0] + 1;
        let ow = (x.w + 2 * k.p[1] - k.d[1] * (k.k[1] - 1) - 1) / k.s[1] + 1;
        let mut d = Vec::new();
        for o in 0..k.co {
            for y in 0..oh {
                for q in 0..ow {
                    let mut v = k.b[o] as f64;
                    for (n, c) in (if k.apart { o..o + 1 } else { 0..k.ci }).enumerate() {
                        for i in 0..k.k[0] {
                            for j in 0..k.k[1] {
                                let (sy, sx) = ((y * k.s[0] + i * k.d[0]) as isize - k.p[0] as isize, (q * k.s[1] + j * k.d[1]) as isize - k.p[1] as isize);
                                if sy < 0 || sx < 0 || sy >= x.h as isize || sx >= x.w as isize {
                                    continue;
                                }
                                let per = if k.apart { 1 } else { k.ci } * k.k[0] * k.k[1];
                                v += x.d[(c * x.h + sy as usize) * x.w + sx as usize] as f64 * k.w[o * per + (n * k.k[0] + i) * k.k[1] + j] as f64;
                            }
                        }
                    }
                    let mut v = [v as f32];
                        bent(&mut v, k.act);
                        d.push(v[0]);
                }
            }
        }
        Planes { c: k.co, h: oh, w: ow, d }
    }

    #[test]
    fn a_convolution_is_what_its_definition_says() {
        let mut r = Rng(0x9e37_79b9_7f4a_7c15);
        for n in 0..240 {
            let apart = n % 4 == 3;
            let ci = 1 + r.below(9);
            let co = if apart { ci } else { 1 + r.below(11) };
            let k = [1 + 2 * r.below(2), 1 + 2 * r.below(3)];
            let d = [1 + r.below(2), 1 + r.below(4)];
            let p = [r.below(k[0] * d[0] / 2 + 1), r.below(k[1] * d[1] / 2 + 1)];
            let (h, w) = (k[0] * d[0] + r.below(9), k[1] * d[1] + r.below(40));
            let per = if apart { 1 } else { ci } * k[0] * k[1];
            let c = Conv { ci, co, k, s: [1 + r.below(2), 1 + r.below(2)], p, d, apart, act: n % 3, w: (0..co * per).map(|_| r.f()).collect(), b: (0..co).map(|_| r.f()).collect() };
            let x = Planes { c: ci, h, w, d: (0..ci * h * w).map(|_| r.f()).collect() };
            let (a, b) = (conv(&x, &c).unwrap(), plain(&x, &c));
            assert_eq!((a.c, a.h, a.w), (b.c, b.h, b.w));
            for (u, v) in a.d.iter().zip(&b.d) {
                assert!((u - v).abs() < 1e-4, "{u} for {v}: case {n}");
            }
        }
    }

    #[test]
    fn four_pixels_as_four_planes_and_back() {
        let mut r = Rng(77);
        let x = Planes { c: 3, h: 6, w: 10, d: (0..180).map(|_| r.f()).collect() };
        let y = unshuffle(&x).unwrap();
        assert_eq!((y.c, y.h, y.w), (12, 3, 5));
        assert_eq!(y.d[1], x.d[2]);
        assert_eq!(y.d[15], x.d[1]);
        assert_eq!(shuffle(&y).unwrap().d, x.d);
        assert!(unshuffle(&Planes { c: 1, h: 3, w: 4, d: vec![0.0; 12] }).is_none());
    }

    #[test]
    fn half_precision() {
        for (h, f) in [(0x3c00u16, 1.0f32), (0xc000, -2.0), (0x3555, 0.333_251_95), (0x0001, 5.960_464_5e-8), (0x7bff, 65504.0), (0x0000, 0.0)] {
            assert_eq!(half(h), f);
        }
    }

    #[test]
    fn a_file_that_is_none() {
        assert!(Net::load(b"").is_none());
        assert!(Net::load(b"HSN1").is_none());
        assert!(Net::load(&[b"HSN1".as_slice(), &[1, 0, 0, 0, 1, 0, 0, 0, 0, 0, 3, 0]].concat()).is_none());
        // one step that is right, with a byte too many
        let mut f = [b"HSN1".as_slice(), &[1, 0, 0, 0, 5, 0, 0, 0, 0, 0]].concat();
        assert!(Net::load(&f).is_some());
        f.push(0);
        assert!(Net::load(&f).is_none());
    }
}
