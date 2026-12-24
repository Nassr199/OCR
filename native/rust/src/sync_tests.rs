//! The sync engine against exact truths: a dialogue made up here, and what another file of the same work does to it.

use crate::sync::{sync, Answer, Line, Options, Trust};

struct Dice(u64);

impl Dice {
    fn next(&mut self) -> f64 {
        self.0 ^= self.0 << 13;
        self.0 ^= self.0 >> 7;
        self.0 ^= self.0 << 17;
        (self.0 >> 11) as f64 / (1u64 << 53) as f64
    }
    fn normal(&mut self) -> f64 {
        (-2.0 * self.next().max(1e-12).ln()).sqrt() * (std::f64::consts::TAU * self.next()).cos()
    }
}

/// One line of the work itself: when it is said, for how long, how much is said, whether it asks.
#[derive(Clone)]
struct Said {
    s: f64,
    e: f64,
    size: f64,
    ask: bool,
}

fn work(d: &mut Dice, lines: usize) -> Vec<Said> {
    let mut t = 20_000.0;
    (0..lines)
        .map(|_| {
            let size = (3.2 + 0.7 * d.normal()).clamp(1.2, 4.6);
            let long = (700.0 + size.exp() * 45.0 * (1.0 + 0.2 * d.normal())).clamp(700.0, 6500.0);
            // within a scene lines follow one another; between scenes it is quiet
            t += if d.next() < 0.08 { 5_000.0 + 25_000.0 * d.next() } else { 90.0 + 1_800.0 * d.next() * d.next() };
            let s = t;
            t += long;
            Said { s, e: t, size, ask: d.next() < 0.2 }
        })
        .collect()
}

/// What is said, in letters of a language of its own: the same length but for a translator's freedom.
fn told(d: &mut Dice, w: &Said, letters: &str) -> String {
    let set: Vec<char> = letters.chars().collect();
    let n = (w.size + 0.2 * d.normal()).exp().round().max(1.0) as usize;
    let mut out = String::new();
    for k in 0..n {
        if k > 0 && d.next() < 0.18 {
            out.push(' ');
        }
        out.push(set[(d.next() * set.len() as f64) as usize % set.len()]);
    }
    if w.ask {
        out.push(if letters.starts_with('ا') { '؟' } else { '?' });
    }
    out
}

const ARABIC: &str = "ابتجدرسعفقكلمنهوي";
const LATIN: &str = "abcdefghiklmnoprstuvw";

/// A file of the work: each line by [at], timed to [loose] ms.
fn file(d: &mut Dice, w: &[Said], letters: &str, loose: f64, at: impl Fn(f64) -> f64) -> Vec<Line> {
    w.iter()
        .map(|x| {
            let j = if d.next() < 0.6 { 0.0 } else { loose * d.normal() };
            Line { start: at(x.s + j).round() as i64, end: at(x.e + j + 0.5 * loose * d.normal()).round() as i64, text: told(d, x, letters) }
        })
        .collect()
}

fn run(r: &[Line], t: &[Line]) -> Answer {
    sync(r, t, &Options::default(), &|_| true).expect("an answer")
}

/// The share of lines that end up within [ms] of where the work has them.
fn right(a: &Answer, w: &[Said], ms: f64) -> f64 {
    a.times.iter().zip(w).filter(|(x, w)| (x.0 as f64 - w.s).abs() <= ms).count() as f64 / w.len() as f64
}

#[test]
fn one_shift() {
    let mut d = Dice(7);
    let w = work(&mut d, 420);
    let r = file(&mut d, &w, LATIN, 120.0, |x| x);
    let t = file(&mut d, &w, ARABIC, 120.0, |x| x + 73_250.0);
    let a = run(&r, &t);
    assert_eq!(a.trust, Trust::Sure);
    assert_eq!(a.parts.len(), 1, "{:?}", a.parts);
    assert!((a.parts[0].shift + 73_250.0).abs() < 12.0, "{:?}", a.parts);
    assert_eq!(a.rate, 1.0);
    let partners = a.partner.iter().enumerate().filter(|(i, p)| **p == *i as i32).count();
    assert!(partners > 400, "{partners}");
}

