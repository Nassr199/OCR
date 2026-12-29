//! A line-by-line port of the Kotlin code the engine replaces (RoiFrame.toArgb, ClassicViews.letters with
//! byColour = false, outlineOf, bandsOf), pixel-by-pixel BFS and all, written apart from the fast code and
//! sharing nothing with it: the tests compare the two on many pictures. (The app's own Kotlin is compared
//! with the library itself in CI: bench/rust.)

pub fn to_argb(y: &[u8], u: &[u8], v: &[u8], w: usize, h: usize, step: usize) -> Vec<i32> {
    let w = w as i32;
    let h = h as i32;
    let step = step as i32;
    let cw = 1.max(w / 2);
    let ch = 1.max(h / 2);
    let ow = 1.max(w / step);
    let oh = 1.max(h / step);
    let mut px = vec![0i32; (ow * oh) as usize];
    for j in 0..oh {
        let sy = j * step;
        let cy = (ch - 1).min(sy >> 1);
        let o = j * ow;
        for i in 0..ow {
            let sx = i * step;
            let cx = (cw - 1).min(sx >> 1);
            let yy = (y[(sy * w + sx) as usize] as i32 & 0xFF) - 16;
            let uu = (u[(cy * cw + cx) as usize] as i32 & 0xFF) - 128;
            let vv = (v[(cy * cw + cx) as usize] as i32 & 0xFF) - 128;
            let c = (if yy < 0 { 0 } else { yy }) * 1192;
            let mut rr = (c + 1634 * vv) >> 10;
            let mut gg = (c - 833 * vv - 400 * uu) >> 10;
            let mut bb = (c + 2066 * uu) >> 10;
            if rr < 0 { rr = 0 } else if rr > 255 { rr = 255 }
            if gg < 0 { gg = 0 } else if gg > 255 { gg = 255 }
            if bb < 0 { bb = 0 } else if bb > 255 { bb = 255 }
            px[(o + i) as usize] = (-0x1000000i32) | (rr << 16) | (gg << 8) | bb;
        }
    }
    px
}

pub fn outline_of(lum: &[u8], w: usize, h: usize, outline: i32, valley: i32, cap: i32) -> Vec<bool> {
    let n = w * h;
    let mut dark = vec![false; n];
    for i in 0..n {
        dark[i] = (lum[i] as i32) <= outline;
    }
    if valley <= 0 {
        return dark;
    }
    let (wi, hi) = (w as i32, h as i32);
    let l = |x: i32, y: i32| lum[(y.clamp(0, hi - 1) * wi + x.clamp(0, wi - 1)) as usize] as i32;
    for y in 0..hi {
        for x in 0..wi {
            let i = (y * wi + x) as usize;
            if dark[i] {
                continue;
            }
            let v = lum[i] as i32;
            if v > cap {
                continue;
            }
            let need = v + valley;
            let mut hit = false;
            for d in 0..4 {
                let dx = match d { 0 => 1, 1 => 0, 2 => 1, _ => 1 };
                let dy = match d { 0 => 0, 1 => 1, 2 => 1, _ => -1 };
                let a = l(x + dx, y + dy).max(l(x + 2 * dx, y + 2 * dy));
                if a < need {
                    continue;
                }
                let b = l(x - dx, y - dy).max(l(x - 2 * dx, y - 2 * dy));
                if b >= need {
                    hit = true;
                    break;
                }
            }
            if hit {
                dark[i] = true;
            }
        }
    }
    dark
}

pub fn bands_of(shapes: &[[i32; 4]], h: i32, band: i32) -> Vec<[i32; 2]> {
    if shapes.is_empty() {
        return vec![];
    }
    let ht = |s: &[i32; 4]| s[1] - s[0] + 1;
    let tallest_letter = shapes.iter().map(ht).max().unwrap();
    let mut spans: Vec<[i32; 2]> = vec![];
    for s in shapes {
        if ht(s) * 10 >= tallest_letter * 4 {
            spans.push([s[0], s[1]]);
        }
    }
    if band > 0 && band < h {
        for s in shapes {
            if ht(s) * 10 >= tallest_letter * 4 || ht(s) < 6.max(band / 15) {
                continue;
            }
            // every usual area it lies in wholly, away from its edges
            for a in 0..=h - band {
                let inside = |o: &[i32; 4]| o[0] > a && o[1] < a + band - 1;
                if inside(s) && shapes.iter().filter(|o| inside(o)).map(ht).max().unwrap() * 4 <= ht(s) * 10 {
                    spans.push([s[0], s[1]]);
                    break;
                }
            }
        }
    }
    let local: Vec<usize> = (0..shapes.len())
        .filter(|&k| {
            let s = &shapes[k];
            ht(s) * 10 < tallest_letter * 4
                && ht(s) >= 6
                && ht(s) * 10 >= shapes.iter().filter(|o| o[1] >= s[0] && o[0] <= s[1]).map(ht).max().unwrap() * 4
        })
        .collect();
    for &k in &local {
        let s = &shapes[k];
        let gap = ht(s) * 3 / 2;
        if local.iter().any(|&j| {
            let o = &shapes[j];
            j != k && o[1] >= s[0] && o[0] <= s[1] && o[2] <= s[3] + gap && o[3] >= s[2] - gap
        }) {
            spans.push([s[0], s[1]]);
        }
    }
    spans.sort_by_key(|s| s[0]);
    let mut bands: Vec<[i32; 2]> = vec![];
    for sp in spans {
        if let Some(last) = bands.last_mut() {
            if sp[0] <= last[1] + 2 {
                last[1] = last[1].max(sp[1]);
                continue;
            }
        }
        bands.push(sp);
    }
    bands
}

