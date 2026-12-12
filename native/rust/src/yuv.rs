//! The picture of one frame: BT.601 limited range → ARGB, every `step` pixels, exactly as the app's
//! `YuvArgb.argb` (RoiFrame.toArgb), and at the same time the luminance `letters()` takes of it:
//! (299 r + 587 g + 114 b) / 1000.
//!
//! Planes as RoiFrame keeps them: luma w × h, chroma max(1, w/2) × max(1, h/2), nearest chroma sample
//! (x/2, y/2) clamped to the plane.

/// Kotlin's per-pixel code, integer for integer.
#[inline(always)]
pub fn pixel(y: u8, u: u8, v: u8) -> (u8, u8, u8) {
    let yy = y as i32 - 16;
    let uu = u as i32 - 128;
    let vv = v as i32 - 128;
    let c = (if yy < 0 { 0 } else { yy }) * 1192;
    let r = (c + 1634 * vv) >> 10;
    let g = (c - 833 * vv - 400 * uu) >> 10;
    let b = (c + 2066 * uu) >> 10;
    (r.clamp(0, 255) as u8, g.clamp(0, 255) as u8, b.clamp(0, 255) as u8)
}

#[inline(always)]
pub fn argb_of(r: u8, g: u8, b: u8) -> i32 {
    (0xFF00_0000u32 | (r as u32) << 16 | (g as u32) << 8 | b as u32) as i32
}

/// `letters()`'s luminance of an ARGB pixel.
#[inline(always)]
pub fn lum_of(r: u8, g: u8, b: u8) -> u8 {
    ((299 * r as u32 + 587 * g as u32 + 114 * b as u32) / 1000) as u8
}

/// Output size for a w × h area sampled every `step` pixels.
#[inline]
pub fn out_size(w: usize, h: usize, step: usize) -> (usize, usize) {
    ((w / step).max(1), (h / step).max(1))
}

/// Writes the picture (`argb`, ow × oh) and its luminance (`lum`, ow × oh).
/// The caller checks the sizes (y ≥ w·h, u and v ≥ cw·ch, argb and lum = ow·oh).
pub fn argb_lum(y: &[u8], u: &[u8], v: &[u8], w: usize, h: usize, step: usize, argb: &mut [i32], lum: &mut [u8]) {
    let cw = (w / 2).max(1);
    let ch = (h / 2).max(1);
    let (ow, oh) = out_size(w, h, step);
    assert!(step >= 1 && y.len() >= w * h && u.len() >= cw * ch && v.len() >= cw * ch);
    assert!(argb.len() == ow * oh && lum.len() == ow * oh);
    for j in 0..oh {
        let sy = j * step;
        let cy = (ch - 1).min(sy >> 1);
        let yrow = &y[sy * w..sy * w + w];
        let urow = &u[cy * cw..cy * cw + cw];
        let vrow = &v[cy * cw..cy * cw + cw];
        let arow = &mut argb[j * ow..j * ow + ow];
        let lrow = &mut lum[j * ow..j * ow + ow];
        #[allow(unused_mut)]
        let mut from = 0;
        #[cfg(target_arch = "aarch64")]
        {
            from = neon::row(step, yrow, urow, vrow, arow, lrow);
        }
        if step == 1 && from % 2 == 0 {
            // two pixels per chroma sample: its terms once for both (the same integers)
            let pairs = ow.min(2 * cw) / 2;
            for k in from / 2..pairs {
                let uu = urow[k] as i32 - 128;
                let vv = vrow[k] as i32 - 128;
                let (cr, cg, cb) = (1634 * vv, -833 * vv - 400 * uu, 2066 * uu);
                for i in 2 * k..2 * k + 2 {
                    let yy = yrow[i] as i32 - 16;
                    let c = (if yy < 0 { 0 } else { yy }) * 1192;
                    let r = ((c + cr) >> 10).clamp(0, 255) as u8;
                    let g = ((c + cg) >> 10).clamp(0, 255) as u8;
                    let b = ((c + cb) >> 10).clamp(0, 255) as u8;
                    arow[i] = argb_of(r, g, b);
                    lrow[i] = lum_of(r, g, b);
                }
            }
            from = from.max(2 * pairs);
        }
        for i in from..ow {
            let sx = i * step;
            let cx = (cw - 1).min(sx >> 1);
            let (r, g, b) = pixel(yrow[sx], urow[cx], vrow[cx]);
            arow[i] = argb_of(r, g, b);
            lrow[i] = lum_of(r, g, b);
        }
    }
}

