//! JNI entry points for `com.abdulrahman.hardsubocr.core.RustLetters`, `RustNet` and `RustSync` (raw JNI, no crate).
//!
//! The Java arrays are read and written in place (Get/ReleasePrimitiveArrayCritical) for the few milliseconds
//! of one frame, with no JNI call in between: no copy of the planes or of the picture. Every size is checked
//! before. A panic (none is expected) is caught here and returned as an error: the app goes on in Kotlin.
//! Each worker thread has its own [Engine] (thread-local), so the workers never share a buffer.

use crate::Engine;
use core::ffi::{c_char, c_void};
use std::cell::RefCell;
use std::ffi::CString;
use std::panic::{catch_unwind, AssertUnwindSafe};

type JEnv = *mut *const *const c_void;
type JObj = *mut c_void;

// indices into the JNINativeInterface function table (jni.h, the same on Android and the JVM)
const NEW_STRING_UTF: usize = 167;
const GET_ARRAY_LENGTH: usize = 171;
const GET_CRITICAL: usize = 222;
const RELEASE_CRITICAL: usize = 223;
const JNI_ABORT: i32 = 2;

/// Results the Kotlin side reads.
const NONE: i32 = 0;
const FOUND: i32 = 1;
const BAD_ARGS: i32 = -1;
const NO_MEMORY: i32 = -3;
const PANIC: i32 = -2;

unsafe fn fun(env: JEnv, index: usize) -> *const c_void {
    *(*env).add(index)
}

unsafe fn array_length(env: JEnv, a: JObj) -> i32 {
    let f: extern "system" fn(JEnv, JObj) -> i32 = core::mem::transmute(fun(env, GET_ARRAY_LENGTH));
    f(env, a)
}

unsafe fn get_critical(env: JEnv, a: JObj) -> *mut c_void {
    let f: extern "system" fn(JEnv, JObj, *mut u8) -> *mut c_void = core::mem::transmute(fun(env, GET_CRITICAL));
    f(env, a, core::ptr::null_mut())
}

unsafe fn release_critical(env: JEnv, a: JObj, p: *mut c_void, mode: i32) {
    let f: extern "system" fn(JEnv, JObj, *mut c_void, i32) = core::mem::transmute(fun(env, RELEASE_CRITICAL));
    f(env, a, p, mode)
}

thread_local! {
    static ENGINE: RefCell<Engine> = RefCell::new(Engine::new());
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustLetters_nativeInfo(env: JEnv, _cls: JObj) -> JObj {
    let s = CString::new(crate::info()).unwrap_or_default();
    let f: extern "system" fn(JEnv, *const c_char) -> JObj = core::mem::transmute(fun(env, NEW_STRING_UTF));
    f(env, s.as_ptr())
}

/// The picture of a w × h area (planes y, u, v as RoiFrame keeps them) every `step` pixels into `argb`
/// (ow × oh), and its letters, kept for [nativeMask] on the same thread. 1: letters, 0: none, < 0: error.
/// `side`: the shorter side of the film's picture, in pixels of `argb`; 0: not known.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustLetters_nativeLetters(
    env: JEnv, _cls: JObj, y: JObj, u: JObj, v: JObj, w: i32, h: i32, step: i32, side: i32, argb: JObj,
) -> i32 {
    if y.is_null() || u.is_null() || v.is_null() || argb.is_null() || w < 1 || h < 1 || step < 1 || !(0..=1 << 16).contains(&side) {
        return BAD_ARGS;
    }
    let (w, h, step, side) = (w as usize, h as usize, step as usize, side as usize);
    let n = match w.checked_mul(h) {
        Some(n) if n <= 1 << 28 => n,
        _ => return BAD_ARGS,
    };
    let (cw, ch) = ((w / 2).max(1), (h / 2).max(1));
    let (ow, oh) = crate::yuv::out_size(w, h, step);
    let (ly, lu, lv, la) = (array_length(env, y), array_length(env, u), array_length(env, v), array_length(env, argb));
    if (ly as usize) < n || (lu as usize) < cw * ch || (lv as usize) < cw * ch || la as usize != ow * oh || ly < 0 || lu < 0 || lv < 0 {
        return BAD_ARGS;
    }
    let py = get_critical(env, y);
    let pu = if py.is_null() { core::ptr::null_mut() } else { get_critical(env, u) };
    let pv = if pu.is_null() { core::ptr::null_mut() } else { get_critical(env, v) };
    let pa = if pv.is_null() { core::ptr::null_mut() } else { get_critical(env, argb) };
    let result = if pa.is_null() {
        NO_MEMORY
    } else {
        let ys = core::slice::from_raw_parts(py as *const u8, ly as usize);
        let us = core::slice::from_raw_parts(pu as *const u8, lu as usize);
        let vs = core::slice::from_raw_parts(pv as *const u8, lv as usize);
        let out = core::slice::from_raw_parts_mut(pa as *mut i32, la as usize);
        catch_unwind(AssertUnwindSafe(|| ENGINE.with(|e| e.borrow_mut().run(ys, us, vs, w, h, step, side, out))))
            .map(|found| if found { FOUND } else { NONE })
            .unwrap_or(PANIC)
    };
    // released in the reverse order; the planes were only read
    if !pa.is_null() { release_critical(env, argb, pa, 0) }
    if !pv.is_null() { release_critical(env, v, pv, JNI_ABORT) }
    if !pu.is_null() { release_critical(env, u, pu, JNI_ABORT) }
    if !py.is_null() { release_critical(env, y, py, JNI_ABORT) }
    result
}

