//! JNI entry points for `com.abdulrahman.hardsubocr.core.RustLetters` (raw JNI, no crate).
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
#[no_mangle]
pub unsafe extern "system" fn Java_com_abdulrahman_hardsubocr_core_RustLetters_nativeLetters(
    env: JEnv, _cls: JObj, y: JObj, u: JObj, v: JObj, w: i32, h: i32, step: i32, argb: JObj,
) -> i32 {
    if y.is_null() || u.is_null() || v.is_null() || argb.is_null() || w < 1 || h < 1 || step < 1 {
        return BAD_ARGS;
    }
    let (w, h, step) = (w as usize, h as usize, step as usize);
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
        catch_unwind(AssertUnwindSafe(|| ENGINE.with(|e| e.borrow_mut().run(ys, us, vs, w, h, step, out))))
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