/// arm64 (every arm64 CPU has NEON: Oryon, Cortex-X/A, Exynos, Dimensity…): 16 pixels at a time, the same
/// integers — widening multiplies in 32 bits, an arithmetic shift, saturating narrowing for the clamp.
#[cfg(target_arch = "aarch64")]
mod neon {
    use core::arch::aarch64::*;

    /// One output row; returns how many pixels it wrote (the rest is left to the scalar code).
    #[inline(always)]
    pub fn row(step: usize, y: &[u8], u: &[u8], v: &[u8], argb: &mut [i32], lum: &mut [u8]) -> usize {
        let ow = argb.len();
        let cw = u.len();
        let mut i = 0;
        // SAFETY: every load and store below is inside the slices: the loop bounds are checked against
        // their lengths just above each loop (step 1: y[i..i+16], u/v[i/2..i/2+8], i + 16 ≤ 2·cw ≤ y.len();
        // step 2: y[2i..2i+32], u/v[i..i+16], i + 16 ≤ ow = w/2 ≤ cw).
        unsafe {
            if step == 1 {
                let end = ow.min(2 * cw).min(y.len());
                while i + 16 <= end {
                    let yv = vld1q_u8(y.as_ptr().add(i));
                    let u8v = vld1_u8(u.as_ptr().add(i / 2));
                    let v8v = vld1_u8(v.as_ptr().add(i / 2));
                    let uq = vcombine_u8(u8v, u8v);
                    let vq = vcombine_u8(v8v, v8v);
                    convert16(yv, vzip1q_u8(uq, uq), vzip1q_u8(vq, vq), argb.as_mut_ptr().add(i), lum.as_mut_ptr().add(i));
                    i += 16;
                }
            } else if step == 2 {
                let end = ow.min(cw).min(y.len() / 2);
                while i + 16 <= end {
                    let yv = vld2q_u8(y.as_ptr().add(2 * i)).0;
                    let uv = vld1q_u8(u.as_ptr().add(i));
                    let vv = vld1q_u8(v.as_ptr().add(i));
                    convert16(yv, uv, vv, argb.as_mut_ptr().add(i), lum.as_mut_ptr().add(i));
                    i += 16;
                }
            }
        }
        i
    }

    #[inline(always)]
    unsafe fn convert16(y: uint8x16_t, u: uint8x16_t, v: uint8x16_t, argb: *mut i32, lum: *mut u8) {
        // max(y − 16, 0) in one saturating subtract
        let ys = vqsubq_u8(y, vdupq_n_u8(16));
        let k128 = vdupq_n_u8(128);
        let ul = vreinterpretq_s16_u16(vsubl_u8(vget_low_u8(u), vget_low_u8(k128)));
        let uh = vreinterpretq_s16_u16(vsubl_high_u8(u, k128));
        let vl = vreinterpretq_s16_u16(vsubl_u8(vget_low_u8(v), vget_low_u8(k128)));
        let vh = vreinterpretq_s16_u16(vsubl_high_u8(v, k128));
        let yl = vreinterpretq_s16_u16(vmovl_u8(vget_low_u8(ys)));
        let yh = vreinterpretq_s16_u16(vmovl_high_u8(ys));
        let (r0, g0, b0) = rgb8(yl, ul, vl);
        let (r1, g1, b1) = rgb8(yh, uh, vh);
        let r = vcombine_u8(r0, r1);
        let g = vcombine_u8(g0, g1);
        let b = vcombine_u8(b0, b1);
        // ARGB ints, little endian: B, G, R, A in memory
        vst4q_u8(argb as *mut u8, uint8x16x4_t(b, g, r, vdupq_n_u8(255)));
        vst1q_u8(lum, vcombine_u8(lum8(r0, g0, b0), lum8(r1, g1, b1)));
    }