/// The letters mask of this thread's last nativeLetters that found some (ow × oh). 1: written, < 0: none.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustLetters_nativeMask(env: JEnv, _cls: JObj, mask: JObj) -> i32 {
    if mask.is_null() {
        return BAD_ARGS;
    }
    let len = array_length(env, mask);
    if len < 0 {
        return BAD_ARGS;
    }
    let p = get_critical(env, mask);
    if p.is_null() {
        return NO_MEMORY;
    }
    let out = core::slice::from_raw_parts_mut(p as *mut i32, len as usize);
    let r = catch_unwind(AssertUnwindSafe(|| ENGINE.with(|e| e.borrow_mut().mask_into(out))))
        .map(|ok| if ok { FOUND } else { BAD_ARGS })
        .unwrap_or(PANIC);
    release_critical(env, mask, p, 0);
    r
}

// ------------------------------------------------------------------ RustNet (3.0.52): small networks, net.rs

/// The bytes of a Java array, copied: a network runs for a tenth of a second or more, far too long to hold the array.
unsafe fn copied<T: Copy>(env: JEnv, a: JObj, n: usize) -> Option<Vec<T>> {
    if a.is_null() || array_length(env, a) as usize != n {
        return None;
    }
    let p = get_critical(env, a);
    if p.is_null() {
        return None;
    }
    let v = core::slice::from_raw_parts(p as *const T, n).to_vec();
    release_critical(env, a, p, JNI_ABORT);
    Some(v)
}

unsafe fn written<T: Copy>(env: JEnv, a: JObj, v: &[T]) -> bool {
    if a.is_null() || (array_length(env, a) as usize) < v.len() {
        return false;
    }
    let p = get_critical(env, a);
    if p.is_null() {
        return false;
    }
    core::ptr::copy_nonoverlapping(v.as_ptr(), p as *mut T, v.len());
    release_critical(env, a, p, 0);
    true
}

/// A network from the bytes of its file: what the other functions take, never freed (there are two in the app); 0: not one.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeLoad(env: JEnv, _cls: JObj, bytes: JObj) -> i64 {
    if bytes.is_null() {
        return 0;
    }
    let n = array_length(env, bytes) as usize;
    let Some(b) = copied::<u8>(env, bytes, n) else { return 0 };
    match catch_unwind(|| crate::net::Net::load(&b)) {
        Ok(Some(net)) => Box::into_raw(Box::new(net)) as i64,
        _ => 0,
    }
}

