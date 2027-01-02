//! Puts a subtitle in step with another one of the same work that is right in time, in whatever language each of them is.
//!
//! The languages are never read. What two translations of a film share is asked instead: when lines start and how long they
//! stay, how long each line is beside the others, which lines are questions, the numbers and the names written alike. Every
//! pair of lines gets odds from these; a stretch of the subtitle is where the odds of its lines, together, are far beyond
//! what chance gives. So a cut, an advert break, a scene missing from one of the two and another frame rate are all found by
//! the same sum: the subtitle is divided where dividing it is worth more than it costs, and nowhere else.
//!
//! The ideas it stands on: one offset for every line and a price for changing it (alass, K. Kaegi's thesis, 2019), frame rates
//! tried one by one (alass, ffsubsync), a verdict that says when the answer is not to be trusted (LAPSE). The method, the odds
//! and this code are this project's own; no code of theirs is here.

use std::collections::HashMap;

/// A line of a subtitle: its times in milliseconds and its text as the file has it.
#[derive(Clone, Debug, Default)]
pub struct Line {
    pub start: i64,
    pub end: i64,
    pub text: String,
}

#[derive(Clone, Debug)]
pub struct Options {
    /// Other frame rates are tried.
    pub rates: bool,
    /// The subtitle may be divided into parts, each moved on its own.
    pub parts: bool,
    /// How far a line may move, in milliseconds (0: as far as it takes).
    pub reach: i64,
}

impl Default for Options {
    fn default() -> Self {
        Options { rates: true, parts: true, reach: 0 }
    }
}

/// Lines [from]..[to] of the subtitle (in the order of their starts) are all moved by [shift] after the rate.
#[derive(Clone, Debug)]
pub struct Part {
    pub from: usize,
    pub to: usize,
    pub shift: f64,
    /// Lines of it that count, those of them that found their line in the reference, and those of stretches the reference lacks.
    pub counted: usize,
    pub found: usize,
    pub lacking: usize,
    /// The odds that it belongs there, a natural logarithm.
    pub odds: f64,
}

/// What an answer is worth.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum Trust {
    /// The two have nothing to do with one another, as far as can be seen: nothing should be moved by it.
    #[default]
    Nothing,
    /// More than chance gives, but not enough, or for too little of the subtitle: to be looked at.
    Look,
    Sure,
}

#[derive(Clone, Debug, Default)]
pub struct Answer {
    /// Every time is multiplied by this before the shift.
    pub rate: f64,
    pub parts: Vec<Part>,
    /// For every line of the subtitle as it was given: the reference's line it goes with, or -1.
    pub partner: Vec<i32>,
    /// For every line as it was given: its new times.
    pub times: Vec<(i64, i64)>,
    /// The same, but where a line and its partner begin or end together to less than [NEAR_EDGE], exactly as the partner does.
    pub exact: Vec<(i64, i64)>,
    pub trust: Trust,
    pub counted: usize,
    pub found: usize,
    /// Lines of stretches the reference has no lines for.
    pub lacking: usize,
    /// The odds of the whole answer against two files that have nothing to do with one another: a natural logarithm.
    pub odds: f64,
    /// How far the lines found are from their lines in the reference once moved: the middle one, in milliseconds.
    pub off: f64,
    /// No offset holds for long: every line was moved by its neighbours' (the parts then only say where it leaps).
    pub bent: bool,
}

// ------------------------------------------------------------------ what a line says without its language

#[derive(Clone, Debug, Default)]
struct Marks {
    /// ln(letters + 3)
    size: f32,
    ask: bool,
    /// not spoken: a sound in brackets, music, the name of whoever made the subtitle
    silent: bool,
    /// nothing written at all: an empty line, or a shape drawn by a styled file
    void: bool,
    /// numbers and words, as hashes, each once
    words: Vec<u32>,
}

fn hash(s: &str) -> u32 {
    let mut h: u32 = 0x811c_9dc5;
    for b in s.bytes() {
        h = (h ^ b as u32).wrapping_mul(0x0100_0193);
    }
    h
}

/// The text without `<i>`, `{\an8}` and the like.
fn bare(t: &str) -> String {
    let mut out = String::with_capacity(t.len());
    let c: Vec<char> = t.chars().collect();
    let mut i = 0;
    while i < c.len() {
        if c[i] == '<' {
            if let Some(n) = c[i..].iter().take(120).position(|&x| x == '>') {
                if n > 1 && (c[i + 1].is_ascii_alphabetic() || c[i + 1] == '/') {
                    i += n + 1;
                    continue;
                }
            }
        }
        if c[i] == '{' && i + 1 < c.len() && c[i + 1] == '\\' {
            if let Some(n) = c[i..].iter().position(|&x| x == '}') {
                i += n + 1;
                continue;
            }
        }
        // marks of direction and other invisible ones
        if !matches!(c[i], '\u{200b}'..='\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2066}'..='\u{2069}' | '\u{feff}' | '\u{ad}') {
            out.push(c[i]);
        }
        i += 1;
    }
    out
}

fn digit(c: char) -> Option<char> {
    Some(match c {
        '0'..='9' => c,
        '\u{660}'..='\u{669}' => (b'0' + (c as u32 - 0x660) as u8) as char,
        '\u{6f0}'..='\u{6f9}' => (b'0' + (c as u32 - 0x6f0) as u8) as char,
        '\u{ff10}'..='\u{ff19}' => (b'0' + (c as u32 - 0xff10) as u8) as char,
        _ => return None,
    })
}

/// Letters written in more than one way, as one: hamza forms, tashkeel dropped (null).
fn plain(c: char) -> Option<char> {
    Some(match c {
        'أ' | 'إ' | 'آ' | 'ٱ' => 'ا',
        'ى' => 'ي',
        'ة' => 'ه',
        'ـ' | '\u{64b}'..='\u{65f}' | '\u{670}' => return None,
        _ => c,
    })
}

fn wide(c: char) -> bool {
    matches!(c as u32, 0x3040..=0x30ff | 0x3400..=0x9fff | 0xac00..=0xd7af | 0xf900..=0xfaff)
}

const MAKERS: [&str; 22] = [
    "www.", "http", ".com", ".net", ".org", "subtitle", "synced", "sync by", "corrected by", "translated by", "encoded by", "ripped by",
    "opensubtitles", "addic7ed", "subscene", "advertise", "ترجمة", "تعديل التوقيت", "ضبط التوقيت", "تنقيح", "مع تحيات", "字幕",
];

/// A shape drawn by a styled file, its text the way of the pen: `{\\p1}m 0 0 l 100 0`.
fn drawn(text: &str) -> bool {
    let b = text.as_bytes();
    b.first() == Some(&b'{') && b.windows(3).take_while(|w| w[0] != b'}').any(|w| w[0] == b'\\' && w[1] == b'p' && (b'1'..=b'9').contains(&w[2]))
}

