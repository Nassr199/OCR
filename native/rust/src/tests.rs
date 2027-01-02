//! The fast engine against the line-by-line port of the Kotlin code (reference.rs), on pictures made to
//! hold letters (light shapes in dark outlines, on lines, of every size the engine keeps or leaves out),
//! thin grey lines (the outline's "valley"), noise, flat areas, every extreme of the planes, odd sizes,
//! steps 1, 2 and 3 — one engine reused across all of them, as a worker reuses its own.

use crate::{reference, yuv, Engine};

struct Rng(u64);
impl Rng {
    fn next(&mut self) -> u64 {
        // xorshift64*
        self.0 ^= self.0 >> 12;
        self.0 ^= self.0 << 25;
        self.0 ^= self.0 >> 27;
        self.0.wrapping_mul(0x2545_F491_4F6C_DD1D)
    }
    fn below(&mut self, n: u64) -> u64 {
        self.next() % n.max(1)
    }
    fn range(&mut self, a: i64, b: i64) -> i64 {
        a + self.below((b - a + 1) as u64) as i64
    }
}

struct Planes {
    y: Vec<u8>,
    u: Vec<u8>,
    v: Vec<u8>,
    w: usize,
    h: usize,
}

fn planes(w: usize, h: usize) -> Planes {
    let (cw, ch) = ((w / 2).max(1), (h / 2).max(1));
    Planes { y: vec![0; w * h], u: vec![128; cw * ch], v: vec![128; cw * ch], w, h }
}

fn fill_rect(p: &mut Planes, x0: i64, y0: i64, x1: i64, y1: i64, val: u8) {
    for y in y0.max(0)..=y1.min(p.h as i64 - 1) {
        for x in x0.max(0)..=x1.min(p.w as i64 - 1) {
            p.y[y as usize * p.w + x as usize] = val;
        }
    }
}

/// A subtitle-like picture: a scene (gradient, noise or blocks), one or two lines of "letters" — light shapes
/// with a dark (sometimes grey, 1 px) outline, some touching, dots above and below — and distractors.
fn subtitle_frame(r: &mut Rng, w: usize, h: usize) -> Planes {
    let mut p = planes(w, h);
    let kind = r.below(4);
    for y in 0..h {
        for x in 0..w {
            p.y[y * w + x] = match kind {
                0 => (40 + (x * 160 / w.max(1)) as u64 + r.below(20)) as u8,
                1 => r.below(256) as u8,
                2 => if (x / 7 + y / 5) % 2 == 0 { 200 } else { 60 },
                _ => (r.below(60) + 120) as u8,
            };
        }
    }
    for c in p.u.iter_mut().chain(p.v.iter_mut()) {
        *c = (128i64 + r.range(-40, 40)) as u8;
    }
    let lines = 1 + r.below(2) as usize;
    let line_h = (h / 4).max(6) as i64;
    for l in 0..lines {
        let base = (h as i64 / 3) + l as i64 * (line_h + 4);
        let mut x = r.range(2, 20);
        while x < w as i64 - 8 {
            let lw = r.range(3, 14);
            let tall = if r.below(3) == 0 { line_h } else { r.range(line_h / 3, line_h) };
            let top = base + line_h - tall;
            let thick = r.range(1, 2);
            let ring = if r.below(4) == 0 { r.range(95, 150) as u8 } else { r.range(0, 70) as u8 };
            fill_rect(&mut p, x - thick, top - thick, x + lw + thick, base + line_h + thick, ring);
            fill_rect(&mut p, x, top, x + lw, base + line_h, r.range(150, 255) as u8);
            if r.below(3) == 0 {
                // a dot above or below
                let dy = if r.below(2) == 0 { top - 5 } else { base + line_h + 4 };
                fill_rect(&mut p, x + 1 - 1, dy - 1, x + 3 + 1, dy + 2 + 1, 10);
                fill_rect(&mut p, x + 1, dy, x + 3, dy + 2, 230);
            }
            x += lw + thick * 2 + r.range(0, 4);
        }
    }
    // thin grey lines between lighter areas (the valley rule)
    for _ in 0..r.below(6) {
        let yy = r.range(0, h as i64 - 1);
        fill_rect(&mut p, 0, yy, w as i64 - 1, yy, r.range(80, 175) as u8);
    }
    for _ in 0..r.below(6) {
        let xx = r.range(0, w as i64 - 1);
        fill_rect(&mut p, xx, 0, xx, h as i64 - 1, r.range(80, 175) as u8);
    }
    // a few dark-ringed blobs anywhere, of any size (some on the edge, some too large or too dark)
    for _ in 0..r.below(8) {
        let (x0, y0) = (r.range(-5, w as i64), r.range(-5, h as i64));
        let (bw, bh) = (r.range(1, 40), r.range(1, h as i64));
        fill_rect(&mut p, x0 - 1, y0 - 1, x0 + bw + 1, y0 + bh + 1, 30);
        fill_rect(&mut p, x0, y0, x0 + bw, y0 + bh, r.range(60, 255) as u8);
    }
    p
}

