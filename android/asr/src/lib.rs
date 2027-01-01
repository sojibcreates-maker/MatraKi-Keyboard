//! MatraKi Android v4.6: offline voice typing. A thin JNI layer over tinyasr's C API (vendored in
//! android/third_party/tinyasr, Apache-2.0). Kotlin side: com.sojib.matraki.TinyAsrNative (TinyAsr.kt).
//!
//! Handles are raw pointers passed to Kotlin as `long`. Every call catches panics at the boundary, so a recognizer
//! bug turns into an error for the keyboard (which then falls back to the phone's recognizer) instead of a crash.
//! Strings go back to Kotlin as UTF-8 byte arrays (JNI's NewStringUTF is "modified UTF-8").
#![allow(non_snake_case, clippy::missing_safety_doc)]

// linked for its C API (the #[no_mangle] functions declared below); named so rustc keeps the crate in the link
extern crate tinyasr;

use std::ffi::{c_char, c_void, CStr, CString};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::Mutex;
use std::time::Instant;

use jni_sys::{jbyteArray, jclass, jint, jlong, jshortArray, jsize, jstring, JNIEnv, JNI_FALSE};

#[repr(C)]
pub struct Models { _p: [u8; 0] }
#[repr(C)]
pub struct Session { _p: [u8; 0] }

extern "C" {
    fn tinyasr_version() -> u32;
    fn tinyasr_load_file(asr: *const c_char, vad: *const c_char, err: *mut c_char, err_len: usize) -> *mut Models;
    fn tinyasr_free(m: *mut Models);
    fn tinyasr_set_threads(m: *mut Models, threads: u32);
    fn tinyasr_lang_count(m: *const Models) -> u32;
    fn tinyasr_lang(m: *const Models, i: u32) -> *const c_char;
    fn tinyasr_session_new(m: *const Models, lang: *const c_char, clock: Option<extern "C" fn() -> f64>, beam: u32,
                           low_cpu: i32, err: *mut c_char, err_len: usize) -> *mut Session;
    fn tinyasr_session_push(s: *mut Session, pcm: *const f32, n: usize) -> *const c_char;
    fn tinyasr_session_finish(s: *mut Session) -> *const c_char;
    fn tinyasr_session_set_context(s: *mut Session, title: *const c_char, description: *const c_char,
                                   caption: *const c_char, score: f32);
    fn tinyasr_session_free(s: *mut Session);
}

static LAST_ERR: Mutex<String> = Mutex::new(String::new());
fn set_err(e: impl Into<String>) { if let Ok(mut g) = LAST_ERR.lock() { *g = e.into(); } }
pub fn last_error() -> String { LAST_ERR.lock().map(|g| g.clone()).unwrap_or_default() }

static T0: Mutex<Option<Instant>> = Mutex::new(None);
extern "C" fn clock() -> f64 {
    let mut g = match T0.lock() { Ok(g) => g, Err(_) => return 0.0 };
    g.get_or_insert_with(Instant::now).elapsed().as_secs_f64()
}

fn err_text(buf: &[u8]) -> String {
    let n = buf.iter().position(|&b| b == 0).unwrap_or(buf.len());
    String::from_utf8_lossy(&buf[..n]).into_owned()
}

fn guard<T>(fallback: T, f: impl FnOnce() -> T) -> T {
    match catch_unwind(AssertUnwindSafe(f)) {
        Ok(v) => v,
        Err(p) => {
            let msg = p.downcast_ref::<&str>().map(|s| s.to_string())
                .or_else(|| p.downcast_ref::<String>().cloned()).unwrap_or_else(|| "panic".into());
            set_err(format!("tinyasr panic: {msg}"));
            fallback
        }
    }
}

// ------------------------------------------------------------------ plain Rust API (also used by the example)

pub fn version() -> u32 { let _ = tinyasr::version; unsafe { tinyasr_version() } }