fn marks(text: &str, near_end: bool) -> Marks {
    let t = if drawn(text) { String::new() } else { bare(text) };
    // out of brackets: what is said
    let mut said = String::with_capacity(t.len());
    let mut depth = 0i32;
    for ch in t.chars() {
        match ch {
            '[' | '(' | '（' | '【' | '［' | '〔' => depth += 1,
            ']' | ')' | '）' | '】' | '］' | '〕' => depth = (depth - 1).max(0),
            _ if depth == 0 => said.push(ch),
            _ => {}
        }
    }
    let letters_of = |s: &str| s.chars().map(|c| if wide(c) { 2.5 } else if c.is_alphabetic() { 1.0 } else { 0.0 }).sum::<f32>();
    let inside = letters_of(&t);
    let mut letters = letters_of(&said);
    // Arabic files often put names in brackets, or a bracket at the wrong end: then all of it is said
    if letters < 1.0 && inside >= 1.0 {
        let c = t.trim();
        let whole = c.starts_with(['[', '(', '（', '【', '［']) && c.ends_with([']', ')', '）', '】', '］']);
        if !whole {
            letters = inside;
        }
    }
    let low = t.to_lowercase();
    let maker = MAKERS[..5].iter().chain(&MAKERS[12..16]).any(|m| low.contains(m)) || near_end && MAKERS.iter().any(|m| low.contains(m));
    let number = t.chars().any(|c| digit(c).is_some());
    let mut words = Vec::new();
    let mut word = String::new();
    let mut num = String::new();
    let mut last_wide: Option<char> = None;
    for ch in low.chars().chain(std::iter::once(' ')) {
        if let Some(d) = digit(ch) {
            num.push(d);
            continue;
        }
        if !num.is_empty() {
            words.push(hash(&format!("#{num}")));
            num.clear();
        }
        if wide(ch) {
            if let Some(p) = last_wide {
                words.push(hash(&format!("{p}{ch}")));
            }
            last_wide = Some(ch);
        } else {
            last_wide = None;
        }
        if ch.is_alphabetic() && !wide(ch) || plain(ch).is_none() {
            if let Some(p) = plain(ch) {
                word.push(p);
            }
        } else if !word.is_empty() {
            if word.chars().count() >= 3 {
                words.push(hash(&word));
            }
            word.clear();
        }
    }
    words.sort_unstable();
    words.dedup();
    Marks { size: (letters + 3.0).ln(), ask: t.contains(['?', '؟', '？', ';']) && t.contains(['?', '؟', '？']), silent: maker || letters < 1.0 && !number, void: t.trim().is_empty(), words }
}

// ------------------------------------------------------------------ the two subtitles side by side

/// The lines that count, by their starts.
pub(crate) struct Side {
    pub at: Vec<usize>,
    pub s: Vec<f64>,
    pub e: Vec<f64>,
    m: Vec<Marks>,
    /// ln of how long each stays
    stay: Vec<f32>,
}

impl Side {
    /// How many letters a line has (a wide sign, two and a half).
    pub(crate) fn letters(&self, i: usize) -> f64 {
        (self.m[i].size.exp() - 3.0).max(0.0) as f64
    }
}

/// [f] of every item, a few at a time on the processor's cores; null when told to stop.
pub(crate) fn side_by_side<T: Sync, R: Send>(items: &[T], tell: &dyn Fn(f32) -> bool, f: &(dyn Fn(&T) -> R + Sync)) -> Option<Vec<R>> {
    let cores = std::thread::available_parallelism().map_or(1, |n| n.get()).clamp(1, 4);
    let mut out = Vec::with_capacity(items.len());
    for group in items.chunks(cores) {
        if !tell(out.len() as f32 / items.len() as f32) {
            return None;
        }
        std::thread::scope(|s| {
            let others: Vec<_> = group[1..].iter().map(|x| s.spawn(move || f(x))).collect();
            out.push(f(&group[0]));
            // a panic there is a panic here
            out.extend(others.into_iter().map(|h| h.join().unwrap_or_else(|e| std::panic::resume_unwind(e))));
        });
    }
    Some(out)
}

pub(crate) fn side(lines: &[Line]) -> Side {
    let n = lines.len();
    let mut order: Vec<usize> = (0..n).filter(|&i| lines[i].end > lines[i].start).collect();
    order.sort_by_key(|&i| (lines[i].start, lines[i].end));
    // a broken time or two, hours away from all the others, would only make the search long
    if order.len() > 4 {
        const HOUR: i64 = 3_600_000;
        let at = |part: usize| lines[order[(order.len() - 1) * part / 100]].start;
        let (first, last) = (at(1), at(99));
        order.retain(|&i| lines[i].start >= first - HOUR && lines[i].start <= last + HOUR && lines[i].start - first <= 24 * HOUR);
    }
    let all: Vec<Marks> = order.iter().enumerate().map(|(k, &i)| marks(&lines[i].text, k < 6 || k + 6 >= order.len())).collect();
    let (spoken, written) = (all.iter().filter(|m| !m.silent).count(), all.iter().filter(|m| !m.void).count());
    // a file whose every line is in brackets: they count then; one of nothing but times: all of it
    let least = if written < 5 { 0 } else if spoken * 3 < written { 1 } else { 2 };
    let mut out = Side { at: vec![], s: vec![], e: vec![], m: vec![], stay: vec![] };
    // where a text was last: a sign that moves is written again for every frame of the picture
    let mut last: HashMap<u32, usize> = HashMap::new();
    for (&i, m) in order.iter().zip(all) {
        if least > 0 && m.void || least > 1 && m.silent {
            continue;
        }
        let (s, e) = (lines[i].start as f64, lines[i].end as f64);
        let short = e - s < 400.0 && !m.void;
        let h = if short { hash(bare(&lines[i].text).trim()) } else { 0 };
        if short {
            if let Some(&k) = last.get(&h) {
                if s <= out.e[k] + 60.0 && s > out.s[k] {
                    if e > out.e[k] {
                        out.e[k] = e;
                        out.stay[k] = ((e - out.s[k]) as f32).ln();
                    }
                    continue;
                }
            }
        }
        // the same moment twice (layers of a styled file, two voices as two lines): once, with the longer text
        if let Some(k) = out.s.len().checked_sub(1) {
            if (out.s[k] - s).abs() < 1.0 && (out.e[k] - e).abs() < 1.0 {
                if m.size > out.m[k].size {
                    out.m[k] = m;
                    out.at[k] = i;
                }
                if short {
                    last.insert(h, k);
                }
                continue;
            }
        }
        if short {
            last.insert(h, out.s.len());
        }
        out.at.push(i);
        out.s.push(s);
        out.e.push(e);
        out.stay.push(((e - s) as f32).ln());
        out.m.push(m);
    }
    out
}

/// How the odds depend on the times and the marks: how much likelier a true pair is than two lines by chance, measured on
/// real translations of films whose lines were paired by their meaning.
struct Odds {
    /// by the difference between two lines' sizes (steps of 0.05)
    size: [f32; 100],
    /// by how long the two stay (steps of 0.05 of the logarithm)
    stay: [f32; 100],
    /// both ask, one does, none does
    ask: [f32; 3],
    /// the density of a true pair's distance in time (per millisecond, steps of 2 ms), up to [reach]
    near: Vec<f32>,
    reach: f64,
}

const NEAR_MS: f64 = 1600.0;
/// The same length of time to a frame: translations made on one another's timing.
const STAY_SAME: f32 = 10.0;
const MOST: f32 = 1100.0;

fn gauss(x: f64, s: f64) -> f64 {
    (-0.5 * x * x / (s * s)).exp() / (s * 2.506_628_3)
}

impl Odds {
    fn new(exact: f64) -> Odds {
        let (mut size, mut stay) = ([0f32; 100], [0f32; 100]);
        for k in 0..100 {
            let x = k as f64 * 0.05;
            size[k] = ((0.9 * gauss(x, 0.27) + 0.1 * gauss(x, 0.9)) / gauss(x, 0.8).max(1e-4)).clamp(0.1, 3.0) as f32;
            stay[k] = ((0.85 * gauss(x, 0.28) + 0.15 * gauss(x, 0.8)) / gauss(x, 0.6).max(1e-4)).clamp(0.2, 2.2) as f32;
        }
        let mut o = Odds { size, stay, ask: [1.2, 0.135, 4.06], near: vec![], reach: NEAR_MS };
        o.set(exact);
        o
    }