fn random_frame(r: &mut Rng, w: usize, h: usize) -> Planes {
    let mut p = planes(w, h);
    let mode = r.below(5);
    for b in p.y.iter_mut() {
        *b = match mode {
            0 => r.below(256) as u8,
            1 => if r.below(2) == 0 { 0 } else { 255 },
            2 => [0u8, 15, 16, 17, 89, 90, 91, 169, 170, 171, 235, 255][r.below(12) as usize],
            3 => (r.below(40) + 100) as u8,
            _ => 255,
        };
    }
    for c in p.u.iter_mut().chain(p.v.iter_mut()) {
        *c = match mode {
            1 | 2 => if r.below(2) == 0 { 0 } else { 255 },
            _ => r.below(256) as u8,
        };
    }
    p
}

/// The same as Kotlin's, whatever the picture the area is of: not known, just higher than the area, or hardly higher (the area is
/// then several times a subtitle's usual one). Whether it has letters by the first.
fn check(e: &mut Engine, p: &Planes, step: usize) -> bool {
    let (_, oh) = yuv::out_size(p.w, p.h, step);
    let first = check_in(e, p, step, 0);
    for side in [oh, oh * 5 / 4, oh * 2, oh * 4] {
        check_in(e, p, step, side);
    }
    first
}

fn check_in(e: &mut Engine, p: &Planes, step: usize, side: usize) -> bool {
    let (ow, oh) = yuv::out_size(p.w, p.h, step);
    let want_argb = reference::to_argb(&p.y, &p.u, &p.v, p.w, p.h, step);
    let want = reference::engine_letters(&want_argb, ow, oh, side);
    // the output arrays hold garbage first: the engine must write every value
    let mut argb = vec![0x5A5A_5A5Ai32; ow * oh];
    let found = e.run(&p.y, &p.u, &p.v, p.w, p.h, step, side, &mut argb);
    assert!(argb == want_argb, "picture differs: {}x{} step {}", p.w, p.h, step);
    assert_eq!(found, want.is_some(), "letters or not differ: {}x{} step {} side {side}", p.w, p.h, step);
    if let Some(want) = want {
        let mut mask = vec![0x1234_5678i32; ow * oh];
        assert!(e.mask_into(&mut mask));
        assert!(mask == want, "letters differ: {}x{} step {} side {side}", p.w, p.h, step);
        // given once
        assert!(!e.mask_into(&mut mask));
        true
    } else {
        let mut mask = vec![0; ow * oh];
        assert!(!e.mask_into(&mut mask));
        false
    }
}

#[test]
fn pictures_match_kotlin_on_every_kind_of_plane() {
    let mut r = Rng(0x9E37_79B9_7F4A_7C15);
    let mut e = Engine::new();
    for k in 0..600 {
        let w = r.range(1, 140) as usize;
        let h = r.range(1, 60) as usize;
        let p = random_frame(&mut r, w, h);
        for step in 1..=3 {
            check(&mut e, &p, step);
        }
        if k % 50 == 0 {
            // a long row: the vector loops' tails
            let p = random_frame(&mut r, 97 + k % 33, 17);
            check(&mut e, &p, 1);
        }
    }
}

