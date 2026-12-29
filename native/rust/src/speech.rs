//! Where people speak in a film's sound (3.0.54): Silero VAD's 16 kHz network (MIT, Silero Team; bench/speech), written out
//! here for the phone's processor. Every 32 ms of the sound gets the probability that somebody is speaking in it.
//!
//! The sound comes piece by piece, as it is decoded, and nothing of it is kept. Pieces of 32 ms go through the first layers
//! many at a time ([BATCH]); the last one, which remembers, takes them one after another.

use crate::net::{half, taps};

pub const RATE: usize = 16_000;
/// Samples of one piece: 32 ms.
pub const PIECE: usize = 512;
const BEFORE: usize = 64;
const N: usize = 256;
const BINS: usize = N / 2 + 1;
const BATCH: usize = 32;
/// Transforms done side by side, two real ones in each.
const LANES: usize = 8;
const KEPT: usize = 128;

struct Layer {
    from: usize,
    to: usize,
    /// for every plane that comes out: by the place before, the place itself, the place after
    w: Vec<f32>,
    b: Vec<f32>,
}

pub struct Speech {
    layers: [Layer; 4],
    /// by what comes in (128 traits, then 128 remembered): what each adds to the 512 gates
    gates: Vec<f32>,
    open: Vec<f32>,
    last: Vec<f32>,
    least: f32,
    turn: Vec<(f32, f32)>,
    hann: Vec<f32>,
}

impl Speech {
    pub fn load(b: &[u8]) -> Option<Speech> {
        if b.get(0..4)? != b"HSV1" {
            return None;
        }
        let mut at = 4;
        let mut read = |n: usize| -> Option<Vec<f32>> {
            let v = b.get(at..at + 2 * n)?;
            at += 2 * n;
            Some(v.chunks_exact(2).map(|q| half(u16::from_le_bytes([q[0], q[1]]))).collect())
        };
        let mut layer = |from: usize, to: usize| -> Option<Layer> { Some(Layer { from, to, w: read(3 * from * to)?, b: read(to)? }) };
        let layers = [layer(BINS, 128)?, layer(128, 64)?, layer(64, 64)?, layer(64, 128)?];
        let by_gate = read(4 * KEPT * 2 * KEPT)?;
        let mut gates = vec![0f32; by_gate.len()];
        for g in 0..4 * KEPT {
            for i in 0..2 * KEPT {
                gates[i * 4 * KEPT + g] = by_gate[g * 2 * KEPT + i];
            }
        }
        let open = read(4 * KEPT)?;
        let last = read(KEPT)?;
        let least = read(1)?[0];
        let turn = (0..N / 2).map(|k| { let a = -std::f64::consts::TAU * k as f64 / N as f64; (a.cos() as f32, a.sin() as f32) }).collect();
        let hann = (0..N).map(|k| (0.5 - 0.5 * (std::f64::consts::TAU * k as f64 / N as f64).cos()) as f32).collect();
        Some(Speech { layers, gates, open, last, least, turn, hann })
    }
}

/// One listening: what was heard last, and what the network remembers.
pub struct Ear {
    /// the last samples of the piece before, then what has not made a whole batch yet
    held: Vec<f32>,
    h: [f32; KEPT],
    c: [f32; KEPT],
    /// for every piece: how likely it is that somebody speaks, 0..255
    pub said: Vec<u8>,
}

impl Default for Ear {
    fn default() -> Self {
        Ear { held: vec![0.0; BEFORE], h: [0.0; KEPT], c: [0.0; KEPT], said: Vec::new() }
    }
}

impl Ear {
    pub fn hear(&mut self, net: &Speech, sound: &[f32]) {
        let mut sound = sound;
        while !sound.is_empty() {
            let room = BEFORE + BATCH * PIECE - self.held.len();
            let k = room.min(sound.len());
            self.held.extend_from_slice(&sound[..k]);
            sound = &sound[k..];
            if k == room {
                self.pieces(net, BATCH);
            }
        }
    }

    /// The sound has ended: what is left of it, filled up with silence.
    pub fn done(&mut self, net: &Speech) {
        let left = self.held.len() - BEFORE;
        if left > 0 {
            let n = left.div_ceil(PIECE);
            self.held.resize(BEFORE + n * PIECE, 0.0);
            self.pieces(net, n);
        }
    }