    /// [exact]: the share of pairs that start at the very same moment (translations made on the same timing).
    fn set(&mut self, exact: f64) {
        let (a, b, c, d) = (exact, (1.0 - exact) * 0.28, (1.0 - exact) * 0.42, (1.0 - exact) * 0.30);
        self.reach = NEAR_MS;
        self.near = (0..=(self.reach / 2.0) as usize)
            .map(|k| { let x = k as f64 * 2.0; (a * gauss(x, 16.0) + b * gauss(x, 75.0) + c * gauss(x, 260.0) + d * gauss(x, 700.0)) as f32 })
            .collect();
    }

    /// Timed by hand and loosely: a second out here and there.
    fn loose(&mut self) {
        self.reach = 3000.0;
        self.near = (0..=(self.reach / 2.0) as usize)
            .map(|k| { let x = k as f64 * 2.0; (0.02 * gauss(x, 16.0) + 0.10 * gauss(x, 75.0) + 0.28 * gauss(x, 260.0) + 0.38 * gauss(x, 700.0) + 0.22 * gauss(x, 1400.0)) as f32 })
            .collect();
    }
}

/// What tells where a line of the subtitle goes: another subtitle ([Pairs]), or what is said in the film ([crate::sound]).
pub(crate) trait Fit {
    fn t(&self) -> &Side;
    /// The odds of line [i] when it starts at [x], against its being anywhere: a natural logarithm.
    fn line(&self, i: usize, x: f64, rate: f64) -> f64;
}

impl Fit for Pairs<'_> {
    fn t(&self) -> &Side {
        self.t
    }
    #[inline]
    fn line(&self, i: usize, x: f64, rate: f64) -> f64 {
        self.line_with(i, x, rate).0
    }
}

struct Pairs<'a> {
    r: &'a Side,
    t: &'a Side,
    odds: Odds,
    /// the reference's mean size less the subtitle's: another language's words are longer or shorter
    size: f32,
    /// reference lines a millisecond, around every 5 s of it
    rate: Vec<f32>,
    /// what a vote of every line of the reference is worth: less where lines are many
    even: Vec<f32>,
    /// for every line of the subtitle: the reference's lines with numbers or words of its own, and what they are worth
    alike: Vec<Vec<(u32, f32)>>,
    /// odds that a line has no line of its own in the reference
    alone: f64,
}

const GRID: f64 = 5000.0;

impl<'a> Pairs<'a> {
    fn new(r: &'a Side, t: &'a Side) -> Pairs<'a> {
        let mid = |s: &Side| {
            let mut v: Vec<f32> = s.m.iter().map(|m| m.size).collect();
            v.sort_by(|a, b| a.total_cmp(b));
            v[v.len() / 2]
        };
        let last = r.s.last().copied().unwrap_or(0.0);
        let n = (last / GRID) as usize + 2;
        let mut rate = vec![0f32; n];
        for (k, x) in rate.iter_mut().enumerate() {
            let c = k as f64 * GRID;
            let (a, b) = (r.s.partition_point(|&s| s < c - 30_000.0), r.s.partition_point(|&s| s < c + 30_000.0));
            let long = (c + 30_000.0).min(last) - (c - 30_000.0).max(r.s[0]);
            *x = ((b - a) as f64 + 2.0).max(1.0) as f32 / long.max(20_000.0) as f32;
        }
        // words and numbers in both
        let mut where_r: HashMap<u32, Vec<u32>> = HashMap::new();
        for (j, m) in r.m.iter().enumerate() {
            for &w in &m.words {
                where_r.entry(w).or_default().push(j as u32);
            }
        }
        let many = (r.m.len() / 25).max(3);
        let mut alike = vec![Vec::new(); t.m.len()];
        for (i, m) in t.m.iter().enumerate() {
            let mut got: HashMap<u32, f32> = HashMap::new();
            for w in &m.words {
                if let Some(js) = where_r.get(w) {
                    if js.len() <= many {
                        let worth = ((0.4 * r.m.len() as f32 / js.len() as f32).ln()).clamp(0.0, 4.5);
                        for &j in js {
                            *got.entry(j).or_insert(0.0) += worth;
                        }
                    }
                }
            }
            let mut v: Vec<(u32, f32)> = got.into_iter().map(|(j, w)| (j, w.min(7.0))).collect();
            v.sort_unstable_by_key(|x| x.0);
            alike[i] = v.into_iter().map(|(j, w)| (j, w.exp())).collect();
        }
        let mut p = Pairs { r, t, odds: Odds::new(0.45), size: mid(r) - mid(t), rate, even: vec![], alike, alone: 0.22 };
        p.even = r.s.iter().map(|&s| 1e-3 / p.rate_at(s)).collect();
        p
    }

    fn rate_at(&self, x: f64) -> f32 {
        let k = (x / GRID).round();
        if k < 0.0 {
            self.rate[0]
        } else {
            self.rate[(k as usize).min(self.rate.len() - 1)]
        }
    }

    /// How much likelier the subtitle's line [i] and the reference's [j] are one than by chance, by all but when they start.
    /// [ln]: the rate's logarithm.
    #[inline(always)]
    fn kin(&self, i: usize, j: usize, rate: f64, ln: f32) -> f32 {
        let (a, b) = (&self.t.m[i], &self.r.m[j]);
        let mut o = self.odds.size[(((b.size - a.size - self.size).abs() * 20.0) as usize).min(99)] * self.odds.ask[a.ask as usize + b.ask as usize];
        let (da, db) = ((self.t.e[i] - self.t.s[i]) * rate, self.r.e[j] - self.r.s[j]);
        o *= if (da - db).abs() <= 45.0 { STAY_SAME } else { self.odds.stay[(((self.t.stay[i] + ln - self.r.stay[j]).abs() * 20.0) as usize).min(99)] };
        if !self.alike[i].is_empty() {
            if let Ok(k) = self.alike[i].binary_search_by_key(&(j as u32), |x| x.0) {
                o *= self.alike[i][k].1;
            }
        }
        o.min(MOST)
    }

    /// The odds of line [i] when it starts at [x] of the reference: its best partner there, or none.
    fn line_with(&self, i: usize, x: f64, rate: f64) -> (f64, Option<usize>) {
        let reach = self.odds.reach;
        let mut j = self.r.s.partition_point(|&s| s < x - reach);
        let mut sum = 0f64;
        let mut best = 0f64;
        let mut who = None;
        let ln = rate.ln() as f32;
        while j < self.r.s.len() && self.r.s[j] <= x + reach {
            let p = (self.odds.near[((self.r.s[j] - x).abs() / 2.0) as usize] * self.kin(i, j, rate, ln)) as f64;
            sum += p;
            if p > best {
                best = p;
                who = Some(j);
            }
            j += 1;
        }
        let lambda = self.rate_at(x) as f64;
        let got = (1.0 - self.alone) * sum / lambda;
        // its partner only if the odds are for one, and for this one
        let sure = (1.0 - self.alone) * best / lambda > 1.0 * self.alone;
        ((self.alone + got).ln(), if sure { who } else { None })
    }

    fn sum(&self, from: usize, to: usize, d: f64, rate: f64) -> f64 {
        (from..to).map(|i| self.line(i, self.t.s[i] * rate + d, rate)).sum()
    }

    /// The offset near [d] that lines [from]..[to] like best.
    fn settle(&self, from: usize, to: usize, d: f64, rate: f64, wide: f64) -> (f64, f64) {
        let mut best = (d, self.sum(from, to, d, rate));
        let mut step = wide / 3.0;
        while step >= 1.0 {
            let c = best.0;
            for k in [-3.0, -2.0, -1.0, 1.0, 2.0, 3.0] {
                let x = c + k * step;
                let s = self.sum(from, to, x, rate);
                if s > best.1 {
                    best = (x, s);
                }
            }
            step /= 3.5;
        }
        best
    }
}