#[test]
fn letters_match_kotlin_and_are_found() {
    let mut r = Rng(0xD1B5_4A32_D192_ED03);
    let mut e = Engine::new();
    let mut with_letters = 0;
    let total = 700;
    for _ in 0..total {
        let w = r.range(16, 420) as usize;
        let h = r.range(16, 120) as usize;
        let p = subtitle_frame(&mut r, w, h);
        if check(&mut e, &p, 1) {
            with_letters += 1;
        }
        if r.below(4) == 0 {
            check(&mut e, &p, 2);
        }
    }
    // the pictures must exercise the letters themselves, not only "none"
    assert!(with_letters * 4 >= total, "only {with_letters} of {total} pictures had letters");
}

#[test]
fn a_large_subtitle_area() {
    let mut r = Rng(42);
    let mut e = Engine::new();
    for _ in 0..6 {
        let p = subtitle_frame(&mut r, 1280, 216);
        check(&mut e, &p, 1);
        check(&mut e, &p, 2);
    }
}

/// 3.0.61: a word of a subtitle is seen the same in an area of any height: what stands higher up on the picture, larger than its
/// letters, does not hide it, nor does the area's own shape.
#[test]
fn a_word_is_seen_in_an_area_of_any_height() {
    let (w, side) = (720usize, 400usize);
    let mut e = Engine::new();
    // a short word with its dots, as «نعم...», near the picture's end, and over it shapes three times its height
    let draw = |h: usize, wide: usize| {
        let mut p = planes(wide, h);
        p.y.fill(60);
        let mut letter = |x0: i64, y0: i64, x1: i64, y1: i64| {
            fill_rect(&mut p, x0 - 2, y0 - 2, x1 + 2, y1 + 2, 20);
            fill_rect(&mut p, x0, y0, x1, y1, 230);
        };
        let (foot, mid) = (h as i64 - 20, wide as i64 / 2);
        letter(mid - 20, foot - 18, mid + 20, foot);
        for k in 0..3 {
            letter(mid - 34 - 6 * k, foot - 2, mid - 31 - 6 * k, foot);
        }
        for k in 0..4 {
            letter(40 + 60 * k, h as i64 - 190, 60 + 60 * k, h as i64 - 138);
        }
        p
    };
    for (h, wide) in [(120, w), (200, w), (260, w), (400, w), (120, 300), (200, 300)] {
        let p = draw(h, wide);
        let mut argb = vec![0i32; wide * h];
        assert!(e.run(&p.y, &p.u, &p.v, wide, h, 1, side, &mut argb), "nothing seen in {wide}x{h}");
        let mut mask = vec![0i32; wide * h];
        assert!(e.mask_into(&mut mask));
        assert!(mask[(h - 25) * wide + wide / 2] != -1, "the word is not seen in {wide}x{h}");
        assert!(check_in(&mut e, &p, 1, side));
    }
}

#[test]
fn nothing_of_a_frame_reaches_the_next() {
    // a frame with letters, then frames of other sizes and contents, then the same frame again: each result
    // must be the reference's, whatever came before on this engine
    let mut r = Rng(7);
    let mut e = Engine::new();
    let a = subtitle_frame(&mut r, 300, 80);
    let first = check(&mut e, &a, 1);
    for _ in 0..40 {
        let (w, h) = (r.range(16, 330) as usize, r.range(16, 90) as usize);
        let p = if r.below(2) == 0 { subtitle_frame(&mut r, w, h) } else { random_frame(&mut r, w, h) };
        check(&mut e, &p, 1);
    }
    assert_eq!(check(&mut e, &a, 1), first);
}