/// How much of each pixel of a w × h picture is a letter, tashkeel, outline ([crate::net::shares]). 1: done, < 0: error.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeShares(
    env: JEnv, _cls: JObj, net: i64, argb: JObj, w: i32, h: i32, letters: JObj, marks: JObj, outline: JObj,
) -> i32 {
    if net == 0 || w < 1 || h < 1 || w as i64 * h as i64 > 1 << 24 {
        return BAD_ARGS;
    }
    let (w, h) = (w as usize, h as usize);
    let Some(px) = copied::<i32>(env, argb, w * h) else { return BAD_ARGS };
    let net = &*(net as *const crate::net::Net);
    let r = catch_unwind(AssertUnwindSafe(|| {
        let mut o = [vec![0u8; w * h], vec![0u8; w * h], vec![0u8; w * h]];
        let [a, b, c] = &mut o;
        if crate::net::shares(net, &px, w, h, a, b, c) { Some(o) } else { None }
    }));
    match r {
        Ok(Some([a, b, c])) => if written(env, letters, &a) && written(env, marks, &b) && written(env, outline, &c) { FOUND } else { BAD_ARGS },
        Ok(None) => BAD_ARGS,
        Err(_) => PANIC,
    }
}

// ---- the reader of a page's letters (reader.rs) and what it learns of one video's (letters_of.rs)

use crate::language::Language;
use crate::letters_of::{Line, Top};
use crate::reader::{Page, Picture, Reader, Row, Seen};

const NEW_BYTES: usize = 176;
const NEW_FLOATS: usize = 181;
const GET_OBJECT: usize = 173;
const DELETE_LOCAL: usize = 23;

unsafe fn new_array<T: Copy>(env: JEnv, kind: usize, v: &[T]) -> JObj {
    let f: extern "system" fn(JEnv, i32) -> JObj = core::mem::transmute(fun(env, kind));
    let a = f(env, v.len() as i32);
    if a.is_null() || !written(env, a, v) {
        return core::ptr::null_mut();
    }
    a
}

/// What [Reader::see] gives, as the app keeps it: how many rows, how many places each has, what a byte stands for, the bytes.
fn packed(s: &Seen) -> Vec<u8> {
    let mut v = Vec::with_capacity(8 + 4 * s.rows.len() + s.seen.len());
    v.extend_from_slice(&(s.rows.len() as u32).to_le_bytes());
    s.rows.iter().for_each(|n| v.extend_from_slice(&(*n as u32).to_le_bytes()));
    v.extend_from_slice(&s.by.to_le_bytes());
    v.extend_from_slice(&s.seen);
    v
}

fn unpacked(v: &[u8], traits: usize) -> Option<(f32, &[u8])> {
    let u = |i: usize| -> Option<usize> { Some(u32::from_le_bytes(v.get(4 * i..4 * i + 4)?.try_into().ok()?) as usize) };
    let rows = u(0)?;
    if rows > 64 {
        return None;
    }
    let places = (0..rows).map(|i| u(1 + i)).sum::<Option<usize>>()?;
    let at = 4 + 4 * rows;
    let by = f32::from_le_bytes(v.get(at..at + 4)?.try_into().ok()?);
    let seen = &v[at + 4..];
    if places == 0 || seen.len() != places.checked_mul(traits)? || !by.is_finite() { None } else { Some((by, seen)) }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeReader(env: JEnv, _cls: JObj, bytes: JObj) -> i64 {
    if bytes.is_null() {
        return 0;
    }
    let n = array_length(env, bytes) as usize;
    let Some(b) = copied::<u8>(env, bytes, n) else { return 0 };
    match catch_unwind(|| Reader::load(&b)) {
        Ok(Some(r)) => Box::into_raw(Box::new(r)) as i64,
        _ => 0,
    }
}

/// The letters its classes stand for, from class 1 on.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeLetters(env: JEnv, _cls: JObj, reader: i64) -> JObj {
    let s = if reader == 0 { String::new() } else { (*(reader as *const Reader)).letters.clone() };
    let s = CString::new(s).unwrap_or_default();
    let f: extern "system" fn(JEnv, *const c_char) -> JObj = core::mem::transmute(fun(env, NEW_STRING_UTF));
    f(env, s.as_ptr())
}