// ------------------------------------------------------------------ where each stretch of the subtitle could be

const BIN: f64 = 40.0;
const HALF: usize = 20;

/// For every stretch of 40 lines (each begins in the middle of the one before): the offsets its lines agree on, and the sum
/// of the odds of the best of each; and, of stretches that agree on none, the least unlikely. [look]: only some of the stretches, enough to tell a rate from another.
fn places(p: &Pairs, rate: f64, reach: f64, look: bool) -> (Vec<(f64, f64)>, f64, Vec<(f64, f64)>) {
    let (n, m) = (p.t.s.len(), p.r.s.len());
    let ln = rate.ln() as f32;
    let halves: Vec<(usize, usize)> = {
        let k = (n / HALF).max(1);
        (0..k).map(|h| (h * HALF, if h + 1 == k { n } else { (h + 1) * HALF })).collect()
    };
    let base = p.r.s[0].min(0.0) - p.t.s[n - 1] * rate - 8.0 * BIN;
    let bins = ((p.r.s[m - 1] - p.t.s[0] * rate - base) / BIN) as usize + 16;
    // the votes of a half: every line for every offset that puts it on a line of the reference
    let vote = |h: usize, hist: &mut Vec<f32>| -> (usize, usize) {
        let (a, b) = halves[h];
        hist.clear();
        hist.resize(bins, 0.0);
        let (mut lo, mut hi) = (usize::MAX, 0);
        for i in a..b {
            let x = p.t.s[i] * rate + base;
            let (j0, j1) = if reach < 1e15 { (p.r.s.partition_point(|&s| s < x - base - reach), p.r.s.partition_point(|&s| s <= x - base + reach)) } else { (0, m) };
            for j in j0..j1 {
                let k = ((p.r.s[j] - x) / BIN) as usize;
                hist[k] += p.kin(i, j, rate, ln).min(55.0) * p.even[j];
            }
            if j1 > j0 {
                lo = lo.min(((p.r.s[j0] - x) / BIN) as usize);
                hi = hi.max(((p.r.s[j1 - 1] - x) / BIN) as usize);
            }
        }
        (lo, hi)
    };
    let mut out: Vec<(f64, f64)> = Vec::new();
    let mut weak: Vec<(f64, f64)> = Vec::new();
    let mut total = 0.0;
    let (mut one, mut two) = (Vec::new(), Vec::new());
    let mut had = usize::MAX;
    let mut span1 = (0, 0);
    let last = halves.len().max(2) - 1;
    let mut h = 0;
    while h < last {
        if had != h {
            span1 = vote(h, &mut one);
        }
        let mut span2 = span1;
        if h + 1 < halves.len() {
            span2 = vote(h + 1, &mut two);
        }
        let (a, b) = (halves[h].0, halves[(h + 1).min(halves.len() - 1)].1);
        let (lo, hi) = (span1.0.min(span2.0), span1.1.max(span2.1));
        if lo <= hi && hi < bins {
            let two_: &[f32] = if h + 1 < halves.len() { &two } else { &[] };
            let at = |k: usize| one[k] + two_.get(k).copied().unwrap_or(0.0);
            let mut tops: Vec<(f32, usize)> = Vec::with_capacity(11);
            let near = (1000.0 / BIN) as usize;
            let most = if look { 5 } else { 8 };
            let (mut v0, mut v1, mut v2, mut v3) = (0.0, 0.0, 0.0, at(lo));
            for k in lo..=hi + 2 {
                // the window moves on: v0..v4 are the votes of k-2..k+2
                let v4 = if k + 1 < bins { at(k + 1) } else { 0.0 };
                let (w0, w1, w2, w3) = (v0, v1, v2, v3);
                v0 = w1; v1 = w2; v2 = w3; v3 = v4;
                let v = w0 + 2.0 * w1 + 3.0 * w2 + 2.0 * w3 + v4;
                let c = k.wrapping_sub(1);
                if v > 0.0 && (tops.len() < most || v > tops[tops.len() - 1].0) {
                    if let Some(q) = tops.iter().position(|t| t.1.abs_diff(c) < near) {
                        if v > tops[q].0 {
                            tops[q] = (v, c);
                        }
                    } else {
                        if tops.len() == most {
                            tops.pop();
                        }
                        tops.push((v, c));
                    }
                    tops.sort_by(|x, y| y.0.total_cmp(&x.0));
                }
            }
            let mut got: Vec<(f64, f64)> = tops.iter().map(|&(_, k)| p.settle(a, b, base + (k as f64 + 0.5) * BIN, rate, if look { 40.0 } else { 90.0 })).collect();
            got.sort_by(|x, y| y.1.total_cmp(&x.1));
            if let Some(best) = got.first().map(|g| g.1) {
                total += best.max(0.0);
                out.extend(got.iter().take(4).filter(|g| g.1 > 3.0 && g.1 > best - 40.0));
                if best <= 3.0 && !look {
                    weak.extend(got.iter().take(2));
                }
            }
        }
        if look {
            h += 4;
        } else {
            std::mem::swap(&mut one, &mut two);
            span1 = span2;
            h += 1;
            had = h;
        }
    }
    (out, total, weak)
}

/// Offsets closer than [apart] are one: the likeliest of them.
pub(crate) fn gather(mut c: Vec<(f64, f64)>, apart: f64, most: usize) -> Vec<f64> {
    c.sort_by(|a, b| b.1.total_cmp(&a.1));
    let mut out: Vec<(f64, f64)> = Vec::new();
    for (d, s) in c {
        match out.iter_mut().find(|x| (x.0 - d).abs() < apart) {
            Some(x) => x.1 += s,
            None => out.push((d, s)),
        }
    }
    out.sort_by(|a, b| b.1.total_cmp(&a.1));
    out.truncate(most);
    let mut d: Vec<f64> = out.into_iter().map(|x| x.0).collect();
    d.sort_by(|a, b| a.total_cmp(b));
    d
}

// ------------------------------------------------------------------ dividing it

/// The offset near [d] that those of lines [from]..[to] that are [awake] like best.
pub(crate) fn settle_by<P: Fit>(p: &P, from: usize, to: usize, d: f64, rate: f64, wide: f64, awake: &[bool]) -> f64 {
    let who: Vec<usize> = (from..to).filter(|&i| awake[i]).collect();
    let sum = |d: f64| -> f64 { who.iter().map(|&i| p.line(i, p.t().s[i] * rate + d, rate)).sum() };
    let mut best = (d, sum(d));
    let mut step = wide / 3.0;
    while step >= 0.6 {
        let c = best.0;
        for k in [-3.0, -2.0, -1.0, 1.0, 2.0, 3.0] {
            let s = sum(c + k * step);
            if s > best.1 {
                best = (c + k * step, s);
            }
        }
        step /= 3.5;
    }
    best.0
}