    #[inline(always)]
    unsafe fn chan(c: int32x4_t) -> uint16x4_t {
        // >> 10 (arithmetic, as Kotlin's shr), then clamp to 0…255 by the two saturating narrowings
        vqmovun_s32(vshrq_n_s32::<10>(c))
    }

    #[inline(always)]
    unsafe fn rgb4(y: int16x4_t, u: int16x4_t, v: int16x4_t) -> (uint16x4_t, uint16x4_t, uint16x4_t) {
        let c = vmull_n_s16(y, 1192);
        let r = vmlal_n_s16(c, v, 1634);
        let g = vmlsl_n_s16(vmlsl_n_s16(c, v, 833), u, 400);
        let b = vmlal_n_s16(c, u, 2066);
        (chan(r), chan(g), chan(b))
    }

    #[inline(always)]
    unsafe fn rgb8(y: int16x8_t, u: int16x8_t, v: int16x8_t) -> (uint8x8_t, uint8x8_t, uint8x8_t) {
        let (r0, g0, b0) = rgb4(vget_low_s16(y), vget_low_s16(u), vget_low_s16(v));
        let (r1, g1, b1) = rgb4(vget_high_s16(y), vget_high_s16(u), vget_high_s16(v));
        (vqmovn_u16(vcombine_u16(r0, r1)), vqmovn_u16(vcombine_u16(g0, g1)), vqmovn_u16(vcombine_u16(b0, b1)))
    }

    /// (299 r + 587 g + 114 b) / 1000: the sum (≤ 255 000) times ⌈2³¹/1000⌉ = 2 147 484, high half doubled
    /// (vqdmulh: ⌊2·s·M / 2³²⌋ = ⌊s·M / 2³¹⌋) — exact for every sum up to 255 000 (checked in the tests).
    #[inline(always)]
    unsafe fn lum8(r: uint8x8_t, g: uint8x8_t, b: uint8x8_t) -> uint8x8_t {
        let r16 = vmovl_u8(r);
        let g16 = vmovl_u8(g);
        let b16 = vmovl_u8(b);
        let lo = vmlal_n_u16(vmlal_n_u16(vmull_n_u16(vget_low_u16(r16), 299), vget_low_u16(g16), 587), vget_low_u16(b16), 114);
        let hi = vmlal_n_u16(vmlal_n_u16(vmull_n_u16(vget_high_u16(r16), 299), vget_high_u16(g16), 587), vget_high_u16(b16), 114);
        let qlo = vreinterpretq_u32_s32(vqdmulhq_n_s32(vreinterpretq_s32_u32(lo), super::DIV1000_M));
        let qhi = vreinterpretq_u32_s32(vqdmulhq_n_s32(vreinterpretq_s32_u32(hi), super::DIV1000_M));
        vmovn_u16(vcombine_u16(vmovn_u32(qlo), vmovn_u32(qhi)))
    }
}

/// ⌈2³¹ / 1000⌉: see `neon::lum8`.
#[allow(dead_code)]
pub const DIV1000_M: i32 = 2_147_484;

#[cfg(test)]
mod tests {
    use super::*;

    /// The NEON division by 1000, emulated: ⌊2·s·M / 2³²⌋ must be s / 1000 for every possible sum.
    #[test]
    fn division_by_1000_is_exact() {
        for s in 0..=255_000i64 {
            let q = (2 * s * DIV1000_M as i64) >> 32;
            assert_eq!(q, s / 1000, "s = {s}");
        }
    }
}
