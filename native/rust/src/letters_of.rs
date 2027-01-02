//! Getting used to the letters of one video (3.0.52): the last step of the reader network ([Top]: how much each thing
//! seen speaks for each letter) learned again from the video's own lines as they were read, staying near what it was.
//! What is learned is what connectionist temporal classification asks for: that the places of a line, right to left,
//! speak for its letters in their order, wherever each of them stands.

/// `classes` × `traits` weights and a bias for each class; class 0 is «nothing here».
#[derive(Clone)]
pub struct Top {
    pub classes: usize,
    pub traits: usize,
    pub w: Vec<f32>,
    pub b: Vec<f32>,
}

/// A line: what was seen at its places (`traits` bytes each, less 128, times `by`), and the classes of its letters.
pub struct Line<'a> {
    pub seen: &'a [u8],
    pub by: f32,
    pub letters: &'a [u16],
}

impl Top {
    /// The probability of every class at every place, one place after another.
    pub fn speak(&self, seen: &[u8], by: f32) -> Vec<f32> {
        let (c, f) = (self.classes, self.traits);
        let n = seen.len() / f;
        let mut out = vec![0f32; n * c];
        let mut x = vec![0f32; f];
        for t in 0..n {
            for (a, b) in x.iter_mut().zip(&seen[t * f..(t + 1) * f]) {
                *a = (*b as f32 - 128.0) * by;
            }
            let row = &mut out[t * c..(t + 1) * c];
            for (k, o) in row.iter_mut().enumerate() {
                *o = self.b[k] + dot(&self.w[k * f..(k + 1) * f], &x);
            }
            let most = row.iter().cloned().fold(f32::MIN, f32::max);
            let mut sum = 0f32;
            for o in row.iter_mut() {
                *o = (*o - most).exp();
                sum += *o;
            }
            row.iter_mut().for_each(|o| *o /= sum);
        }
        out
    }

    /// Learns from `lines` in `steps` steps of `batch` lines (Adam, rate `lr`), held to what it was by `keep`.
    pub fn learn(&self, lines: &[Line], steps: usize, batch: usize, lr: f32, keep: f32) -> Top {
        let mut now = self.clone();
        let n = self.w.len() + self.b.len();
        let (mut m, mut v) = (vec![0f32; n], vec![0f32; n]);
        let mut order: Vec<usize> = (0..lines.len()).collect();
        let mut seed = 0x2545_f491_4f6c_dd1du64;
        let (mut at, mut step) = (order.len(), 0);
        if lines.is_empty() {
            return now;
        }
        while step < steps {
            if at >= order.len() {
                for i in (1..order.len()).rev() {
                    seed ^= seed << 13;
                    seed ^= seed >> 7;
                    seed ^= seed << 17;
                    order.swap(i, (seed % (i as u64 + 1)) as usize);
                }
                at = 0;
            }
            let part = &order[at..(at + batch).min(order.len())];
            at += batch;
            step += 1;
            let mut g = vec![0f32; n];
            for &i in part {
                let l = &lines[i];
                if !l.letters.is_empty() {
                    now.gradient(l, 1.0 / (l.letters.len() * part.len()) as f32, &mut g);
                }
            }
            for (k, (a, b)) in now.w.iter().zip(&self.w).enumerate() {
                g[k] += 2.0 * keep * (a - b);
            }
            let (p, q) = (1.0 - 0.9f32.powi(step as i32), 1.0 - 0.999f32.powi(step as i32));
            let cut = self.w.len();
            for k in 0..n {
                m[k] = 0.9 * m[k] + 0.1 * g[k];
                v[k] = 0.999 * v[k] + 0.001 * g[k] * g[k];
                let d = lr * (m[k] / p) / ((v[k] / q).sqrt() + 1e-8);
                if k < cut { now.w[k] -= d } else { now.b[k - cut] -= d }
            }
        }
        now
    }