/// What it costs to move on to another offset between two lines [gap] ms apart, but for how far ([far]).
fn price(gap: f64) -> f64 {
    // works are cut between scenes: in a long silence rather than in a conversation
    4.5 + if gap > 6000.0 { 0.0 } else if gap > 2500.0 { 1.0 } else if gap > 800.0 { 2.0 } else { 3.0 }
}

fn far(from: f64, to: f64) -> f64 {
    let d = (to - from).abs();
    // a step nobody would see needs to be clearly there: it is as likely to be the way some lines were timed
    (1.0 + d / 40.0).ln() + 6.0 * (1.0 - d / 160.0).max(0.0)
}

struct Path {
    /// for every line, which of the offsets
    at: Vec<usize>,
    /// for every line, whether its stretch has lines of its own in the reference at all
    awake: Vec<bool>,
    odds: f64,
}

/// A stretch with no counterpart — a song, the makers' names, a scene the other lacks — is no evidence against the offset it
/// stands at, and no reason to look for it elsewhere: it sleeps there, for a price.
const SLEEP: f64 = 4.0;
const WAKE: f64 = 1.0;
/// How far a line may begin before the line it follows over a step, in milliseconds: lines may overlap a little.
const OVER: f64 = 1000.0;

fn walk<P: Fit>(p: &P, places: &[f64], rate: f64, parts: bool) -> Path {
    let (n, q, t) = (p.t().s.len(), places.len(), p.t());
    let steps: Vec<f32> = (0..q * q).map(|k| far(places[k / q], places[k % q]) as f32).collect();
    // awake and asleep at every offset
    let mut v: Vec<f64> = places.iter().map(|&d| p.line(0, t.s[0] * rate + d, rate)).collect();
    let mut z: Vec<f64> = vec![-SLEEP; q];
    // where the last line that was awake is, for those asleep: scenes keep their order, so nothing after a step goes before it
    let mut seen: Vec<f64> = vec![f64::MIN; q];
    // where each came from: the offset, and whether asleep there (the high bit)
    const Z: u16 = 1 << 15;
    let mut back: Vec<u16> = vec![0; 2 * n * q];
    let mut next = vec![0f64; q];
    let mut top: Vec<usize> = Vec::with_capacity(q);
    for i in 1..n {
        let gap = price((t.s[i] - t.e[i - 1]) * rate);
        // the few best to come from: any other costs more than one of them
        top.clear();
        let mut most = f64::MIN;
        if parts {
            top.extend(0..q);
            let few = 10.min(q);
            if q > few {
                top.select_nth_unstable_by(few - 1, |&a, &b| v[b].max(z[b]).total_cmp(&v[a].max(z[a])));
                top.truncate(few);
            }
            most = top.iter().map(|&k| v[k].max(z[k])).fold(f64::MIN, f64::max) - gap;
        }
        let x = t.s[i] * rate;
        let had = t.s[i - 1] * rate;
        let row = &mut back[2 * i * q..2 * (i + 1) * q];
        for k in 0..q {
            let (mut best, mut from) = if v[k] >= z[k] - WAKE { (v[k], k as u16) } else { (z[k] - WAKE, k as u16 | Z) };
            if best < most {
                let here = x + places[k] + OVER;
                for &t in &top {
                    if t == k {
                        continue;
                    }
                    let cost = gap + steps[k * q + t] as f64;
                    if v[t] - cost > best && here >= had + places[t] {
                        best = v[t] - cost;
                        from = t as u16;
                    }
                    if z[t] - cost > best && here >= seen[t] {
                        best = z[t] - cost;
                        from = t as u16 | Z;
                    }
                }
            }
            next[k] = best + p.line(i, x + places[k], rate);
            row[2 * k] = from;
            if v[k] - SLEEP > z[k] {
                z[k] = v[k] - SLEEP;
                seen[k] = had + places[k];
                row[2 * k + 1] = k as u16;
            } else {
                row[2 * k + 1] = k as u16 | Z;
            }
        }
        std::mem::swap(&mut v, &mut next);
    }
    let mut k = (0..q).max_by(|&a, &b| v[a].max(z[a]).total_cmp(&v[b].max(z[b]))).unwrap_or(0);
    let odds = v[k].max(z[k]);
    let mut asleep = z[k] > v[k];
    let (mut at, mut awake) = (vec![0; n], vec![true; n]);
    for i in (0..n).rev() {
        at[i] = k;
        awake[i] = !asleep;
        if i > 0 {
            let f = back[2 * (i * q + k) + asleep as usize];
            k = (f & !Z) as usize;
            asleep = f & Z != 0;
        }
    }
    Path { at, awake, odds }
}

/// The odds of lines each at a place of its own in the reference, with their rests; and which are awake.
pub(crate) fn tally<P: Fit>(p: &P, rate: f64, x: &[f64]) -> (f64, Vec<bool>) {
    let n = x.len();
    let (mut v, mut z) = (p.line(0, x[0], rate), -SLEEP);
    let mut back = vec![(false, true); n];
    for i in 1..n {
        let from_z = z - WAKE > v;
        let to_z = v - SLEEP > z;
        back[i] = (from_z, !to_z);
        let nv = p.line(i, x[i], rate) + if from_z { z - WAKE } else { v };
        z = if to_z { v - SLEEP } else { z };
        v = nv;
    }
    let mut asleep = z > v;
    let mut awake = vec![true; n];
    for i in (0..n).rev() {
        awake[i] = !asleep;
        asleep = if asleep { back[i].1 } else { back[i].0 };
    }
    (v.max(z), awake)
}

fn runs(at: &[usize]) -> Vec<(usize, usize, usize)> {
    let mut out = Vec::new();
    let mut a = 0;
    for i in 1..=at.len() {
        if i == at.len() || at[i] != at[a] {
            out.push((a, i, at[a]));
            a = i;
        }
    }
    out
}

/// Frame rates a subtitle is timed for and a work is played at.
pub const RATES: [f64; 11] = [
    1.0,
    24.0 / 23.976, 23.976 / 24.0,
    25.0 / 23.976, 23.976 / 25.0,
    25.0 / 24.0, 24.0 / 25.0,
    30.0 / 29.97, 29.97 / 30.0,
    30.0 / 25.0, 25.0 / 30.0,
];

pub(crate) struct Found {
    pub rate: f64,
    pub odds: f64,
    pub parts: Vec<(usize, usize, f64)>,
    /// the offsets along the subtitle, when none holds for long
    pub bend: Vec<(f64, f64)>,
    /// lines of stretches that have a counterpart at all
    pub awake: Vec<bool>,
}

impl Found {
    pub(crate) fn at(&self, part: f64, t: f64) -> f64 {
        t * self.rate + if self.bend.is_empty() { part } else { along(&self.bend, t) }
    }

    /// Where every line goes in the reference.
    pub(crate) fn places<P: Fit>(&self, p: &P) -> Vec<f64> {
        self.parts.iter().flat_map(|&(a, b, d)| (a..b).map(move |i| self.at(d, p.t().s[i]))).collect()
    }

    /// How many of the lines find a line of the reference.
    fn share(&self, p: &Pairs) -> f64 {
        let mut got = 0;
        for &(a, b, d) in &self.parts {
            got += (a..b).filter(|&i| p.line_with(i, self.at(d, p.t.s[i]), self.rate).1.is_some()).count();
        }
        got as f64 / p.t.s.len() as f64
    }
}

