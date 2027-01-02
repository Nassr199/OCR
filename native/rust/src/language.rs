//! Which letters follow which in subtitles (3.0.53): a small recurrent network over letters (tools/letters/words3.py), asked
//! how likely a line is as it is read. It writes nothing: it has a word, and a light one, where the letters drawn can be
//! read in two ways («الحلوى», «العلوى»).

use crate::letters_of::dot;
use crate::net::half;

pub struct Language {
    /// how many letters it knows, 0 among them: where a line begins and ends
    pub classes: usize,
    h: usize,
    p: usize,
    /// what each letter brings to the three gates (3 × h each)
    of: Vec<f32>,
    /// what the state so far brings to them: 3 × h rows of h, and the last gate's own bias
    on: Vec<f32>,
    last: Vec<f32>,
    /// from the state to what comes next, in two steps
    w1: Vec<f32>,
    b1: Vec<f32>,
    w2: Vec<f32>,
    b2: Vec<f32>,
}

impl Language {
    /// The app's file: "HSL1", its four sizes (letters, what stands for one, the state, the step between), then all weights in half precision.
    pub fn load(b: &[u8]) -> Option<Language> {
        if b.get(0..4)? != b"HSL1" {
            return None;
        }
        let u = |i: usize| -> Option<usize> { Some(u32::from_le_bytes(b.get(4 + 4 * i..8 + 4 * i)?.try_into().ok()?) as usize) };
        let (c, e, h, p) = (u(0)?, u(1)?, u(2)?, u(3)?);
        if [c, e, h, p].iter().any(|v| *v == 0 || *v > 4096) {
            return None;
        }
        let sizes = [c * e, 3 * h * e, 3 * h * h, 3 * h, 3 * h, p * h, p, c * p, c];
        let rest = b.get(20..)?;
        if rest.len() != 2 * sizes.iter().sum::<usize>() {
            return None;
        }
        let v: Vec<f32> = rest.chunks_exact(2).map(|q| half(u16::from_le_bytes([q[0], q[1]]))).collect();
        let mut at = 0;
        let mut take = |n: usize| {
            at += n;
            v[at - n..at].to_vec()
        };
        let [emb, wi, on, bi, bh, w1, b1, w2, b2] = sizes.map(&mut take);
        let mut of = vec![0f32; c * 3 * h];
        for k in 0..c {
            for i in 0..3 * h {
                // (the last gate's bias on the state is weighed with it, below)
                of[k * 3 * h + i] = dot(&wi[i * e..(i + 1) * e], &emb[k * e..(k + 1) * e]) + bi[i] + if i < 2 * h { bh[i] } else { 0.0 };
            }
        }
        Some(Language { classes: c, h, p, of, on, last: bh[2 * h..].to_vec(), w1, b1, w2, b2 })
    }

    /// The state after the letter `k`, from the one before it.
    fn next(&self, s: &[f32], k: usize) -> Vec<f32> {
        let h = self.h;
        let x = &self.of[k * 3 * h..(k + 1) * 3 * h];
        let on = |i: usize| dot(&self.on[i * h..(i + 1) * h], s);
        (0..h).map(|i| {
            let r = 1.0 / (1.0 + (-(x[i] + on(i))).exp());
            let z = 1.0 / (1.0 + (-(x[h + i] + on(h + i))).exp());
            let n = (x[2 * h + i] + r * (on(2 * h + i) + self.last[i])).tanh();
            (1.0 - z) * n + z * s[i]
        }).collect()
    }

    /// Natural logarithms: how likely each letter is to come next.
    fn says(&self, s: &[f32]) -> Vec<f32> {
        let y: Vec<f32> = (0..self.p).map(|i| (dot(&self.w1[i * self.h..(i + 1) * self.h], s) + self.b1[i]).max(0.0)).collect();
        let mut o: Vec<f32> = (0..self.classes).map(|i| dot(&self.w2[i * self.p..(i + 1) * self.p], &y) + self.b2[i]).collect();
        let most = o.iter().cloned().fold(f32::MIN, f32::max);
        let sum = most + o.iter().map(|v| (v - most).exp()).sum::<f32>().ln();
        o.iter_mut().for_each(|v| *v -= sum);
        o
    }

    /// How likely each of the `lines` is, from its beginning to its end (natural logarithm). What two of them share at their
    /// beginning is looked at once.
    pub fn likely(&self, lines: &[Vec<u8>]) -> Vec<f32> {
        let mut order: Vec<usize> = (0..lines.len()).collect();
        order.sort_by(|a, b| lines[*a].cmp(&lines[*b]));
        let mut out = vec![f32::MIN; lines.len()];
        // after each letter of the line before: the state, what it says of the next letter, the sum so far
        let first = self.next(&vec![0f32; self.h], 0);
        let says = self.says(&first);
        let mut way: Vec<(Vec<f32>, Vec<f32>, f32)> = vec![(first, says, 0.0)];
        let mut before: &[u8] = &[];
        for i in order {
            let l = &lines[i][..];
            if l.iter().any(|k| *k as usize >= self.classes) {
                continue;
            }
            let same = l.iter().zip(before).take_while(|(a, b)| a == b).count();
            way.truncate(same + 1);
            for k in &l[same..] {
                let (s, p, sum) = &way[way.len() - 1];
                let sum = sum + p[*k as usize];
                let s = self.next(s, *k as usize);
                let p = self.says(&s);
                way.push((s, p, sum));
            }
            let (_, p, sum) = &way[way.len() - 1];
            out[i] = sum + p[0];
            before = l;
        }
        out
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn small() -> Vec<u8> {
        let (c, e, h, p) = (5usize, 3usize, 7usize, 4usize);
        let mut b = b"HSL1".to_vec();
        for v in [c, e, h, p] {
            b.extend_from_slice(&(v as u32).to_le_bytes());
        }
        let n = c * e + 3 * h * e + 3 * h * h + 6 * h + p * h + p + c * p + c;
        let mut s = 0x9e37_79b9u32;
        for _ in 0..n {
            s ^= s << 13;
            s ^= s >> 17;
            s ^= s << 5;
            // halves between one and two, half of them below nothing
            b.extend_from_slice(&((s as u16 & 0x83ff) | 0x3800).to_le_bytes());
        }
        b
    }

    #[test]
    fn every_line_and_all_its_ends_make_one() {
        let l = Language::load(&small()).unwrap();
        // all lines of two letters, those of one and the empty one: what is left is the lines that go on
        let mut lines: Vec<Vec<u8>> = vec![vec![]];
        for a in 1..5u8 {
            lines.push(vec![a]);
            for b in 1..5u8 {
                lines.push(vec![a, b]);
            }
        }
        let p: f32 = l.likely(&lines).iter().map(|v| v.exp()).sum();
        assert!(p > 0.0 && p < 1.0, "{p}");
        // one by one, or together in any order: the same
        for (x, v) in lines.iter().zip(l.likely(&lines)) {
            assert!((l.likely(&[x.clone()])[0] - v).abs() < 1e-5, "{x:?}");
        }
        // what may follow a line's beginning, its end among it, is certain to
        let s = l.next(&vec![0.0; 7], 0);
        assert!((l.says(&s).iter().map(|v| v.exp()).sum::<f32>() - 1.0).abs() < 1e-5);
    }

    #[test]
    fn a_file_or_a_letter_that_is_none() {
        let b = small();
        assert!(Language::load(&b[..b.len() - 1]).is_none() && Language::load(b"HSL1").is_none() && Language::load(b"").is_none());
        assert_eq!(Language::load(&b).unwrap().likely(&[vec![9]]), vec![f32::MIN]);
    }
}
