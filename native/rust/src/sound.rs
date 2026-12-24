//! Puts a subtitle in step with what is said in the film itself, when there is no other subtitle to go by (3.0.54).
//!
//! What is known of the sound is only when somebody speaks ([crate::speech]): a line stands while somebody speaks, and between
//! lines it is mostly quiet. So a stretch of lines is where its lines, and the silences after them, fall on the sound better
//! than chance would have them; the rest — frame rates, stretches moved each on its own, the price of dividing — is the same
//! engine that works from another subtitle ([crate::sync]).
//!
//! alass and ffsubsync do this with a detector that answers yes or no, and count only what is covered; here every 32 ms has odds
//! of its own both ways, measured on films whose lines' true times are known.

use crate::sync::{at_rate, side, side_by_side, tally, Answer, Fit, Found, Line, Options, Part, Side, Trust, RATES};

/// How long a piece of the sound is ([crate::speech::PIECE]), in milliseconds.
const STEP: f64 = 32.0;
/// The silence after a line that says something, at most.
const REST: f64 = 8000.0;

/// What a piece of the sound says for a line standing there, for none standing, for one beginning and for one ending: natural
/// logarithms, to be summed over a stretch of lines. Learned (bench/speech) as what tells the true place of a stretch from its
/// other places best, on films whose lines' true times are known. By the chance of speech in the piece itself, in the 0.2 s
/// around it and in the 0.7 s around it, each in eight steps (0–2 %, –10, –30, –50, –70, –90, –98, –100); for an edge, by how
/// much likelier speech is in the 0.3 s after it than before.
const STEPS: [f64; 7] = [5.0, 26.0, 77.0, 128.0, 179.0, 230.0, 250.0];
const AROUND: [i64; 3] = [0, 3, 10];
const SHOWN: [[f64; 8]; 3] = [
    [-0.0247, -0.0176, -0.0157, 0.0070, 0.0107, 0.0036, 0.0170, 0.0210],
    [0.0044, 0.0008, -0.0179, -0.0176, 0.0048, 0.0096, 0.0127, 0.0045],
    [0.0153, 0.0096, 0.0133, 0.0165, -0.0018, -0.0150, -0.0209, -0.0158],
];
const NONE: [[f64; 8]; 3] = [
    [0.0159, 0.0054, 0.0387, 0.0304, 0.0099, -0.0354, -0.0311, -0.0402],
    [0.0195, 0.0455, 0.0132, -0.0070, -0.0010, 0.0150, -0.0203, -0.0714],
    [-0.0269, -0.0305, -0.0276, -0.0097, -0.0333, 0.0126, 0.0508, 0.0582],
];
const BEGINS: [f64; 8] = [-0.0511, -0.0703, -0.0279, -0.2602, -0.2010, 0.2460, 0.2137, 0.1508];
const ENDS: [f64; 8] = [-0.0145, 0.0317, 0.0653, -0.1560, -0.3199, 0.1447, 0.1147, 0.1341];
/// A line's edges are not told apart closer than this, in pieces.
const LEAST: f64 = 6.0;
/// How far out of the film a line may be, in milliseconds, and what one further out is worth: nobody can speak there.
const OUT: f64 = 1500.0;
const OUTSIDE: f64 = -3.0;

pub(crate) struct Heard<'a> {
    t: &'a Side,
    /// what the sound up to every piece says for a line standing, and for none
    shown: Vec<f64>,
    none: Vec<f64>,
    begins: Vec<f64>,
    ends: Vec<f64>,
    /// how long each line stands (until the next one, when that comes over it), and how long it is silent after it, at most [REST]
    stay: Vec<f64>,
    rest: Vec<f64>,
    /// what each line would have anywhere: its odds are against this
    anywhere: Vec<f64>,
    /// the chance of speech, summed
    sum: Vec<f64>,
}

/// The mean of [v]'s running sums over the pieces from [a] to [b] beside every piece.
fn around(sum: &[f64], n: usize, a: i64, b: i64) -> Vec<f64> {
    (0..n as i64)
        .map(|k| {
            let (x, y) = ((k + a).clamp(0, n as i64) as usize, (k + b + 1).clamp(0, n as i64) as usize);
            (sum[y] - sum[x]) / (b - a + 1) as f64
        })
        .collect()
}