    /// Adds to `g` what one line asks of the weights and biases, times `scale`; nothing when it cannot hold its letters.
    fn gradient(&self, l: &Line, scale: f32, g: &mut [f32]) {
        let (c, f) = (self.classes, self.traits);
        let mut p = self.speak(l.seen, l.by);
        let n = p.len() / c;
        let Some(share) = shares(&p, c, l.letters) else { return };
        p.iter_mut().zip(&share).for_each(|(a, b)| *a = (*a - *b) * scale);
        let (gw, gb) = g.split_at_mut(self.w.len());
        let mut x = vec![0f32; f];
        for t in 0..n {
            for (a, b) in x.iter_mut().zip(&l.seen[t * f..(t + 1) * f]) {
                *a = (*b as f32 - 128.0) * l.by;
            }
            for k in 0..c {
                let d = p[t * c + k];
                if d.abs() < 1e-7 {
                    continue;
                }
                gb[k] += d;
                gw[k * f..(k + 1) * f].iter_mut().zip(&x).for_each(|(a, b)| *a += d * b);
            }
        }
    }
}

pub(crate) fn dot(a: &[f32], b: &[f32]) -> f32 {
    let mut s = [0f32; 16];
    let (x, y) = (a.chunks_exact(16), b.chunks_exact(16));
    let rest: f32 = x.remainder().iter().zip(y.remainder()).map(|(p, q)| p * q).sum();
    for (p, q) in x.zip(y) {
        for i in 0..16 {
            s[i] += p[i] * q[i];
        }
    }
    s.iter().sum::<f32>() + rest
}