    fn pieces(&mut self, net: &Speech, n: usize) {
        // four transforms of every piece: planes of a trait, for all pieces at one of the four places after another
        let mut x = vec![0f32; BINS * 4 * n];
        spectra(net, &self.held, n, &mut x);
        // 4 places, 4 again, then 2, 1, 1
        let a = layer(&net.layers[0], &x, 4, 1, n);
        let b = layer(&net.layers[1], &a, 4, 2, n);
        let c = layer(&net.layers[2], &b, 2, 2, n);
        let d = layer(&net.layers[3], &c, 1, 1, n);
        let mut traits = [0f32; 2 * KEPT];
        let mut g = [0f32; 4 * KEPT];
        for k in 0..n {
            for t in 0..KEPT {
                traits[t] = d[t * n + k];
            }
            traits[KEPT..].copy_from_slice(&self.h);
            g.copy_from_slice(&net.open);
            add(&mut g, &net.gates, &traits);
            let (i, r) = g.split_at_mut(KEPT);
            let (f, r) = r.split_at_mut(KEPT);
            let (new, o) = r.split_at_mut(KEPT);
            gate(i);
            gate(f);
            gate(o);
            bend(new);
            for t in 0..KEPT {
                self.c[t] = f[t] * self.c[t] + i[t] * new[t];
                new[t] = self.c[t];
            }
            bend(new);
            let mut s = net.least;
            for t in 0..KEPT {
                self.h[t] = o[t] * new[t];
                s += self.h[t].max(0.0) * net.last[t];
            }
            self.said.push((255.0 / (1.0 + (-s).exp())).round() as u8);
        }
        let end = self.held.len();
        self.held.copy_within(end - BEFORE.., 0);
        self.held.truncate(BEFORE);
    }
}

/// g += the rows of w, each times its trait.
fn add(g: &mut [f32], w: &[f32], x: &[f32]) {
    let n = g.len();
    for (k, x) in x.chunks_exact(8).enumerate() {
        let r: [&[f32]; 8] = core::array::from_fn(|i| &w[(k * 8 + i) * n..(k * 8 + i + 1) * n]);
        for (q, v) in g.iter_mut().enumerate() {
            let mut s = *v;
            for i in 0..8 {
                s = crate::net::mla(s, r[i][q], x[i]);
            }
            *v = s;
        }
    }
}

/// e to the x, to a few units of the last place (Cephes' polynomial), many at once.
#[inline(always)]
fn e(x: f32) -> f32 {
    let x = x.clamp(-87.0, 87.0);
    let n = (x * std::f32::consts::LOG2_E + 0.5).floor();
    let r = x - n * 0.693_359_4 + n * 2.121_944_4e-4;
    let p = ((((1.987_569_1e-4 * r + 1.398_199_9e-3) * r + 8.333_452e-3) * r + 4.166_579_6e-2) * r + 1.666_666_5e-1) * r + 0.5;
    let y = p * r * r + r + 1.0;
    y * f32::from_bits((((n as i32) + 127) << 23) as u32)
}

fn gate(v: &mut [f32]) {
    for x in v {
        *x = 1.0 / (1.0 + e(-*x));
    }
}

fn bend(v: &mut [f32]) {
    for x in v {
        let y = e(-2.0 * *x);
        *x = (1.0 - y) / (1.0 + y);
    }
}

/// A layer over [places] places of [n] pieces, each looking at the places before and after it (nothing beyond the ends), at
/// every [step]th place; what comes out is never below nothing.
fn layer(l: &Layer, x: &[f32], places: usize, step: usize, n: usize) -> Vec<f32> {
    let after = places.div_ceil(step);
    let mut out = vec![0f32; l.to * after * n];
    let nothing = vec![0f32; n];
    for q in 0..after {
        let at = q * step;
        let mut from: Vec<*const f32> = Vec::with_capacity(3 * l.from);
        for tap in 0..3 {
            for f in 0..l.from {
                let p = (at + tap).wrapping_sub(1);
                from.push(if p < places { x[(f * places + p) * n..(f * places + p + 1) * n].as_ptr() } else { nothing.as_ptr() });
            }
        }
        for t in (0..l.to).step_by(4) {
            let rows: [*mut f32; 4] = core::array::from_fn(|i| out[((t + i) * after + q) * n..((t + i) * after + q + 1) * n].as_mut_ptr());
            for (i, r) in rows.iter().enumerate() {
                // the rows are apart from one another, and from what is read
                unsafe { core::slice::from_raw_parts_mut(*r, n) }.fill(l.b[t + i]);
            }
            let per = 3 * l.from;
            unsafe { taps(&rows, &from, &l.w[t * per..(t + 4) * per], per, n) };
        }
    }
    for v in out.iter_mut() {
        *v = v.max(0.0);
    }
    out
}