#[test]
fn frame_rate_and_a_scene_cut_out() {
    let mut d = Dice(11);
    let w = work(&mut d, 700);
    let r = file(&mut d, &w, LATIN, 100.0, |x| x);
    // the subtitle's copy runs at 25 frames a second, begins 9 s earlier and lacks a scene of 41 s from line 300 on
    let cut = w[300].s - 40.0;
    let k = 23.976 / 25.0;
    let kept: Vec<usize> = (0..w.len()).filter(|&i| w[i].s < cut || w[i].s > cut + 41_000.0).collect();
    let w: Vec<Said> = kept.iter().map(|&i| w[i].clone()).collect();
    let t = file(&mut d, &w, ARABIC, 100.0, |x| (x - 9_000.0 - if x > cut + 20_000.0 { 41_000.0 } else { 0.0 }) * k);
    let a = run(&r, &t);
    assert_eq!(a.trust, Trust::Sure);
    assert!((a.rate - 1.0 / k).abs() < 2e-5, "{}", a.rate);
    assert_eq!(a.parts.len(), 2, "{:?}", a.parts);
    assert!((a.parts[1].from as i64 - 300).abs() <= 1, "{:?}", a.parts);
    assert!((a.parts[0].shift - 9_000.0).abs() < 15.0 && (a.parts[1].shift - 50_000.0).abs() < 15.0, "{:?}", a.parts);
    assert!(right(&a, &w, 400.0) > 0.98);
}

#[test]
fn many_breaks_and_lines_of_its_own() {
    let mut d = Dice(5);
    let w = work(&mut d, 600);
    let r = file(&mut d, &w, LATIN, 80.0, |x| x);
    // five advert breaks in the subtitle's copy
    let breaks: Vec<f64> = (1..=5).map(|k| (w[k * 100 - 1].e + w[k * 100].s) / 2.0).collect();
    let mut t = file(&mut d, &w, ARABIC, 80.0, |x| x + breaks.iter().filter(|b| x > **b).count() as f64 * 62_400.0);
    // and a song between two scenes that the reference has nothing of
    let song = t[320].end + 200;
    let own = 12;
    let shift = 45_000;
    for x in t.iter_mut().skip(321) {
        x.start += shift;
        x.end += shift;
    }
    let mut r2 = r.clone();
    for x in r2.iter_mut().skip(321) {
        x.start += shift;
        x.end += shift;
    }
    for k in 0..own {
        t.insert(321 + k, Line { start: song + k as i64 * 3500, end: song + k as i64 * 3500 + 3100, text: told(&mut d, &w[k + 40], ARABIC) });
    }
    let a = run(&r2, &t);
    assert_eq!(a.trust, Trust::Sure);
    assert_eq!(a.parts.len(), 6, "{:?}", a.parts);
    let ok = (0..600).filter(|&i| { let q = if i < 321 { i } else { i + own }; (a.times[q].0 - r2[i].start).abs() <= 350 }).count();
    assert!(ok >= 590, "{ok}");
    let alone = (321..321 + own).filter(|&q| a.partner[q] < 0).count();
    assert!(alone >= own - 1, "{alone}");
}

#[test]
fn another_work() {
    for seed in [3, 21, 77] {
        let mut d = Dice(seed);
        let (w, v) = (work(&mut d, 500), work(&mut d, 540));
        let r = file(&mut d, &w, LATIN, 100.0, |x| x);
        let t = file(&mut d, &v, ARABIC, 100.0, |x| x);
        if let Some(a) = sync(&r, &t, &Options::default(), &|_| true) {
            assert_eq!(a.trust, Trust::Nothing, "seed {seed}: odds {} found {}", a.odds, a.found);
        }
    }
}

