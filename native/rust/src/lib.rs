//! HardSub OCR — the letters engine's per-frame stage in Rust: the picture of the subtitle area
//! (`YuvArgb.argb`, Kotlin) and its letters (`ClassicViews.engineLetters`, Kotlin), bit for bit.
//!
//! Built for arm64-v8a with hand-written NEON (every arm64 phone CPU has it: Qualcomm Oryon, Arm Cortex-X/A,
//! Samsung Exynos, MediaTek Dimensity; none of today's Oryon cores has SVE), and portable for armeabi-v7a and
//! the emulators' x86 ABIs. The app checks it against its Kotlin code while it scans and turns it off at the
//! first difference ([jni] and VideoScanner).

pub mod jni;
pub mod language;
pub mod letters;
pub mod letters_of;
pub mod net;
pub mod outline;
pub mod reader;
#[cfg(test)]
pub mod reference;
pub mod sound;
pub mod speech;
pub mod sync;
#[cfg(test)]
mod sync_tests;
pub mod yuv;

use letters::Letters;

/// One worker's state, reused frame after frame (no allocation once the buffers have grown).
#[derive(Default)]
pub struct Engine {
    lum: Vec<u8>,
    letters: Letters,
}

impl Engine {
    pub fn new() -> Self {
        Self::default()
    }

    /// The picture into `argb` (ow × oh) and true when it has letters (then [Engine::mask_into] gives them).
    /// `side`: the shorter side of the picture the area is of, in pixels of `argb`; 0: not known.
    #[allow(clippy::too_many_arguments)]
    pub fn run(&mut self, y: &[u8], u: &[u8], v: &[u8], w: usize, h: usize, step: usize, side: usize, argb: &mut [i32]) -> bool {
        let (ow, oh) = yuv::out_size(w, h, step);
        // fully written by argb_lum below before anything reads it
        self.lum.resize(ow * oh, 0);
        yuv::argb_lum(y, u, v, w, h, step, argb, &mut self.lum);
        self.letters.find(&self.lum, ow, oh, side)
    }

    pub fn mask_into(&mut self, out: &mut [i32]) -> bool {
        self.letters.mask_into(out)
    }
}

/// "hsocr_letters 1.0.0 · aarch64 NEON" — what the app writes in its log.
pub fn info() -> String {
    let simd = if cfg!(target_arch = "aarch64") {
        "aarch64 NEON"
    } else if cfg!(target_arch = "arm") {
        "armv7 (portable)"
    } else if cfg!(target_arch = "x86_64") {
        "x86_64 (portable)"
    } else if cfg!(target_arch = "x86") {
        "x86 (portable)"
    } else {
        "portable"
    };
    format!("hsocr_letters {} · {}", env!("CARGO_PKG_VERSION"), simd)
}

#[cfg(test)]
mod tests;