/// Loads the recognizer (.tzf, uncompressed) and Silero VAD (.onnx). 0 on failure (see [last_error]).
pub fn load(asr: &str, vad: &str, threads: u32) -> usize {
    let (Ok(a), Ok(v)) = (CString::new(asr), CString::new(vad)) else { set_err("bad path"); return 0 };
    let mut err = [0u8; 512];
    let m = unsafe { tinyasr_load_file(a.as_ptr(), v.as_ptr(), err.as_mut_ptr() as *mut c_char, err.len()) };
    if m.is_null() { set_err(err_text(&err)); return 0; }
    if threads > 1 { unsafe { tinyasr_set_threads(m, threads) } }
    m as usize
}

pub fn free(m: usize) { if m != 0 { unsafe { tinyasr_free(m as *mut Models) } } }

pub fn langs(m: usize) -> String {
    let mut out = Vec::new();
    let mm = m as *const Models;
    for i in 0..unsafe { tinyasr_lang_count(mm) } {
        let p = unsafe { tinyasr_lang(mm, i) };
        if !p.is_null() { out.push(unsafe { CStr::from_ptr(p) }.to_string_lossy().into_owned()) }
    }
    out.join(",")
}

pub fn session_new(m: usize, lang: &str, beam: u32, low_cpu: bool) -> usize {
    if m == 0 { set_err("no model"); return 0; }
    let Ok(l) = CString::new(lang) else { set_err("bad language"); return 0 };
    let mut err = [0u8; 512];
    let s = unsafe { tinyasr_session_new(m as *const Models, l.as_ptr(), Some(clock), beam, low_cpu as i32,
                                         err.as_mut_ptr() as *mut c_char, err.len()) };
    if s.is_null() { set_err(err_text(&err)); return 0; }
    s as usize
}

pub fn session_context(s: usize, words: &str) {
    if s == 0 { return; }
    let Ok(d) = CString::new(words) else { return };
    unsafe { tinyasr_session_set_context(s as *mut Session, std::ptr::null(), d.as_ptr(), std::ptr::null(), 0.0) }
}

fn json(p: *const c_char) -> String {
    if p.is_null() { "[]".into() } else { unsafe { CStr::from_ptr(p) }.to_string_lossy().into_owned() }
}

/// 16-bit PCM (16 kHz mono) in, events JSON out.
pub fn push_i16(s: usize, pcm: &[i16]) -> String {
    if s == 0 { return "[]".into(); }
    let f: Vec<f32> = pcm.iter().map(|&v| v as f32 / 32768.0).collect();
    json(unsafe { tinyasr_session_push(s as *mut Session, f.as_ptr(), f.len()) })
}

pub fn finish(s: usize) -> String {
    if s == 0 { return "[]".into(); }
    json(unsafe { tinyasr_session_finish(s as *mut Session) })
}

pub fn session_free(s: usize) { if s != 0 { unsafe { tinyasr_session_free(s as *mut Session) } } }

/// Android: pins the calling thread to the big cores (cpu_capacity within 90 % of the largest), as tinyasr.h
/// advises; returns how many (0: unknown, nothing pinned). The recognizer's extra threads inherit the affinity.
#[cfg(any(target_os = "android", target_os = "linux"))]
pub fn pin_big_cores() -> u32 {
    let mut caps = Vec::new();
    for n in 0..64 {
        match std::fs::read_to_string(format!("/sys/devices/system/cpu/cpu{n}/cpu_capacity")) {
            Ok(t) => caps.push(t.trim().parse::<u32>().unwrap_or(0)),
            Err(_) => break,
        }
    }
    let max = caps.iter().copied().max().unwrap_or(0);
    if max == 0 { return 0; }
    // cpu_set_t as a 1024-bit mask
    let mut set = [0u64; 16];
    let mut big = 0;
    for (i, &c) in caps.iter().enumerate() {
        if c as u64 * 10 >= max as u64 * 9 { set[i / 64] |= 1u64 << (i % 64); big += 1; }
    }
    extern "C" { fn sched_setaffinity(pid: i32, size: usize, mask: *const c_void) -> i32; }
    if big > 0 && unsafe { sched_setaffinity(0, std::mem::size_of_val(&set), set.as_ptr() as *const c_void) } != 0 { return 0; }
    big
}
#[cfg(not(any(target_os = "android", target_os = "linux")))]
pub fn pin_big_cores() -> u32 { 0 }