#[test]
fn outline_rows_match_kotlin() {
    let mut r = Rng(99);
    for _ in 0..400 {
        let (w, h) = (r.range(1, 90) as usize, r.range(1, 40) as usize);
        let lum: Vec<u8> = (0..w * h).map(|_| match r.below(3) { 0 => r.below(256) as u8, 1 => (r.below(120) + 60) as u8, _ => 200 }).collect();
        let want = reference::outline_of(&lum, w, h, 90, 60, 170);
        let mut row = vec![0x77u8; w];
        for y in 0..h {
            crate::outline::row(&lum, w, h, y, crate::letters::OUTLINE, &mut row);
            for x in 0..w {
                assert_eq!(row[x] != 0, want[y * w + x], "{w}x{h} at {x},{y}");
            }
        }
    }
}

/// Timing only (cargo test --release -- --ignored --nocapture): the fast engine and the reference port.
#[test]
#[ignore]
fn timing() {
    let mut r = Rng(5);
    let frames: Vec<Planes> = (0..40).map(|_| subtitle_frame(&mut r, 1920, 300)).collect();
    let mut e = Engine::new();
    let (ow, oh) = (1920, 300);
    let mut argb = vec![0i32; ow * oh];
    let mut mask = vec![0i32; ow * oh];
    let mut found = 0;
    let t = std::time::Instant::now();
    for _ in 0..5 {
        for p in &frames {
            if e.run(&p.y, &p.u, &p.v, p.w, p.h, 1, 0, &mut argb) {
                found += 1;
                e.mask_into(&mut mask);
            }
        }
    }
    let fast = t.elapsed().as_secs_f64() * 1000.0 / 200.0;
    let t = std::time::Instant::now();
    for p in &frames {
        let a = reference::to_argb(&p.y, &p.u, &p.v, p.w, p.h, 1);
        std::hint::black_box(reference::engine_letters(&a, ow, oh, 0));
    }
    let slow = t.elapsed().as_secs_f64() * 1000.0 / 40.0;
    println!("1920x300: engine {fast:.2} ms/frame, reference port {slow:.2} ms/frame, letters in {found}/200");
}

#[test]
#[ignore]
fn timing_stages() {
    let mut r = Rng(5);
    let frames: Vec<Planes> = (0..20).map(|_| subtitle_frame(&mut r, 1920, 300)).collect();
    let (ow, oh) = (1920, 300);
    let mut argb = vec![0i32; ow * oh];
    let mut lum = vec![0u8; ow * oh];
    let t = std::time::Instant::now();
    for p in &frames { yuv::argb_lum(&p.y, &p.u, &p.v, p.w, p.h, 1, &mut argb, &mut lum); }
    println!("argb+lum {:.2} ms", t.elapsed().as_secs_f64() * 1000.0 / 20.0);
    let mut row = vec![0u8; ow];
    let t = std::time::Instant::now();
    for p in &frames {
        yuv::argb_lum(&p.y, &p.u, &p.v, p.w, p.h, 1, &mut argb, &mut lum);
        for y in 0..oh { crate::outline::row(&lum, ow, oh, y, crate::letters::OUTLINE, &mut row); }
    }
    println!("argb+lum+outline {:.2} ms", t.elapsed().as_secs_f64() * 1000.0 / 20.0);
    let mut l = crate::letters::Letters::new();
    let t = std::time::Instant::now();
    for p in &frames {
        yuv::argb_lum(&p.y, &p.u, &p.v, p.w, p.h, 1, &mut argb, &mut lum);
        l.find(&lum, ow, oh, 0);
    }
    println!("all {:.2} ms", t.elapsed().as_secs_f64() * 1000.0 / 20.0);
}

#[test]
#[ignore]
fn run_counts() {
    let mut r = Rng(5);
    let mut l = crate::letters::Letters::new();
    let (ow, oh) = (1920, 300);
    let mut argb = vec![0i32; ow * oh];
    let mut lum = vec![0u8; ow * oh];
    for _ in 0..6 {
        let p = subtitle_frame(&mut r, 1920, 300);
        yuv::argb_lum(&p.y, &p.u, &p.v, p.w, p.h, 1, &mut argb, &mut lum);
        l.find(&lum, ow, oh, 0);
        println!("runs {}", l.run_count());
    }
}