fn running(v: impl Iterator<Item = f64>) -> Vec<f64> {
    let mut x = 0.0;
    std::iter::once(0.0).chain(v.map(|y| { x += y; x })).collect()
}

impl<'a> Heard<'a> {
    pub(crate) fn new(said: &[u8], t: &'a Side) -> Heard<'a> {
        let n = said.len();
        let sum = running(said.iter().map(|&x| x as f64));
        let which = |x: f64| STEPS.iter().filter(|e| x >= **e).count();
        let (mut a, mut b) = (vec![0f64; n], vec![0f64; n]);
        for (k, &wide) in AROUND.iter().enumerate() {
            for (i, m) in around(&sum, n, -wide, wide).into_iter().enumerate() {
                let q = which(m);
                a[i] += SHOWN[k][q];
                b[i] += NONE[k][q];
            }
        }
        let (after, before) = (around(&sum, n, 1, 9), around(&sum, n, -9, -1));
        let turn = |w: &[f64; 8]| -> Vec<f64> { after.iter().zip(&before).map(|(x, y)| w[(((x - y) / 255.0 + 1.0) * 4.0).clamp(0.0, 7.0) as usize]).collect() };
        let many = t.s.len();
        let next = |i: usize| if i + 1 < many { t.s[i + 1] } else { t.e[i] + REST / 2.0 };
        // ends that cannot be right, every line running on over the ones after it: then each stands for as long as it takes to say
        let over = (1..many).filter(|&i| t.e[i - 1] > t.s[i] + 500.0).count() * 2 > many;
        let end = |i: usize| if over { t.e[i].min(t.s[i] + 500.0 + 55.0 * t.letters(i)) } else { t.e[i] };
        let stay: Vec<f64> = (0..many).map(|i| (end(i).min(next(i).max(t.s[i] + 300.0)) - t.s[i]).max(LEAST * STEP)).collect();
        let rest = (0..many).map(|i| (next(i) - t.s[i] - stay[i]).clamp(0.0, REST)).collect();
        let mut h = Heard { t, shown: running(a.into_iter()), none: running(b.into_iter()), begins: turn(&BEGINS), ends: turn(&ENDS), stay, rest, anywhere: vec![0.0; many], sum };
        // places all over the film, the same ones for every line
        let long = n as f64 * STEP;
        let at: Vec<f64> = (0..512).map(|k| (k as f64 * 0.618_033_988_75).fract() * long).collect();
        h.anywhere = (0..many)
            .map(|i| {
                let v: Vec<f64> = at.iter().map(|&x| h.line(i, x, 1.0)).collect();
                let top = v.iter().copied().fold(f64::MIN, f64::max);
                top + (v.iter().map(|x| (x - top).exp()).sum::<f64>() / v.len() as f64).ln()
            })
            .collect();
        h
    }

    /// A running sum at a time: before the film and after it, it is quiet.
    #[inline]
    fn at(v: &[f64], quiet: f64, x: f64) -> f64 {
        let (x, n) = (x / STEP, v.len() - 1);
        if x <= 0.0 {
            return x * quiet;
        }
        let k = x as usize;
        if k >= n {
            return v[n] + (x - n as f64) * quiet;
        }
        v[k] + (v[k + 1] - v[k]) * (x - k as f64)
    }

    /// What an edge at a time is worth.
    #[inline]
    fn edge(v: &[f64], quiet: f64, x: f64) -> f64 {
        let x = x / STEP;
        if x < 0.0 {
            return quiet;
        }
        let (k, f) = (x as usize, x.fract());
        let q = |k: usize| v.get(k).copied().unwrap_or(quiet);
        q(k) * (1.0 - f) + q(k + 1) * f
    }

    /// Somebody speaks between two times, for a good part of them.
    fn spoken(&self, from: f64, to: f64) -> bool {
        let n = self.sum.len() - 1;
        let k = |x: f64| ((x / STEP).max(0.0) as usize).min(n);
        let (a, b) = (k(from), k(to).max(k(from) + 1).min(n));
        b > a && (self.sum[b] - self.sum[a]) / (b - a) as f64 > 60.0
    }

    /// The odds of a line's standing at a time, and of the silence after it.
    #[inline]
    fn both(&self, i: usize, x: f64, rate: f64) -> (f64, f64) {
        let e = x + self.stay[i] * rate;
        let (q, z) = (quiet(&SHOWN), quiet(&NONE));
        let s = Self::at(&self.shown, q, e) - Self::at(&self.shown, q, x) + Self::edge(&self.begins, BEGINS[4], x) + Self::edge(&self.ends, ENDS[4], e);
        let r = self.rest[i] * rate;
        (s, if r > 0.0 { Self::at(&self.none, z, e + r) - Self::at(&self.none, z, e) } else { 0.0 })
    }
}

/// What a piece without any speech around it says.
fn quiet(w: &[[f64; 8]; 3]) -> f64 {
    w[0][0] + w[1][0] + w[2][0]
}

impl Fit for Heard<'_> {
    fn t(&self) -> &Side {
        self.t
    }
    #[inline]
    fn line(&self, i: usize, x: f64, rate: f64) -> f64 {
        if x < -OUT || x + self.stay[i] * rate > (self.shown.len() - 1) as f64 * STEP + OUT {
            return OUTSIDE;
        }
        let (a, b) = self.both(i, x, rate);
        a + b - self.anywhere[i]
    }
}