struct Patch {
    start: usize,
    size: usize,
    top: i32,
    bottom: i32,
    left: i32,
    right: i32,
}

/// ClassicViews.engineLetters(argb, w, h, side): the mask, or None.
pub fn engine_letters(argb: &[i32], w: usize, h: usize, side: usize) -> Option<Vec<i32>> {
    let (outline, speck, valley, cap, fill, min_ink) = (90i32, 8usize, 60i32, 170i32, 110i64, 60usize);
    let n = w * h;
    if w < 16 || h < 16 || argb.len() < n {
        return None;
    }
    let mut lum = vec![0u8; n];
    for i in 0..n {
        let c = argb[i];
        lum[i] = ((299 * ((c >> 16) & 255) + 587 * ((c >> 8) & 255) + 114 * (c & 255)) / 1000) as u8;
    }
    let l = |i: usize| lum[i] as i64;
    let dark = outline_of(&lum, w, h, outline, valley, cap);
    let (wi, hi) = (w as i32, h as i32);
    let band = if side == 0 { hi } else { hi.min(side as i32 * 31 / 100) };
    let tallest = if side > 0 { band * 45 / 100 } else if wi >= 3 * hi { hi * 45 / 100 } else { hi / 8 };
    let largest = (tallest * tallest * 4) as usize;
    let mut seen = vec![false; n];
    let mut queue: Vec<usize> = Vec::with_capacity(4096);
    let mut pix: Vec<usize> = vec![];
    let mut patches: Vec<Patch> = vec![];
    for s0 in 0..n {
        if seen[s0] || dark[s0] {
            continue;
        }
        queue.clear();
        let mut qh = 0;
        queue.push(s0);
        seen[s0] = true;
        let (mut edge, mut top, mut bottom, mut left, mut right, mut sum) = (false, hi, -1, wi, -1, 0i64);
        while qh < queue.len() {
            let i = queue[qh];
            qh += 1;
            let x = (i % w) as i32;
            let y = (i / w) as i32;
            sum += l(i);
            if y < top { top = y }
            if y > bottom { bottom = y }
            if x < left { left = x }
            if x > right { right = x }
            if x == 0 || y == 0 || x == wi - 1 || y == hi - 1 {
                edge = true;
            }
            for d in 0..4 {
                let j: i64 = match d {
                    0 => if x > 0 { i as i64 - 1 } else { -1 },
                    1 => if x < wi - 1 { i as i64 + 1 } else { -1 },
                    2 => if y > 0 { i as i64 - w as i64 } else { -1 },
                    _ => if y < hi - 1 { i as i64 + w as i64 } else { -1 },
                };
                if j < 0 || seen[j as usize] || dark[j as usize] {
                    continue;
                }
                seen[j as usize] = true;
                queue.push(j as usize);
            }
        }
        let qt = queue.len();
        if edge || qt < speck || qt > largest || bottom - top + 1 > tallest {
            continue;
        }
        let mean = sum / qt as i64;
        if mean < fill {
            continue;
        }
        patches.push(Patch { start: pix.len(), size: qt, top, bottom, left, right });
        pix.extend_from_slice(&queue);
    }
    if patches.iter().map(|p| p.size).sum::<usize>() < min_ink {
        return None;
    }
    let bands = bands_of(&patches.iter().map(|p| [p.top, p.bottom, p.left, p.right]).collect::<Vec<_>>(), hi, band);
    let in_band = |p: &Patch, grow: f32| {
        bands.iter().any(|b| {
            let g = ((b[1] - b[0] + 1) as f32 * grow) as i32;
            p.bottom >= b[0] - g && p.top <= b[1] + g
        })
    };
    let mut ink = 0;
    let mut kept = vec![];
    for p in &patches {
        if in_band(p, 0.35) {
            ink += p.size;
            kept.push(p);
        }
    }
    if ink < min_ink {
        return None;
    }
    let mut mask = vec![-1i32; n];
    for p in kept {
        for q in p.start..p.start + p.size {
            mask[pix[q]] = 0xFF000000u32 as i32;
        }
    }
    Some(mask)
}