#[test]
fn a_styled_file_as_reference() {
    let mut d = Dice(19);
    let w = work(&mut d, 380);
    let mut r = file(&mut d, &w, LATIN, 90.0, |x| x);
    let t = file(&mut d, &w, ARABIC, 90.0, |x| x + 4_380.0);
    // an opening song, syllable by syllable, in two layers; signs written again for every frame; shapes
    for k in 0..240i64 {
        for layer in 0..2 {
            let s = 5_000 + k * 340;
            r.push(Line { start: s, end: s + 420 + layer * 30, text: format!("{{\\an8\\k34\\blur{layer}}}la") });
        }
    }
    for k in 0..900i64 {
        let s = 200_000 + k * 42;
        r.push(Line { start: s, end: s + 42, text: format!("{{\\pos({},300)}}the old station", 100 + k) });
        r.push(Line { start: s, end: s + 42, text: format!("{{\\an7\\pos(0,{k})\\p1}}m 0 0 l 1280 0 1280 720 0 720") });
    }
    let a = run(&r, &t);
    assert_eq!(a.trust, Trust::Sure);
    assert_eq!(a.parts.len(), 1, "{:?}", a.parts);
    assert!((a.parts[0].shift + 4_380.0).abs() < 12.0, "{:?}", a.parts);
}

#[test]
fn nothing_but_times() {
    let mut d = Dice(23);
    let w = work(&mut d, 420);
    // the reference is pictures: its lines are known by their times only
    let r: Vec<Line> = file(&mut d, &w, LATIN, 60.0, |x| x).into_iter().map(|x| Line { text: String::new(), ..x }).collect();
    let t = file(&mut d, &w, ARABIC, 60.0, |x| x - 12_600.0);
    let a = run(&r, &t);
    assert_eq!(a.trust, Trust::Sure);
    assert!((a.parts[0].shift - 12_600.0).abs() < 12.0, "{:?}", a.parts);
}

#[test]
fn set_on_the_partners_edges() {
    let mut d = Dice(31);
    let w = work(&mut d, 400);
    let r = file(&mut d, &w, LATIN, 0.0, |x| x);
    let t = file(&mut d, &w, ARABIC, 160.0, |x| x + 2_000.0);
    let a = run(&r, &t);
    let same = |v: &[(i64, i64)]| v.iter().zip(&r).filter(|(x, r)| x.0 == r.start && x.1 == r.end).count();
    assert!(same(&a.exact) > 380 && same(&a.times) < 330, "{} {}", same(&a.exact), same(&a.times));
    for k in 1..a.exact.len() {
        assert!(a.exact[k - 1].1 <= a.exact[k].0.max(a.times[k].0) && a.exact[k].1 > a.exact[k].0);
    }
}

#[test]
fn told_to_stop() {
    let mut d = Dice(2);
    let w = work(&mut d, 300);
    let (r, t) = (file(&mut d, &w, LATIN, 50.0, |x| x), file(&mut d, &w, ARABIC, 50.0, |x| x));
    assert!(sync(&r, &t, &Options::default(), &|p| p < 0.3).is_none());
}

#[test]
fn anything_at_all() {
    let l = |s: i64, e: i64, t: &str| Line { start: s, end: e, text: t.into() };
    let odd: Vec<Vec<Line>> = vec![
        vec![],
        vec![l(0, 0, "")],
        vec![l(5, 5, "a"); 40],
        vec![l(1000, 2000, "a"); 40],
        (0..40).map(|k| l(k * 1000, k * 1000 - 500, "x")).collect(),
        (0..40).map(|k| l(-90_000 + k * 1000, -89_500 + k * 1000, "{\\p1}m 0 0")).collect(),
        (0..60).map(|k| l((k * 7919) % 100_000, (k * 7919) % 100_000 + 900, "[♪]")).collect(),
        (0..30).map(|k| l(k * 90_000_000, k * 90_000_000 + 1000, "far? 12")).collect(),
        (0..30).map(|k| l(k * 1000, 900_000_000, "long < {\\ <i")).collect(),
        (0..12).map(|k| l(k * 2000, k * 2000 + 1500, "\u{200f}؟ ١٢ {\\an8}")).collect(),
    ];
    for r in &odd {
        for t in &odd {
            if let Some(a) = sync(r, t, &Options::default(), &|_| true) {
                assert_eq!(a.times.len(), t.len());
                assert_eq!(a.exact.len(), t.len());
                assert_eq!(a.partner.len(), t.len());
            }
        }
    }
}