/// Lines of a stretch, and how far one begins after another.
const LONG: usize = 40;
/// Offsets are looked at this many pieces apart, first.
const COARSE: usize = 2;

/// For every stretch of lines, the offsets at which it falls on the sound best, and how well; the sum of the best; and the offsets
/// that serve all of them together best.
fn places(p: &Heard, rate: f64, reach: f64, look: bool) -> (Vec<(f64, f64)>, f64) {
    let t = p.t;
    let n = t.s.len();
    let pieces = p.shown.len() - 1;
    let coarse = if look { COARSE * 2 } else { COARSE };
    let grid = STEP * coarse as f64;
    let film = (pieces / coarse) as i64;
    let place = |x: f64| (x / grid).round() as i64;
    // lines may begin before zero
    let first = place(t.s[0] * rate).min(0);
    let last = place((0..n).map(|i| t.s[i] + p.stay[i] + p.rest[i]).fold(0.0, f64::max) * rate) + 3;
    // offsets from where the last line is at the film's beginning to where the first is at its end
    let most = (reach / grid).min(1e9) as i64;
    let (lo, hi) = (-(last.min(most)), (film - place(t.s[0] * rate)).min(most));
    if hi <= lo {
        return (vec![], 0.0);
    }
    let many = (hi - lo) as usize;
    let pad = -lo - first + 2;
    // everything at every [coarse]th piece: an offset is then a step in it
    let all_of = |f: &dyn Fn(f64) -> f64| -> Vec<f32> { (0..pad + film + last + 8).map(|k| f((k - pad) as f64 * grid) as f32).collect() };
    let a = all_of(&|x| Heard::at(&p.shown, quiet(&SHOWN), x));
    let b = all_of(&|x| Heard::at(&p.none, quiet(&NONE), x));
    // a line's end closes its standing and opens its silence
    let ends: Vec<f32> = all_of(&|x| Heard::edge(&p.ends, ENDS[4], x)).iter().zip(a.iter().zip(&b)).map(|(z, (x, y))| z + x - y).collect();
    let begins: Vec<f32> = all_of(&|x| Heard::edge(&p.begins, BEGINS[4], x)).iter().zip(&a).map(|(z, x)| z - x).collect();
    let step = LONG / 2;
    let halves: Vec<(usize, usize)> = {
        let k = (n / step).max(1);
        (0..k).map(|h| (h * step, if h + 1 == k { n } else { (h + 1) * step })).collect()
    };
    // a half's offsets are those that leave all of it in the film
    let span = |h: usize| -> (usize, usize) {
        let (x, y) = halves[h];
        let from = (-place(t.s[x] * rate) - place(OUT)).max(lo);
        let to = (film - place((t.s[y - 1] + p.stay[y - 1]) * rate) + place(OUT)).min(hi);
        if to <= from { (0, 0) } else { ((from - lo) as usize, (to - lo) as usize) }
    };
    let sum = |h: usize| -> (usize, Vec<f32>) {
        let (from, to) = span(h);
        let mut v = vec![0f32; to - from];
        for i in halves[h].0..halves[h].1 {
            let q = |x: f64| (place(x) + lo + pad) as usize + from;
            let (s, e) = (t.s[i] * rate, (t.s[i] + p.stay[i]) * rate);
            let (s, e, r) = (q(s), q(e), q(e + p.rest[i] * rate));
            let k = v.len();
            let (s, e, r, z) = (&begins[s..s + k], &ends[e..e + k], &b[r..r + k], p.anywhere[i] as f32);
            for (x, v) in v.iter_mut().enumerate() {
                *v += s[x] + e[x] + r[x] - z;
            }
        }
        (from, v)
    };
    let mut out = Vec::new();
    let mut total = 0.0;
    // all of them moved by one offset; those it would leave outside the film count against it
    let mut all = vec![0f32; many];
    let near = (1000.0 / grid) as usize;
    let tops = |v: &[f32], most: usize| -> Vec<(f32, usize)> {
        let mut o: Vec<(f32, usize)> = Vec::with_capacity(most + 1);
        for (k, &x) in v.iter().enumerate() {
            if o.len() == most && x <= o[most - 1].0 {
                continue;
            }
            if let Some(q) = o.iter().position(|t| t.1.abs_diff(k) < near) {
                if x > o[q].0 {
                    o[q] = (x, k);
                }
            } else {
                o.truncate(most - 1);
                o.push((x, k));
            }
            o.sort_by(|x, y| y.0.total_cmp(&x.0));
        }
        o
    };
    let mut one = sum(0);
    for h in 0..halves.len() {
        let beyond = OUTSIDE as f32 * (halves[h].1 - halves[h].0) as f32;
        let to = one.0 + one.1.len();
        all[..one.0].iter_mut().for_each(|x| *x += beyond);
        all[to..].iter_mut().for_each(|x| *x += beyond);
        all[one.0..to].iter_mut().zip(&one.1).for_each(|(x, y)| *x += y);
        let two = if h + 1 < halves.len() { Some(sum(h + 1)) } else { None };
        if h == 0 || two.is_some() {
            let w = two.as_ref().unwrap_or(&one);
            let (from, to) = (one.0.max(w.0), to.min(w.0 + w.1.len()));
            if from < to {
                let both: Vec<f32> = if two.is_some() { one.1[from - one.0..to - one.0].iter().zip(&w.1[from - w.0..to - w.0]).map(|(x, y)| x + y).collect() } else { one.1.clone() };
                let got = tops(&both, if look { 1 } else { 6 });
                total += got[0].0.max(0.0) as f64;
                if !look {
                    out.extend(got.iter().filter(|g| g.0 > got[0].0 - 12.0).map(|g| (((g.1 + from) as i64 + lo) as f64 * grid, g.0 as f64)));
                }
            }
        }
        if let Some(w) = two { one = w }
    }
    let whole = tops(&all, 4);
    out.extend(whole.iter().filter(|g| g.0 > 0.0).map(|g| ((g.1 as i64 + lo) as f64 * grid, g.0 as f64)));
    (out, total.max(2.0 * whole[0].0 as f64))
}