fn page_of(p: &Option<(Vec<u8>, usize, usize)>) -> Option<Page<'_>> {
    p.as_ref().map(|(v, w, h)| Page { px: v, w: *w, h: *h })
}

/// The rows of a line, cut out of its picture (0xAARRGGBB, w × h) and its two pages, either of which may be missing (a byte a
/// pixel, 0: ink), the letters of the first there is `tall` high: how many, and of each its width and its five planes; null when
/// it has no row of text.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeRows(
    env: JEnv, _cls: JObj, argb: JObj, w: i32, h: i32, net: JObj, nw: i32, nh: i32, shapes: JObj, sw: i32, sh: i32, tall: f32,
) -> JObj {
    let none = core::ptr::null_mut();
    let fits = |w: i32, h: i32| w > 0 && h > 0 && w as i64 * h as i64 <= 1 << 24;
    if argb.is_null() || !fits(w, h) || !net.is_null() && !fits(nw, nh) || !shapes.is_null() && !fits(sw, sh) {
        return none;
    }
    let (w, h) = (w as usize, h as usize);
    let Some(px) = copied::<i32>(env, argb, w * h) else { return none };
    let page = |a: JObj, w: i32, h: i32| if a.is_null() { Some(None) } else { copied::<u8>(env, a, w as usize * h as usize).map(|v| Some((v, w as usize, h as usize))) };
    let (Some(n), Some(s)) = (page(net, nw, nh), page(shapes, sw, sh)) else { return none };
    match catch_unwind(AssertUnwindSafe(|| crate::reader::rows(Picture { px: &px, w, h }, page_of(&n), page_of(&s), tall))) {
        Ok(r) if !r.is_empty() && r.len() <= 64 => {
            let mut v = (r.len() as u32).to_le_bytes().to_vec();
            r.iter().for_each(|r| {
                v.extend_from_slice(&(r.w as u32).to_le_bytes());
                v.extend_from_slice(&r.px);
            });
            new_array(env, NEW_BYTES, &v)
        }
        _ => none,
    }
}

/// What the reader sees of a line's rows (as nativeRows gives them) at its look number `look`; null when none of them is of the subtitle.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeSee(env: JEnv, _cls: JObj, reader: i64, rows: JObj, look: i32) -> JObj {
    let none = core::ptr::null_mut();
    if reader == 0 || rows.is_null() || look < 0 {
        return none;
    }
    let n = array_length(env, rows) as usize;
    let Some(v) = copied::<u8>(env, rows, n) else { return none };
    let r = &*(reader as *const Reader);
    match catch_unwind(AssertUnwindSafe(|| rows_of(&v).and_then(|q| r.see(&q, look as usize)).map(|s| packed(&s)))) {
        Ok(Some(v)) => new_array(env, NEW_BYTES, &v),
        _ => none,
    }
}

/// How far the letters of each of a line's rows (as nativeRows gives them) lean to the right at the top, in hundredths of their height; 0: they stand upright.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeLeans(env: JEnv, _cls: JObj, rows: JObj) -> JObj {
    let none = core::ptr::null_mut();
    if rows.is_null() {
        return none;
    }
    let n = array_length(env, rows) as usize;
    let Some(v) = copied::<u8>(env, rows, n) else { return none };
    match catch_unwind(AssertUnwindSafe(|| rows_of(&v).map(|q| crate::reader::leans_of(&q).iter().map(|l| (l * 100.0).round() as i8 as u8).collect::<Vec<u8>>()))) {
        Ok(Some(o)) => new_array(env, NEW_BYTES, &o),
        _ => none,
    }
}

fn rows_of(v: &[u8]) -> Option<Vec<Row>> {
    let u = |i: usize| -> Option<usize> { Some(u32::from_le_bytes(v.get(i..i + 4)?.try_into().ok()?) as usize) };
    let n = u(0)?;
    let mut at = 4;
    let mut o = Vec::new();
    for _ in 0..n.min(64) {
        let w = u(at)?;
        let many = w.checked_mul(5 * crate::reader::HIGH)?;
        o.push(Row { w, px: v.get(at + 4..(at + 4).checked_add(many)?)?.to_vec() });
        at += 4 + many;
    }
    if at == v.len() { Some(o) } else { None }
}