/// The whole subtitle at one rate: its offsets, divided where that pays; settled and divided again.
pub(crate) fn at_rate<P: Fit>(p: &P, rate: f64, first: Vec<(f64, f64)>, parts: bool) -> Option<Found> {
    let mut offs = gather(first, 30.0, 160);
    if offs.is_empty() {
        return None;
    }
    let mut last: Option<Found> = None;
    for _ in 0..4 {
        let w = walk(p, &offs, rate, parts);
        let rs = runs(&w.at);
        let mut set: Vec<(usize, usize, f64)> = rs.iter().map(|&(a, b, k)| (a, b, settle_by(p, a, b, offs[k], rate, if b - a < 12 { 30.0 } else { 90.0 }, &w.awake))).collect();
        // parts that settled on the same offset are one
        let mut one: Vec<(usize, usize, f64)> = Vec::new();
        for s in set.drain(..) {
            match one.last_mut() {
                Some(l) if (l.2 - s.2).abs() < 1.5 => l.1 = s.1,
                _ => one.push(s),
            }
        }
        let better = last.as_ref().map_or(true, |l| w.odds > l.odds + 0.05);
        if !better {
            break;
        }
        let next: Vec<f64> = one.iter().map(|x| x.2).collect();
        last = Some(Found { rate, odds: w.odds, parts: one, bend: vec![], awake: w.awake });
        // the offsets it uses, exact now, beside the others
        let mut all: Vec<(f64, f64)> = next.iter().map(|&d| (d, 1e6)).collect();
        all.extend(offs.iter().filter(|&&o| next.iter().all(|&d| (d - o).abs() >= 12.0)).map(|&o| (o, 1.0)));
        offs = gather(all, 8.0, 200);
    }
    last
}

/// The rate that the parts themselves ask for: a slope common to what is left of every part.
fn slope(p: &Pairs, f: &Found) -> Option<f64> {
    let mut xs: Vec<(f64, f64)> = Vec::new();
    for &(a, b, d) in &f.parts {
        let mut v: Vec<(f64, f64)> = Vec::new();
        for i in a..b {
            let x = p.t.s[i] * f.rate + d;
            if let (_, Some(j)) = p.line_with(i, x, f.rate) {
                v.push((p.t.s[i], p.r.s[j] - x));
            }
        }
        if v.len() < 24 {
            continue;
        }
        // halves of the part: how much further off its second half is than its first
        let h = v.len() / 2;
        let mid = |w: &[(f64, f64)], f: fn(&(f64, f64)) -> f64| { let mut u: Vec<f64> = w.iter().map(f).collect(); u.sort_by(|a, b| a.total_cmp(b)); u[u.len() / 2] };
        let (t1, t2) = (mid(&v[..h], |x| x.0), mid(&v[h..], |x| x.0));
        let (r1, r2) = (mid(&v[..h], |x| x.1), mid(&v[h..], |x| x.1));
        if t2 - t1 > 60_000.0 {
            xs.push(((r2 - r1) / (t2 - t1), v.len() as f64));
        }
    }
    let w: f64 = xs.iter().map(|x| x.1).sum();
    if w == 0.0 {
        return None;
    }
    Some(xs.iter().map(|x| x.0 * x.1).sum::<f64>() / w)
}

// ------------------------------------------------------------------ line after line, when no offset holds for long

/// A subtitle timed by hand, or taken from a copy that ran at a speed of its own: from one line to the next, whichever line of
/// the reference comes about as much later as it does here. The offset is free to creep; a leap costs what dividing costs.
/// Returns the pairs (line, reference line) in order.
fn follow(p: &Pairs, rate: f64, starts: &[f64]) -> Vec<(usize, usize)> {
    #[derive(Clone, Copy)]
    struct Step { j: u32, odds: f64, from: (u32, u32) }
    const NONE: (u32, u32) = (u32::MAX, 0);
    let (n, m) = (p.t.s.len(), p.r.s.len());
    let ln = rate.ln() as f32;
    let skip = -p.alone.ln();
    let rest = |lines: usize| (lines as f64 * skip).min(SLEEP + WAKE);
    let mut at: Vec<Vec<Step>> = Vec::with_capacity(n);
    // the best so far: its odds, its line, which of that line's steps, its offset
    let mut lead: Option<(f64, usize, u32, f64)> = None;
    let mut best: Vec<(f64, (u32, u32))> = vec![(f64::MIN, NONE); m];
    let mut seen: Vec<usize> = Vec::new();
    for i in 0..n {
        seen.clear();
        let mut offer = |j: usize, odds: f64, from: (u32, u32)| {
            if best[j].0 == f64::MIN {
                seen.push(j);
            }
            if odds > best[j].0 {
                best[j] = (odds, from);
            }
        };
        let here = p.t.s[i] * rate;
        let worth = |j: usize, x: f64| -> f64 {
            let w = p.odds.near[((p.r.s[j] - x).abs() / 2.0) as usize] * p.kin(i, j, rate, ln);
            ((1.0 - p.alone) * w as f64 / p.rate_at(x) as f64).max(1e-9).ln()
        };
        for back in 1..=5usize.min(i) {
            let q = i - back;
            let gone = here - p.t.s[q] * rate;
            for (k, s) in at[q].iter().enumerate() {
                let x = p.r.s[s.j as usize] + gone;
                let mut j = p.r.s.partition_point(|&v| v < x - p.odds.reach).max(s.j as usize + 1);
                while j < m && p.r.s[j] <= x + p.odds.reach {
                    offer(j, s.odds - rest(back - 1) + worth(j, x), (q as u32, k as u32));
                    j += 1;
                }
            }
        }
        // on from the best after a silence, or a leap from it, or a beginning
        let first = -rest(i);
        let mut go = |x: f64, odds: f64, from: (u32, u32)| {
            let mut j = p.r.s.partition_point(|&v| v < x - p.odds.reach);
            while j < m && p.r.s[j] <= x + p.odds.reach {
                offer(j, odds + worth(j, x), from);
                j += 1;
            }
        };
        let had = lead.map(|l| (l.0 - rest(i - l.1 - 1), (l.1 as u32, l.2), l.3));
        if let Some(l) = had {
            go(here + l.2, l.0, l.1);
        }
        let gap = if i == 0 { 0.0 } else { price((p.t.s[i] - p.t.e[i - 1]) * rate) + 4.0 };
        for &o in starts {
            let leap = had.map_or(f64::MIN, |l| l.0 - gap - 1.5 * far(l.2, o));
            go(here + o, first.max(leap), if first >= leap { NONE } else { had.unwrap().1 });
        }
        let mut now: Vec<Step> = seen.iter().map(|&j| { let b = best[j]; best[j] = (f64::MIN, NONE); Step { j: j as u32, odds: b.0, from: b.1 } }).collect();
        now.sort_by(|a, b| b.odds.total_cmp(&a.odds));
        now.truncate(24);
        if let Some(b) = now.first() {
            if had.map_or(true, |l| b.odds > l.0) {
                lead = Some((b.odds, i, 0, p.r.s[b.j as usize] - here));
            }
        }
        at.push(now);
    }
    let mut out = Vec::new();
    let mut w = lead.map_or(NONE, |l| (l.1 as u32, l.2));
    while w != NONE {
        let s = at[w.0 as usize][w.1 as usize];
        out.push((w.0 as usize, s.j as usize));
        w = s.from;
    }
    out.reverse();
    out
}