/// The rate the parts themselves ask for: how much later the later quarters of each want to be than the earlier ones.
fn slope(p: &Heard, f: &Found) -> Option<f64> {
    let (mut up, mut down, mut long) = (0.0, 0.0, 0.0f64);
    for &(a, b, d) in &f.parts {
        let k = ((b - a) / 40).min(12);
        if k < 3 {
            continue;
        }
        let q: Vec<(f64, f64)> = (0..k)
            .map(|h| {
                let (x, y) = (a + (b - a) * h / k, a + (b - a) * (h + 1) / k);
                (p.t.s[(x + y) / 2], crate::sync::settle_by(p, x, y, d, f.rate, 400.0, &f.awake) - d)
            })
            .collect();
        // the middle one of the slopes between them
        let mut s: Vec<f64> = Vec::new();
        for i in 0..k {
            for j in i + 1..k {
                s.push((q[j].1 - q[i].1) / (q[j].0 - q[i].0).max(1.0));
            }
        }
        s.sort_by(|a, b| a.total_cmp(b));
        let w = (q[k - 1].0 - q[0].0).powi(2);
        up += s[s.len() / 2] * w;
        down += w;
        long = long.max(q[k - 1].0 - q[0].0);
    }
    if down == 0.0 || (up / down * long).abs() < 90.0 { None } else { Some(up / down) }
}