/// The probability of every class at every place of `seen`, by what the reader learned of a video (`top`), or by the reader as it is (0).
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeSpeak(env: JEnv, _cls: JObj, reader: i64, top: i64, seen: JObj) -> JObj {
    let none = core::ptr::null_mut();
    if reader == 0 || seen.is_null() {
        return none;
    }
    let n = array_length(env, seen) as usize;
    let Some(v) = copied::<u8>(env, seen, n) else { return none };
    let t = if top != 0 { &*(top as *const Top) } else { &(*(reader as *const Reader)).top };
    match catch_unwind(AssertUnwindSafe(|| unpacked(&v, t.traits).map(|(by, s)| t.speak(s, by)))) {
        Ok(Some(p)) => new_array(env, NEW_FLOATS, &p),
        _ => none,
    }
}

/// The reader's last step learned from lines: what was seen of each, and its letters (classes). 0: nothing learned.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeLearn(
    env: JEnv, _cls: JObj, reader: i64, seen: JObj, letters: JObj, steps: i32, batch: i32, rate: f32, keep: f32,
) -> i64 {
    if reader == 0 || seen.is_null() || letters.is_null() || steps < 1 || batch < 1 {
        return 0;
    }
    let n = array_length(env, seen);
    if n < 1 || array_length(env, letters) != n {
        return 0;
    }
    let get: extern "system" fn(JEnv, JObj, i32) -> JObj = core::mem::transmute(fun(env, GET_OBJECT));
    let drop_ref: extern "system" fn(JEnv, JObj) = core::mem::transmute(fun(env, DELETE_LOCAL));
    let top = &(*(reader as *const Reader)).top;
    let mut held: Vec<(Vec<u8>, Vec<u16>)> = Vec::with_capacity(n as usize);
    for i in 0..n {
        let (a, b) = (get(env, seen, i), get(env, letters, i));
        let x = if a.is_null() { None } else { copied::<u8>(env, a, array_length(env, a) as usize) };
        let y = if b.is_null() { None } else { copied::<u16>(env, b, array_length(env, b) as usize) };
        if !a.is_null() { drop_ref(env, a) }
        if !b.is_null() { drop_ref(env, b) }
        let (Some(x), Some(y)) = (x, y) else { return 0 };
        if y.iter().all(|c| *c > 0 && (*c as usize) < top.classes) {
            held.push((x, y));
        }
    }
    let r = catch_unwind(AssertUnwindSafe(|| {
        let lines: Vec<Line> = held.iter().filter_map(|(x, y)| unpacked(x, top.traits).map(|(by, s)| Line { seen: s, by, letters: y })).collect();
        if lines.is_empty() { None } else { Some(top.learn(&lines, steps as usize, batch as usize, rate, keep)) }
    }));
    match r {
        Ok(Some(t)) if t.w.iter().chain(&t.b).all(|v| v.is_finite()) => Box::into_raw(Box::new(t)) as i64,
        _ => 0,
    }
}

/// The network of subtitles' language (language.rs), from the app's own file; 0: none.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeLanguage(env: JEnv, _cls: JObj, bytes: JObj) -> i64 {
    if bytes.is_null() {
        return 0;
    }
    let n = array_length(env, bytes) as usize;
    let Some(b) = copied::<u8>(env, bytes, n) else { return 0 };
    match catch_unwind(|| Language::load(&b)) {
        Ok(Some(l)) => Box::into_raw(Box::new(l)) as i64,
        _ => 0,
    }
}