/// How much of every place is each class's, given that the line is `letters`: the paths through its letters, each
/// weighed by its probability (forward and backward, every place's sum brought to one). None when there is no path.
fn shares(p: &[f32], c: usize, letters: &[u16]) -> Option<Vec<f32>> {
    let n = p.len() / c;
    let s = 2 * letters.len() + 1;
    let of = |i: usize| if i % 2 == 0 { 0 } else { letters[i / 2] as usize };
    let mut a = vec![0f64; n * s];
    a[0] = p[0] as f64;
    a[1] = p[of(1)] as f64;
    for t in 0..n {
        if t > 0 {
            for i in 0..s {
                let mut v = a[(t - 1) * s + i];
                if i > 0 {
                    v += a[(t - 1) * s + i - 1];
                }
                if i % 2 == 1 && i > 2 && of(i) != of(i - 2) {
                    v += a[(t - 1) * s + i - 2];
                }
                a[t * s + i] = v * p[t * c + of(i)] as f64;
            }
        }
        let sum: f64 = a[t * s..(t + 1) * s].iter().sum();
        if !(sum > 1e-300) {
            return None;
        }
        a[t * s..(t + 1) * s].iter_mut().for_each(|v| *v /= sum);
    }
    if a[n * s - 1] + a[n * s - 2] <= 0.0 {
        return None;
    }
    let mut b = vec![0f64; s];
    b[s - 1] = 1.0;
    b[s - 2] = 1.0;
    let mut out = vec![0f32; n * c];
    for t in (0..n).rev() {
        let row = &a[t * s..(t + 1) * s];
        let z: f64 = row.iter().zip(&b).map(|(x, y)| x * y).sum();
        if !(z > 0.0) {
            return None;
        }
        for i in 0..s {
            out[t * c + of(i)] += (row[i] * b[i] / z) as f32;
        }
        if t > 0 {
            let e: Vec<f64> = (0..s).map(|i| b[i] * p[t * c + of(i)] as f64).collect();
            for i in 0..s {
                let mut v = e[i];
                if i + 1 < s {
                    v += e[i + 1];
                }
                if i % 2 == 1 && i + 2 < s && of(i) != of(i + 2) {
                    v += e[i + 2];
                }
                b[i] = v;
            }
            let sum: f64 = b.iter().sum();
            if !(sum > 0.0) {
                return None;
            }
            b.iter_mut().for_each(|v| *v /= sum);
        }
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn numbers(n: usize, seed: u64) -> impl Iterator<Item = u64> {
        let mut s = seed;
        (0..n).map(move |_| {
            s ^= s << 13;
            s ^= s >> 7;
            s ^= s << 17;
            s
        })
    }

    /// Minus the logarithm of the probability of `letters`, every path counted one by one.
    fn by_every_path(p: &[f32], c: usize, letters: &[u16]) -> f64 {
        let n = p.len() / c;
        let mut sum = 0f64;
        for mut code in 0..c.pow(n as u32) {
            let mut v = 1f64;
            let mut read: Vec<u16> = Vec::new();
            let mut before = 0;
            for t in 0..n {
                let k = code % c;
                code /= c;
                v *= p[t * c + k] as f64;
                if k != 0 && k != before {
                    read.push(k as u16);
                }
                before = k;
            }
            if read == letters {
                sum += v;
            }
        }
        -sum.ln()
    }

    #[test]
    fn what_a_line_asks_for_is_the_slope_of_its_probability() {
        let (c, f, n) = (4, 5, 6);
        let mut r = numbers(4000, 99).map(|v| (v % 1000) as f32 / 1000.0);
        let top = Top { classes: c, traits: f, w: (0..c * f).map(|_| r.next().unwrap() - 0.5).collect(), b: (0..c).map(|_| r.next().unwrap() - 0.5).collect() };
        let seen: Vec<u8> = (0..n * f).map(|_| (r.next().unwrap() * 255.0) as u8).collect();
        for letters in [vec![1u16, 2], vec![3, 3], vec![2], vec![1, 2, 1]] {
            let l = Line { seen: &seen, by: 0.01, letters: &letters };
            let mut g = vec![0f32; c * f + c];
            top.gradient(&l, 1.0, &mut g);
            for k in 0..c * f + c {
                let loss = |d: f32| {
                    let mut t = top.clone();
                    if k < c * f { t.w[k] += d } else { t.b[k - c * f] += d }
                    by_every_path(&t.speak(&seen, 0.01), c, &letters)
                };
                let slope = (loss(2e-3) - loss(-2e-3)) / 4e-3;
                assert!((slope - g[k] as f64).abs() < 2e-3, "{letters:?} {k}: {slope} for {}", g[k]);
            }
        }
    }

    #[test]
    fn a_letter_seen_again_and_again_is_learned() {
        // two shapes the network takes for each other: the lines say which is which
        let (c, f) = (3, 4);
        let top = Top { classes: c, traits: f, w: vec![0.0, 0.0, 1.0, 0.0, 1.0, 0.9, 0.0, 0.0, 1.0, 1.1, 0.0, 0.0], b: vec![0.0; 3] };
        let one = [228u8, 128, 128, 148, 128, 128, 238, 128];
        let two = [228u8, 173, 128, 128, 128, 128, 238, 128];
        let lines: Vec<Line> = (0..40).map(|i| if i % 2 == 0 { Line { seen: &one, by: 0.04, letters: &[2] } } else { Line { seen: &two, by: 0.04, letters: &[1] } }).collect();
        let now = top.learn(&lines, 120, 16, 0.03, 0.0);
        let (p, q) = (now.speak(&one, 0.04), now.speak(&two, 0.04));
        assert!(p[2] > p[1] && q[1] > q[2], "{p:?} {q:?}");
        assert!(top.learn(&[], 5, 4, 0.1, 0.0).w == top.w);
    }

    #[test]
    fn a_line_too_short_for_its_letters_teaches_nothing() {
        let top = Top { classes: 3, traits: 1, w: vec![0.0; 3], b: vec![0.0; 3] };
        let mut g = vec![0f32; 6];
        top.gradient(&Line { seen: &[1, 1], by: 1.0, letters: &[1, 1] }, 1.0, &mut g);
        assert!(g.iter().all(|v| *v == 0.0));
    }
}