/// [said]: for every 32 ms of the film, how likely it is that somebody speaks (0..255).
pub fn sync_sound(said: &[u8], subtitle: &[Line], opt: &Options, tell: &dyn Fn(f32) -> bool) -> Option<Answer> {
    let t = side(subtitle);
    if t.s.len() < 5 || said.len() < 300 {
        return None;
    }
    let p = Heard::new(said, &t);
    let reach = if opt.reach > 0 { opt.reach as f64 } else { f64::MAX };
    let rates: &[f64] = if opt.rates { &RATES } else { &RATES[..1] };
    let mut tried: Vec<(f64, f64)> = if rates.len() == 1 { vec![(1.0, 0.0)] } else {
        side_by_side(rates, &|part| tell(0.6 * part), &|&rate| (rate, places(&p, rate, reach, true).1))?
    };
    tried.sort_by(|a, b| b.1.total_cmp(&a.1));
    tried.truncate(3);
    if !tried.iter().any(|x| x.0 == 1.0) {
        tried.push((1.0, 0.0));
    }
    let mut best: Option<Found> = None;
    for f in side_by_side(&tried, &|part| tell(0.6 + 0.3 * part), &|x| at_rate(&p, x.0, places(&p, x.0, reach, false).0, opt.parts))?.into_iter().flatten() {
        if best.as_ref().map_or(true, |b| f.odds > b.odds) {
            best = Some(f);
        }
    }
    let mut best = best?;
    if opt.rates {
        for _ in 0..3 {
            let Some(s) = slope(&p, &best) else { break };
            if s.abs() > 0.004 {
                break;
            }
            let rate = best.rate * (1.0 + s);
            let c = places(&p, rate, reach, false).0;
            match at_rate(&p, rate, c, opt.parts) {
                Some(f) if f.odds > best.odds + 3.0 => best = f,
                _ => break,
            }
        }
    }
    tell(1.0);
    Some(answer(&p, subtitle, best))
}

fn answer(p: &Heard, subtitle: &[Line], f: Found) -> Answer {
    let t = p.t;
    let (whole, awake) = tally(p, f.rate, &f.places(p));
    let mut partner = vec![-1i32; subtitle.len()];
    let mut order: Vec<usize> = (0..subtitle.len()).collect();
    order.sort_by_key(|&i| (subtitle[i].start, subtitle[i].end));
    let mut rank = vec![0usize; subtitle.len()];
    for (k, &i) in order.iter().enumerate() {
        rank[i] = k;
    }
    let mut parts = Vec::new();
    let mut found = 0;
    for (k, &(a, b, d)) in f.parts.iter().enumerate() {
        let (mut got, mut o) = (0, 0.0);
        for i in a..b {
            let x = f.at(d, t.s[i]);
            o += p.line(i, x, f.rate);
            // somebody speaks while it stands
            if awake[i] && p.spoken(x, x + p.stay[i] * f.rate) {
                got += 1;
                partner[t.at[i]] = 0;
            }
        }
        found += got;
        parts.push(Part {
            from: if k == 0 { 0 } else { rank[t.at[a]] },
            to: if k + 1 == f.parts.len() { subtitle.len() } else { rank[t.at[b]] },
            shift: d,
            counted: b - a,
            found: got,
            lacking: (a..b).filter(|&i| !awake[i]).count(),
            odds: o,
        });
    }
    let mut times = vec![(0i64, 0i64); subtitle.len()];
    for part in &parts {
        for &i in &order[part.from..part.to.max(part.from)] {
            let x = f.at(part.shift, subtitle[i].start as f64);
            let s = x.round() as i64;
            times[i] = (s, ((x + (subtitle[i].end - subtitle[i].start) as f64 * f.rate).round() as i64).max(s));
        }
    }
    let counted = t.s.len();
    let odds = whole - 9.0 * (parts.len() - 1) as f64;
    let share = found as f64 / counted as f64;
    // measured on right pairs of films and subtitles and on wrong ones, and on pieces of a few dozen lines
    let trust = if odds >= 40.0 + 0.25 * counted as f64 && share >= 0.6 {
        Trust::Sure
    } else if odds >= 22.0 + 0.14 * counted as f64 && share >= 0.4 {
        Trust::Look
    } else {
        Trust::Nothing
    };
    Answer { rate: f.rate, parts, partner, exact: times.clone(), times, trust, counted, found, lacking: awake.iter().filter(|x| !**x).count(), odds, off: 0.0, bent: false }
}