/// How likely each of the lines is (natural logarithm): their letters one after another, and how many each line has.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeLikely(env: JEnv, _cls: JObj, language: i64, letters: JObj, lengths: JObj) -> JObj {
    let none = core::ptr::null_mut();
    if language == 0 || letters.is_null() || lengths.is_null() {
        return none;
    }
    let (n, m) = (array_length(env, letters) as usize, array_length(env, lengths) as usize);
    let (Some(all), Some(many)) = (copied::<u8>(env, letters, n), copied::<i32>(env, lengths, m)) else { return none };
    if many.iter().any(|k| *k < 0) || many.iter().map(|k| *k as usize).sum::<usize>() != n {
        return none;
    }
    let mut at = 0;
    let lines: Vec<Vec<u8>> = many.iter().map(|k| { at += *k as usize; all[at - *k as usize..at].to_vec() }).collect();
    let l = &*(language as *const Language);
    match catch_unwind(AssertUnwindSafe(|| l.likely(&lines))) {
        Ok(p) => new_array(env, NEW_FLOATS, &p),
        _ => none,
    }
}

/// Lets go of what [nativeLearn] gave.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustNet_nativeForget(_env: JEnv, _cls: JObj, top: i64) {
    if top != 0 {
        drop(Box::from_raw(top as *mut Top));
    }
}

// ------------------------------------------------------------------ RustSync (3.0.54): a subtitle in step with another, or with the sound

use crate::speech::{Ear, Speech};
use crate::sync::{Answer, Options};

const NEW_INTS: usize = 179;
const DIRECT_ADDRESS: usize = 230;

/// The lines of a subtitle as the app gives them: starts, ends, and their texts one after another with the length of each.
unsafe fn lines_of(env: JEnv, starts: JObj, ends: JObj, texts: JObj, lengths: JObj) -> Option<Vec<crate::sync::Line>> {
    if starts.is_null() || ends.is_null() || texts.is_null() || lengths.is_null() {
        return None;
    }
    let n = array_length(env, starts) as usize;
    if n > 200_000 {
        return None;
    }
    let (s, e, l) = (copied::<i32>(env, starts, n)?, copied::<i32>(env, ends, n)?, copied::<i32>(env, lengths, n)?);
    let t = copied::<u8>(env, texts, array_length(env, texts) as usize)?;
    let mut at = 0usize;
    let mut out = Vec::with_capacity(n);
    for i in 0..n {
        let to = at.checked_add(usize::try_from(l[i]).ok()?)?;
        out.push(crate::sync::Line { start: s[i] as i64, end: e[i] as i64, text: String::from_utf8_lossy(t.get(at..to)?).into_owned() });
        at = to;
    }
    Some(out)
}

/// How far the work is and whether it is to stop, in eight bytes of the app's own: a float it reads, a number it writes.
struct Told(*mut u8);

impl Told {
    unsafe fn of(env: JEnv, state: JObj) -> Told {
        if state.is_null() {
            return Told(core::ptr::null_mut());
        }
        let f: extern "system" fn(JEnv, JObj) -> *mut c_void = core::mem::transmute(fun(env, DIRECT_ADDRESS));
        Told(f(env, state) as *mut u8)
    }
    fn go_on(&self, part: f32) -> bool {
        if self.0.is_null() {
            return true;
        }
        unsafe {
            core::ptr::write_volatile(self.0 as *mut f32, part);
            core::ptr::read_volatile(self.0.add(4) as *const i32) == 0
        }
    }
}

/// An answer as numbers: what it is worth, the rate (its 64 bits in two), lines that count, found, lacking, how far off, bent,
/// how many parts; six of each part; then of every line its partner, its two times, and the two set on the partner's edges.
fn numbers(a: &Answer) -> Vec<i32> {
    let r = a.rate.to_bits();
    let small = |v: i64| v.clamp(i32::MIN as i64, i32::MAX as i64) as i32;
    let mut v = vec![a.trust as i32, (r >> 32) as i32, r as i32, a.counted as i32, a.found as i32, a.lacking as i32, a.off.round() as i32, a.bent as i32, a.parts.len() as i32];
    for p in &a.parts {
        v.extend([p.from as i32, p.to as i32, small(p.shift.round() as i64), p.counted as i32, p.found as i32, p.lacking as i32]);
    }
    v.extend(&a.partner);
    for t in [&a.times, &a.exact] {
        for x in t {
            v.extend([small(x.0), small(x.1)]);
        }
    }
    v
}