/// How much of every tone each piece has, at its four places.
fn spectra(net: &Speech, held: &[f32], n: usize, out: &mut [f32]) {
    let mut piece = [0f32; BEFORE + PIECE + 64];
    let (mut re, mut im) = ([[0f32; LANES]; N], [[0f32; LANES]; N]);
    // two real transforms in each lane: place 0 and 1, or 2 and 3, of a piece
    let mut k = 0;
    while k < 2 * n {
        for lane in 0..LANES.min(2 * n - k) {
            let (p, half) = ((k + lane) / 2, (k + lane) % 2);
            piece[..BEFORE + PIECE].copy_from_slice(&held[p * PIECE..p * PIECE + BEFORE + PIECE]);
            for q in 0..64 {
                piece[BEFORE + PIECE + q] = piece[BEFORE + PIECE - 2 - q];
            }
            let a = half * 2 * (N / 2);
            for (t, w) in net.hann.iter().enumerate() {
                let to = (t as u8).reverse_bits() as usize;
                re[to][lane] = piece[a + t] * w;
                im[to][lane] = piece[a + N / 2 + t] * w;
            }
        }
        fft(&mut re, &mut im, &net.turn);
        for f in 0..BINS {
            let g = (N - f) % N;
            for lane in 0..LANES.min(2 * n - k) {
                let (p, half) = ((k + lane) / 2, (k + lane) % 2);
                let (ar, ai) = (0.5 * (re[f][lane] + re[g][lane]), 0.5 * (im[f][lane] - im[g][lane]));
                let (br, bi) = (0.5 * (im[f][lane] + im[g][lane]), 0.5 * (re[g][lane] - re[f][lane]));
                out[(f * 4 + 2 * half) * n + p] = (ar * ar + ai * ai).sqrt();
                out[(f * 4 + 2 * half + 1) * n + p] = (br * br + bi * bi).sqrt();
            }
        }
        k += LANES;
    }
}

fn fft(re: &mut [[f32; LANES]; N], im: &mut [[f32; LANES]; N], turn: &[(f32, f32)]) {
    let mut half = 1;
    while half < N {
        let step = N / 2 / half;
        for a in (0..N).step_by(2 * half) {
            for k in 0..half {
                let (c, s) = turn[k * step];
                let (p, q) = (a + k, a + k + half);
                let (r1, i1, r2, i2) = (re[p], im[p], re[q], im[q]);
                for l in 0..LANES {
                    let (r, i) = (r2[l] * c - i2[l] * s, r2[l] * s + i2[l] * c);
                    re[q][l] = r1[l] - r;
                    im[q][l] = i1[l] - i;
                    re[p][l] = r1[l] + r;
                    im[p][l] = i1[l] + i;
                }
            }
        }
        half *= 2;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_curves() {
        for k in -4000..4000 {
            let x = k as f32 * 0.004;
            let mut v = [x; 3];
            gate(&mut v);
            assert!((v[1] - 1.0 / (1.0 + (-x).exp())).abs() < 3e-7, "{x}");
            let mut v = [x; 3];
            bend(&mut v);
            assert!((v[1] - x.tanh()).abs() < 4e-7, "{x}");
        }
    }

    #[test]
    fn the_transform() {
        let turn: Vec<(f32, f32)> = (0..N / 2).map(|k| { let a = -std::f64::consts::TAU * k as f64 / N as f64; (a.cos() as f32, a.sin() as f32) }).collect();
        let x: Vec<f32> = (0..N).map(|t| ((t * t * 37 + t * 11) % 101) as f32 / 101.0 - 0.5).collect();
        let (mut re, mut im) = ([[0f32; LANES]; N], [[0f32; LANES]; N]);
        for t in 0..N {
            re[(t as u8).reverse_bits() as usize] = [x[t]; LANES];
        }
        fft(&mut re, &mut im, &turn);
        for f in (0..N).step_by(7) {
            let (mut r, mut i) = (0f64, 0f64);
            for t in 0..N {
                let a = -std::f64::consts::TAU * (f * t) as f64 / N as f64;
                r += x[t] as f64 * a.cos();
                i += x[t] as f64 * a.sin();
            }
            assert!((re[f][3] as f64 - r).abs() < 1e-4 && (im[f][5] as f64 - i).abs() < 1e-4);
        }
    }
}