fn middle(v: &mut [f64]) -> f64 {
    v.sort_by(|a, b| a.total_cmp(b));
    v[v.len() / 2]
}

/// The offsets along the subtitle by the pairs [follow] found: at each pair the middle of its neighbours.
fn bend(p: &Pairs, rate: f64, pairs: &[(usize, usize)]) -> Vec<(f64, f64)> {
    let d: Vec<f64> = pairs.iter().map(|&(i, j)| p.r.s[j] - p.t.s[i] * rate).collect();
    (0..d.len())
        .map(|k| {
            let mut w = d[k.saturating_sub(4)..(k + 5).min(d.len())].to_vec();
            (p.t.s[pairs[k].0], middle(&mut w))
        })
        .collect()
}

/// Where a time of the subtitle goes by a bend.
fn along(bend: &[(f64, f64)], t: f64) -> f64 {
    let k = bend.partition_point(|x| x.0 <= t);
    if k == 0 {
        return bend[0].1;
    }
    if k == bend.len() {
        return bend[k - 1].1;
    }
    let (a, b) = (bend[k - 1], bend[k]);
    // a leap is a leap: no line is stretched over it
    if (b.1 - a.1).abs() > 1500.0 {
        return if t - a.0 < b.0 - t { a.1 } else { b.1 };
    }
    a.1 + (b.1 - a.1) * (t - a.0) / (b.0 - a.0).max(1.0)
}

/// How exactly the two were timed alike, seen from the answer; then the answer once more with it.
fn closer(p: &mut Pairs, mut best: Found, reach: f64, opt: &Options) -> Found {
    for _ in 0..2 {
        let (mut near, mut all) = (0.0, 0.0);
        for &(a, b, d) in &best.parts {
            for i in a..b {
                let x = best.at(d, p.t.s[i]);
                if let (_, Some(j)) = p.line_with(i, x, best.rate) {
                    all += 1.0;
                    if (p.r.s[j] - x).abs() < 40.0 {
                        near += 1.0;
                    }
                }
            }
        }
        if all < 20.0 {
            break;
        }
        p.odds.set(((near / all - 0.10) / 0.9f64).clamp(0.05, 0.93));
        let mut c: Vec<(f64, f64)> = places(p, best.rate, reach, false).0;
        c.extend(best.parts.iter().map(|x| (x.2, 1e4)));
        if let Some(f) = at_rate(p, best.rate, c, opt.parts) {
            best = f;
        }
        // a rate a hair away from the standard ones
        if opt.rates {
            if let Some(s) = slope(p, &best) {
                let long = p.t.s[p.t.s.len() - 1] - p.t.s[0];
                if (s * long).abs() > 60.0 && s.abs() < 0.004 {
                    let rate = best.rate * (1.0 + s);
                    let c = places(p, rate, reach, false).0;
                    if let Some(f) = at_rate(p, rate, c, opt.parts) {
                        if f.odds > best.odds + 6.0 {
                            best = f;
                        }
                    }
                }
            }
        }
    }
    best
}

/// The subtitle followed line by line: one that runs at a speed of its own gets that speed and is done again; one timed by
/// hand keeps its bend. Null when the parts it had are as good.
fn wander(p: &mut Pairs, had: Option<&Found>, starts: &[(f64, f64)], reach: f64, opt: &Options, loose: bool) -> Option<Found> {
    let fit = |p: &mut Pairs| if loose { p.odds.loose() } else { p.odds.set(0.12) };
    let rate = had.map_or(1.0, |h| if (h.rate - 1.0).abs() < 0.002 { 1.0 } else { h.rate });
    fit(p);
    let mut from: Vec<(f64, f64)> = if rate == 1.0 { starts.to_vec() } else { let (mut c, _, w) = places(p, rate, reach, false); c.extend(w); c };
    if let Some(h) = had {
        from.extend(h.parts.iter().map(|x| (x.2, 1e3)));
    }
    let from = gather(from, 400.0, 120);
    let pairs = follow(p, rate, &from);
    if pairs.len() * 3 < p.t.s.len() || pairs.len() < 20 {
        return None;
    }
    let b = bend(p, rate, &pairs);
    // the odds of an answer whichever way it was found, less what its freedom costs
    let judge = |p: &Pairs, f: &mut Found| -> f64 {
        let (o, awake) = tally(p, f.rate, &f.places(p));
        f.awake = awake;
        o - if f.bend.is_empty() { 9.0 * (f.parts.len() - 1) as f64 } else { 12.0 + p.t.s.len() as f64 / 8.0 }
    };
    let whole = |rate: f64, b: Vec<(f64, f64)>| {
        // where it leaps, only to say so
        let mut parts = Vec::new();
        let mut a = 0;
        let mut last = along(&b, p.t.s[0]);
        for i in 1..p.t.s.len() {
            let d = along(&b, p.t.s[i]);
            if (d - last).abs() > 1500.0 {
                parts.push((a, i, last));
                a = i;
            }
            last = d;
        }
        parts.push((a, p.t.s.len(), last));
        Found { rate, odds: 0.0, parts, bend: b, awake: vec![true; p.t.s.len()] }
    };
    let mut best: Option<(f64, Found)> = had.map(|h| {
        let mut f = Found { rate: h.rate, odds: h.odds, parts: h.parts.clone(), bend: vec![], awake: h.awake.clone() };
        (judge(p, &mut f), f)
    });
    let mut changed = false;
    let mut f = whole(rate, b.clone());
    let o = judge(p, &mut f);
    if best.as_ref().map_or(o > 0.0, |x| o > x.0) {
        best = Some((o, f));
        changed = true;
    }
    // does it run at a speed of its own? the slope between points a quarter of it apart
    if opt.rates && b.len() > 40 {
        let q = b.len() / 4;
        let mut s: Vec<f64> = (0..b.len() - q).map(|k| (b[k + q].1 - b[k].1) / (b[k + q].0 - b[k].0).max(1.0)).collect();
        let slope = middle(&mut s);
        let long = p.t.s[p.t.s.len() - 1] - p.t.s[0];
        if (slope * long).abs() > 400.0 && slope.abs() < 0.15 {
            let r2 = rate * (1.0 + slope);
            let mut c = places(p, r2, reach, false).0;
            c.extend(b.iter().step_by(10).map(|x| (x.1 - x.0 * rate * slope, 1.0)));
            if let Some(f) = at_rate(p, r2, c, opt.parts) {
                let mut f = closer(p, f, reach, opt);
                fit(p);
                let o = judge(p, &mut f);
                if best.as_ref().map_or(true, |x| o > x.0) {
                    best = Some((o, f));
                    changed = true;
                }
            }
        }
    }
    if changed { best.map(|x| x.1) } else { None }
}