fn options(how: i32, reach: i32) -> Options {
    Options { rates: how & 1 != 0, parts: how & 2 != 0, reach: reach.max(0) as i64 }
}

/// The subtitle (the second four) in step with the reference (the first four); null: stopped, or nothing to go by.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustSync_nativeSync(
    env: JEnv, _cls: JObj, rs: JObj, re: JObj, rt: JObj, rl: JObj, ts: JObj, te: JObj, tt: JObj, tl: JObj, how: i32, reach: i32, state: JObj,
) -> JObj {
    let none = core::ptr::null_mut();
    let (Some(r), Some(t)) = (lines_of(env, rs, re, rt, rl), lines_of(env, ts, te, tt, tl)) else { return none };
    let told = Told::of(env, state);
    match catch_unwind(AssertUnwindSafe(|| crate::sync::sync(&r, &t, &options(how, reach), &|p| told.go_on(p)).map(|a| numbers(&a)))) {
        Ok(Some(v)) => new_array(env, NEW_INTS, &v),
        _ => none,
    }
}

/// The same with the film's speech as the reference: a byte for every 32 ms, how likely it is that somebody speaks.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustSync_nativeSyncSound(
    env: JEnv, _cls: JObj, said: JObj, ts: JObj, te: JObj, tt: JObj, tl: JObj, how: i32, reach: i32, state: JObj,
) -> JObj {
    let none = core::ptr::null_mut();
    if said.is_null() {
        return none;
    }
    let n = array_length(env, said) as usize;
    let (Some(s), Some(t)) = (copied::<u8>(env, said, n), lines_of(env, ts, te, tt, tl)) else { return none };
    let told = Told::of(env, state);
    match catch_unwind(AssertUnwindSafe(|| crate::sound::sync_sound(&s, &t, &options(how, reach), &|p| told.go_on(p)).map(|a| numbers(&a)))) {
        Ok(Some(v)) => new_array(env, NEW_INTS, &v),
        _ => none,
    }
}

/// Somebody to listen to a film: the network from the bytes of its file, and what it has heard so far. 0: not a network.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustSync_nativeEar(env: JEnv, _cls: JObj, net: JObj) -> i64 {
    if net.is_null() {
        return 0;
    }
    let n = array_length(env, net) as usize;
    let Some(b) = copied::<u8>(env, net, n) else { return 0 };
    match catch_unwind(|| Speech::load(&b)) {
        Ok(Some(s)) => Box::into_raw(Box::new((s, Ear::default()))) as i64,
        _ => 0,
    }
}

/// The next `n` samples of the sound (16 000 a second, one channel). 1: heard, < 0: error.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustSync_nativeHear(env: JEnv, _cls: JObj, ear: i64, sound: JObj, n: i32) -> i32 {
    if ear == 0 || sound.is_null() || n < 0 || n > array_length(env, sound) {
        return BAD_ARGS;
    }
    let Some(x) = copied::<f32>(env, sound, array_length(env, sound) as usize) else { return BAD_ARGS };
    let (net, e) = &mut *(ear as *mut (Speech, Ear));
    catch_unwind(AssertUnwindSafe(|| e.hear(net, &x[..n as usize]))).map(|_| FOUND).unwrap_or(PANIC)
}

/// The sound has ended: a byte for every 32 ms of it, how likely it is that somebody speaks. The ear is gone after this.
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustSync_nativeHeard(env: JEnv, _cls: JObj, ear: i64) -> JObj {
    if ear == 0 {
        return core::ptr::null_mut();
    }
    let mut b = Box::from_raw(ear as *mut (Speech, Ear));
    match catch_unwind(AssertUnwindSafe(|| { let (net, e) = &mut *b; e.done(net); core::mem::take(&mut e.said) })) {
        Ok(v) => new_array(env, NEW_BYTES, &v),
        _ => core::ptr::null_mut(),
    }
}