// ------------------------------------------------------------------ JNI (class com.sojib.matraki.TinyAsrNative)

unsafe fn jstr(env: *mut JNIEnv, s: jstring) -> String {
    if s.is_null() { return String::new(); }
    let f = **env;
    let p = (f.GetStringUTFChars.unwrap())(env, s, std::ptr::null_mut());
    if p.is_null() { return String::new(); }
    let out = CStr::from_ptr(p).to_string_lossy().into_owned();
    (f.ReleaseStringUTFChars.unwrap())(env, s, p);
    out
}

unsafe fn jbytes(env: *mut JNIEnv, s: &str) -> jbyteArray {
    let f = **env;
    let a = (f.NewByteArray.unwrap())(env, s.len() as jsize);
    if a.is_null() { return a; }
    (f.SetByteArrayRegion.unwrap())(env, a, 0, s.len() as jsize, s.as_ptr() as *const i8);
    a
}

#[no_mangle]
pub extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeVersion(_e: *mut JNIEnv, _c: jclass) -> jint {
    guard(0, || version() as jint)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeLastError(e: *mut JNIEnv, _c: jclass) -> jbyteArray {
    jbytes(e, &last_error())
}

#[no_mangle]
pub extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativePinBigCores(_e: *mut JNIEnv, _c: jclass) -> jint {
    guard(0, || pin_big_cores() as jint)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeLoad(e: *mut JNIEnv, _c: jclass, asr: jstring, vad: jstring, threads: jint) -> jlong {
    let (a, v) = (jstr(e, asr), jstr(e, vad));
    guard(0, || load(&a, &v, threads.max(1) as u32) as jlong)
}

#[no_mangle]
pub extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeFree(_e: *mut JNIEnv, _c: jclass, m: jlong) {
    guard((), || free(m as usize))
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeLangs(e: *mut JNIEnv, _c: jclass, m: jlong) -> jbyteArray {
    let s = guard(String::new(), || langs(m as usize));
    jbytes(e, &s)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeSessionNew(e: *mut JNIEnv, _c: jclass, m: jlong, lang: jstring, beam: jint, low_cpu: jint) -> jlong {
    let l = jstr(e, lang);
    guard(0, || session_new(m as usize, &l, beam.max(0) as u32, low_cpu != 0) as jlong)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeSessionContext(e: *mut JNIEnv, _c: jclass, s: jlong, words: jstring) {
    let w = jstr(e, words);
    guard((), || session_context(s as usize, &w))
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativePush(e: *mut JNIEnv, _c: jclass, s: jlong, pcm: jshortArray, n: jint) -> jbyteArray {
    let f = **e;
    let len = if pcm.is_null() { 0 } else { ((f.GetArrayLength.unwrap())(e, pcm)).min(n.max(0)) };
    let mut buf = vec![0i16; len as usize];
    if len > 0 { (f.GetShortArrayRegion.unwrap())(e, pcm, 0, len, buf.as_mut_ptr()); }
    if (f.ExceptionCheck.unwrap())(e) != JNI_FALSE { return std::ptr::null_mut(); }
    let out = guard(String::from("[]"), || push_i16(s as usize, &buf));
    jbytes(e, &out)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeFinish(e: *mut JNIEnv, _c: jclass, s: jlong) -> jbyteArray {
    let out = guard(String::from("[]"), || finish(s as usize));
    jbytes(e, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_sojib_matraki_TinyAsrNative_nativeSessionFree(_e: *mut JNIEnv, _c: jclass, s: jlong) {
    guard((), || session_free(s as usize))
}