pub fn sync(reference: &[Line], subtitle: &[Line], opt: &Options, tell: &dyn Fn(f32) -> bool) -> Option<Answer> {
    let (r, t) = (side(reference), side(subtitle));
    if r.s.len() < 5 || t.s.len() < 5 {
        return None;
    }
    let mut p = Pairs::new(&r, &t);
    let reach = if opt.reach > 0 { opt.reach as f64 } else { f64::MAX };
    let rates: &[f64] = if opt.rates { &RATES } else { &RATES[..1] };
    // every rate: how well some of the stretches fit, each on its own; the likeliest rates in full
    let mut tried: Vec<(f64, f64)> = if rates.len() == 1 { vec![(1.0, 0.0)] } else {
        side_by_side(rates, &|part| tell(0.5 * part), &|&rate| (rate, places(&p, rate, reach, true).1))?
    };
    tried.sort_by(|a, b| b.1.total_cmp(&a.1));
    tried.truncate(3);
    if !tried.iter().any(|x| x.0 == 1.0) {
        tried.push((1.0, 0.0));
    }
    let mut best: Option<Found> = None;
    let mut starts: Vec<(f64, f64)> = Vec::new();
    for how in 0..3 {
        match how {
            0 => p.odds.set(0.45),
            1 => p.odds.set(0.08),
            _ => p.odds.loose(),
        }
        if how == 2 {
            // nothing holds: any rate may do, seen loosely
            let more = rates.iter().filter(|r| tried.iter().all(|t| t.0 != **r)).map(|&r| (r, places(&p, r, reach, true).1)).max_by(|a, b| a.1.total_cmp(&b.1));
            tried.extend(more);
        }
        let each = side_by_side(&tried, &|part| tell(0.5 + 0.12 * (how as f32 + part)), &|x| {
            let (c, _, w) = places(&p, x.0, reach, false);
            let from: Vec<(f64, f64)> = if x.0 == 1.0 { c.iter().chain(&w).copied().collect() } else { vec![] };
            (from, at_rate(&p, x.0, c, opt.parts))
        })?;
        for (from, f) in each {
            starts.extend(from);
            if let Some(f) = f {
                if best.as_ref().map_or(true, |b| f.odds > b.odds) {
                    best = Some(f);
                }
            }
        }
        // timed on one another, or well enough: no need to look more loosely
        if best.as_ref().map_or(false, |b| b.share(&p) > if how == 0 { 0.6 } else { 0.3 }) {
            break;
        }
    }
    let loose = p.odds.reach > NEAR_MS;
    if let (Some(b), false) = (&best, loose) {
        let b = Found { rate: b.rate, odds: b.odds, parts: b.parts.clone(), bend: vec![], awake: b.awake.clone() };
        best = Some(closer(&mut p, b, reach, opt));
    }
    // no offset holds for long
    let torn = |b: &Found| b.parts.len() >= 8 && t.s.len() / b.parts.len() < 70;
    if opt.parts && best.as_ref().map_or(true, |b| b.share(&p) < 0.72 || torn(b)) {
        if !tell(0.9) {
            return None;
        }
        if let Some(f) = wander(&mut p, best.as_ref(), &starts, reach, opt, loose) {
            best = Some(f);
        }
    }
    let best = best?;
    tell(1.0);
    Some(answer(&p, subtitle, best))
}

/// How far a line's beginning or end may be from its partner's to be taken as the same one, in milliseconds.
const NEAR_EDGE: i64 = 600;

/// The lines' times once moved, their edges set on their partners' edges. Two lines may share a partner, and one may have two:
/// an edge goes only to the edge nearest to it, and only once; no line comes to overlap the next one by it, or gets too short.
fn edges(p: &Pairs, order: &[usize], times: &[(i64, i64)], partner: &[i32], place: &[usize]) -> Vec<(i64, i64)> {
    let mut out = times.to_vec();
    let nearest = |v: &[f64], from: usize, to: usize, x: i64| (from..to.min(v.len())).min_by(|&a, &b| (v[a] - x as f64).abs().total_cmp(&(v[b] - x as f64).abs()));
    let mut had = (usize::MAX, usize::MAX);
    for &i in order {
        if partner[i] < 0 {
            continue;
        }
        let (j, (s, e)) = (place[i], times[i]);
        let first = nearest(&p.r.s, j.saturating_sub(1), j + 2, s).filter(|&k| k == j && (p.r.s[k] as i64 - s).abs() <= NEAR_EDGE && k != had.0);
        // the last of the reference's lines that begin before this one ends
        let end = p.r.s.partition_point(|&x| x < e as f64 - 150.0).max(j + 1);
        let last = nearest(&p.r.e, j, end, e).filter(|&k| (p.r.e[k] as i64 - e).abs() <= NEAR_EDGE && k != had.1);
        let a = first.map_or(s, |k| p.r.s[k] as i64);
        let b = last.map_or(if last.is_none() && first.is_some() { a + (e - s) } else { e }, |k| p.r.e[k] as i64);
        if b - a >= ((e - s) / 2).min(500) {
            out[i] = (a, b);
            had = (first.unwrap_or(had.0), last.unwrap_or(had.1));
        }
    }
    for w in order.windows(2) {
        let (i, k) = (w[0], w[1]);
        if times[i].1 <= times[k].0 && out[i].1 > out[k].0 {
            if out[k].0 - out[i].0 >= ((times[i].1 - times[i].0) / 2).min(500) {
                out[i].1 = out[k].0;
            } else {
                out[i] = times[i];
                out[k].0 = out[k].0.max(times[k].0);
            }
        }
    }
    out
}

fn answer(p: &Pairs, subtitle: &[Line], f: Found) -> Answer {
    let t = p.t;
    let (whole, awake) = tally(p, f.rate, &f.places(p));
    let mut partner = vec![-1i32; subtitle.len()];
    let mut place = vec![0usize; subtitle.len()];
    let mut parts = Vec::new();
    let mut offs: Vec<f64> = Vec::new();
    let (mut found, mut odds) = (0, 0.0);
    // every line in the order of the starts, those that do not count as well
    let mut order: Vec<usize> = (0..subtitle.len()).collect();
    order.sort_by_key(|&i| (subtitle[i].start, subtitle[i].end));
    let mut rank = vec![0usize; subtitle.len()];
    for (k, &i) in order.iter().enumerate() {
        rank[i] = k;
    }
    for (k, &(a, b, d)) in f.parts.iter().enumerate() {
        let (mut got, mut o) = (0, 0.0);
        for i in a..b {
            if !awake[i] {
                continue;
            }
            let x = f.at(d, t.s[i]);
            let (s, who) = p.line_with(i, x, f.rate);
            o += s;
            if let Some(j) = who {
                got += 1;
                partner[t.at[i]] = p.r.at[j] as i32;
                place[t.at[i]] = j;
                offs.push((p.r.s[j] - x).abs());
            }
        }
        found += got;
        odds += o;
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
            let e = (x + (subtitle[i].end - subtitle[i].start) as f64 * f.rate).round() as i64;
            times[i] = (s, e.max(s));
        }
    }
    offs.sort_by(|a, b| a.total_cmp(b));
    let counted = t.s.len();
    let lacking = awake.iter().filter(|x| !**x).count();
    let _ = odds;
    let odds = whole - 9.0 * (parts.len() - 1) as f64 - if f.bend.is_empty() { 0.0 } else { counted as f64 / 8.0 };
    // what two files that have nothing to do with one another reach grows with their lines, as there is more to choose from;
    // measured on right pairs of films and wrong ones, whole, and with only a piece of either
    let (n, share) = (counted as f64, found as f64 / (counted as f64).max(1.0));
    let trust = if odds >= 60.0 + 0.25 * n && share >= 0.28 {
        Trust::Sure
    } else if odds >= 25.0 + 0.1 * n && share >= 0.1 {
        Trust::Look
    } else {
        Trust::Nothing
    };
    let exact = edges(p, &order, &times, &partner, &place);
    Answer { rate: f.rate, parts, partner, times, exact, trust, counted, found, lacking, odds, off: offs.get(offs.len() / 2).copied().unwrap_or(0.0), bent: !f.bend.is_empty() }
}
