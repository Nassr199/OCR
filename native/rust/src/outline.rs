//! The letters' outline, one row at a time: ClassicViews.outlineOf, exactly.
//!
//! A pixel is dark when its luminance is ≤ `outline`, or when it is ≤ `cap` and, across, down or on a
//! diagonal, the brighter of the two pixels 1 and 2 px away on BOTH sides is ≥ its own + `valley` (a thin line
//! darker than what it parts). Coordinates outside the picture are clamped to its edge, as Kotlin's `l(x, y)`.

#[derive(Clone, Copy)]
pub struct Outline {
    pub outline: u8,
    pub valley: u8,
    pub cap: u8,
}

/// The four directions (dx, dy) of outlineOf, in its order.
const DIRS: [(isize, isize); 4] = [(1, 0), (0, 1), (1, 1), (1, -1)];

/// Kotlin's per-pixel test, with clamped coordinates (for the picture's border and any leftover pixel).
#[inline]
fn dark_at(lum: &[u8], w: usize, h: usize, x: usize, y: usize, p: Outline) -> bool {
    let v = lum[y * w + x];
    if v <= p.outline {
        return true;
    }
    if p.valley == 0 || v > p.cap {
        return false;
    }
    let need = v as u32 + p.valley as u32;
    let l = |xx: isize, yy: isize| -> u32 {
        let cx = xx.clamp(0, w as isize - 1) as usize;
        let cy = yy.clamp(0, h as isize - 1) as usize;
        lum[cy * w + cx] as u32
    };
    let (x, y) = (x as isize, y as isize);
    for (dx, dy) in DIRS {
        let a = l(x + dx, y + dy).max(l(x + 2 * dx, y + 2 * dy));
        if a < need {
            continue;
        }
        let b = l(x - dx, y - dy).max(l(x - 2 * dx, y - 2 * dy));
        if b >= need {
            return true;
        }
    }
    false
}

/// Row `y` of the outline into `out` (w bytes: 0xFF dark, 0 not).
pub fn row(lum: &[u8], w: usize, h: usize, y: usize, p: Outline, out: &mut [u8]) {
    assert!(lum.len() >= w * h && out.len() >= w && y < h);
    let mut x = 0;
    // rows and columns 2 px or more inside the picture never clamp: NEON there
    if y >= 2 && y + 2 < h && w >= 5 {
        x = 2;
        // (NEON adds the valley with saturation: exact only while cap + valley ≤ 255, as 170 + 60 is)
        #[cfg(target_arch = "aarch64")]
        if p.cap as u16 + p.valley as u16 <= 255 {
            x = neon::interior(lum, w, y, p, out);
        }
        for xi in 0..2 {
            out[xi] = if dark_at(lum, w, h, xi, y, p) { 0xFF } else { 0 };
        }
        let stop = w - 2;
        while x < stop {
            out[x] = if interior_scalar(lum, w, x, y, p) { 0xFF } else { 0 };
            x += 1;
        }
    }
    while x < w {
        out[x] = if dark_at(lum, w, h, x, y, p) { 0xFF } else { 0 };
        x += 1;
    }
}

/// The same test where no coordinate clamps (2 ≤ x < w − 2, 2 ≤ y < h − 2).
#[inline(always)]
fn interior_scalar(lum: &[u8], w: usize, x: usize, y: usize, p: Outline) -> bool {
    let i = y * w + x;
    let v = lum[i];
    if v <= p.outline {
        return true;
    }
    if p.valley == 0 || v > p.cap {
        return false;
    }
    let need = v as u32 + p.valley as u32;
    let at = |dx: isize, dy: isize| lum[(i as isize + dy * w as isize + dx) as usize] as u32;
    for (dx, dy) in DIRS {
        let a = at(dx, dy).max(at(2 * dx, 2 * dy));
        if a < need {
            continue;
        }
        let b = at(-dx, -dy).max(at(-2 * dx, -2 * dy));
        if b >= need {
            return true;
        }
    }
    false
}

#[cfg(target_arch = "aarch64")]
mod neon {
    use super::Outline;
    use core::arch::aarch64::*;

    /// 16 pixels of row y at a time, from x = 2 while x + 16 ≤ w − 2; returns where it stopped.
    #[inline(always)]
    pub fn interior(lum: &[u8], w: usize, y: usize, p: Outline, out: &mut [u8]) -> usize {
        let mut x = 2;
        let stop = w - 2;
        // SAFETY: 2 ≤ y < h − 2 and 2 ≤ x, x + 16 ≤ w − 2: every load lum[(y ± 0..2)·w + x ± 0..2 .. +16]
        // lies in rows y − 2 … y + 2 and columns 0 … w − 1 of the picture (lum.len() ≥ w·h, checked by row()),
        // and the store out[x..x+16] inside out (≥ w).
        unsafe {
            let base = lum.as_ptr();
            let r0 = base.add((y - 2) * w);
            let r1 = base.add((y - 1) * w);
            let r2 = base.add(y * w);
            let r3 = base.add((y + 1) * w);
            let r4 = base.add((y + 2) * w);
            let k_outline = vdupq_n_u8(p.outline);
            let k_cap = vdupq_n_u8(p.cap);
            let k_valley = vdupq_n_u8(p.valley);
            let valley_on = p.valley != 0;
            while x + 16 <= stop {
                let v = vld1q_u8(r2.add(x));
                let low = vcleq_u8(v, k_outline);
                let dark = if valley_on {
                    // where v ≤ cap the sum never saturates (cap + valley ≤ 255, see row()); elsewhere the cap
                    // test discards it
                    let need = vqaddq_u8(v, k_valley);
                    let side = |a0: uint8x16_t, a1: uint8x16_t, b0: uint8x16_t, b1: uint8x16_t| {
                        vandq_u8(vcgeq_u8(vmaxq_u8(a0, a1), need), vcgeq_u8(vmaxq_u8(b0, b1), need))
                    };
                    let across = side(vld1q_u8(r2.add(x + 1)), vld1q_u8(r2.add(x + 2)), vld1q_u8(r2.add(x - 1)), vld1q_u8(r2.add(x - 2)));
                    let down = side(vld1q_u8(r3.add(x)), vld1q_u8(r4.add(x)), vld1q_u8(r1.add(x)), vld1q_u8(r0.add(x)));
                    let diag = side(vld1q_u8(r3.add(x + 1)), vld1q_u8(r4.add(x + 2)), vld1q_u8(r1.add(x - 1)), vld1q_u8(r0.add(x - 2)));
                    let anti = side(vld1q_u8(r1.add(x + 1)), vld1q_u8(r0.add(x + 2)), vld1q_u8(r3.add(x - 1)), vld1q_u8(r4.add(x - 2)));
                    let hit = vorrq_u8(vorrq_u8(across, down), vorrq_u8(diag, anti));
                    vorrq_u8(low, vandq_u8(vcleq_u8(v, k_cap), hit))
                } else {
                    low
                };
                vst1q_u8(out.as_mut_ptr().add(x), dark);
                x += 16;
            }
        }
        x
    }
}