/// What the detector would say of the work's sound: somebody speaks from a little after a line comes to a little before it goes,
/// now and then unheard; and some sounds that are not in the subtitle.
fn sound(d: &mut Dice, w: &[Said], until: f64) -> Vec<u8> {
    let n = (until / 32.0) as usize;
    let mut v: Vec<f64> = (0..n).map(|_| 0.02 + 0.08 * d.next()).collect();
    for x in w {
        let (a, b) = (x.s + 90.0 * d.next(), x.e - 350.0 * d.next());
        let loud = if d.next() < 0.1 { 0.3 } else { 0.95 };
        for k in (a / 32.0) as usize..((b / 32.0) as usize).min(n) {
            v[k] = loud * (0.8 + 0.2 * d.next());
        }
    }
    let mut t = 0.0;
    while t < until - 4_000.0 {
        t += 60_000.0 * d.next();
        for k in (t / 32.0) as usize..(((t + 2_500.0 * d.next()) / 32.0) as usize).min(n) {
            v[k] = v[k].max(0.7 * d.next());
        }
    }
    v.iter().map(|p| (p * 255.0) as u8).collect()
}

fn by_sound(said: &[u8], t: &[Line]) -> Answer {
    crate::sound::sync_sound(said, t, &Options::default(), &|_| true).expect("an answer")
}

#[test]
fn from_the_sound_alone() {
    let mut d = Dice(41);
    let w = work(&mut d, 700);
    let end = w.last().unwrap().e + 90_000.0;
    let said = sound(&mut d, &w, end);
    // one shift
    let t = file(&mut d, &w, ARABIC, 80.0, |x| x - 31_700.0);
    let a = by_sound(&said, &t);
    assert_eq!((a.trust, a.parts.len()), (Trust::Sure, 1), "{:?} odds {}", a.parts, a.odds);
    assert!((a.parts[0].shift - 31_700.0).abs() < 160.0, "{:?}", a.parts);
    // another frame rate, and 38 s of the film that the subtitle's copy does not have
    let cut = (w[350].e + w[351].s) / 2.0;
    let k = 25.0 / 23.976;
    let mut w2 = w.clone();
    for x in w2.iter_mut().skip(351) {
        x.s += 38_000.0;
        x.e += 38_000.0;
    }
    let said = sound(&mut d, &w2, end + 38_000.0);
    let t = file(&mut d, &w, ARABIC, 80.0, |x| x / k);
    let a = by_sound(&said, &t);
    assert!((a.rate - k).abs() < 2e-4, "{}", a.rate);
    assert_eq!(a.trust, Trust::Sure);
    let ok = a.times.iter().zip(&w2).filter(|(x, w)| (x.0 as f64 - w.s).abs() <= 500.0).count();
    assert!(ok > 670, "{ok} of 700, cut at {cut}: {:?}", a.parts);
}

#[test]
fn the_sound_of_another_film() {
    for seed in [6, 28, 90] {
        let mut d = Dice(seed);
        let (w, v) = (work(&mut d, 500), work(&mut d, 520));
        let said = sound(&mut d, &w, w.last().unwrap().e + 60_000.0);
        let t = file(&mut d, &v, ARABIC, 80.0, |x| x);
        if let Some(a) = crate::sound::sync_sound(&said, &t, &Options::default(), &|_| true) {
            assert_eq!(a.trust, Trust::Nothing, "seed {seed}: odds {} found {} of {}", a.odds, a.found, a.counted);
        }
    }
}

#[test]
fn any_sound_at_all() {
    let l = |s: i64, e: i64| Line { start: s, end: e, text: "سطر".into() };
    let odd: Vec<Vec<Line>> = vec![vec![], vec![l(5, 5); 9], (0..40).map(|k| l(k * 3000 - 50_000, k * 3000 - 48_000)).collect(), (0..40).map(|k| l(k * 100, k * 100 + 9_000_000)).collect(), (0..9).map(|k| l(k * 80_000_000, k * 80_000_000 + 1000)).collect()];
    for said in [vec![], vec![0u8; 400], vec![255u8; 5000], (0..9000).map(|k| (k * 37 % 256) as u8).collect::<Vec<u8>>()] {
        for t in &odd {
            if let Some(a) = crate::sound::sync_sound(&said, t, &Options::default(), &|_| true) {
                assert_eq!((a.times.len(), a.partner.len(), a.exact.len()), (t.len(), t.len(), t.len()));
            }
        }
    }
}
