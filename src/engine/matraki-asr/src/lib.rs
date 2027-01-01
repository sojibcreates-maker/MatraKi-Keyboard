//! MatraKi desktop: one static library with tinyasr's C API
//! (tinyasr_load_file, tinyasr_session_*, ... from include/tinyasr.h) and a
//! small gzip unpacker for the downloaded model files (*.tzf.gz, *.onnx.gz),
//! because tinyasr reads uncompressed files only.

use std::ffi::{c_char, c_int, CStr};
use std::fs::File;
use std::io::{Read, Write};

// Keep tinyasr's #[no_mangle] C functions in this staticlib.
pub use tinyasr as _tinyasr;
#[cfg(feature = "riti")]
pub use riti as _riti;
#[used]
static KEEP: [unsafe extern "C" fn() -> u32; 1] = [tinyasr_version_ref];
unsafe extern "C" {
    fn tinyasr_version() -> u32;
}
unsafe extern "C" fn tinyasr_version_ref() -> u32 {
    unsafe { tinyasr_version() }
}

fn write_err(err: *mut c_char, len: usize, msg: &str) {
    if err.is_null() || len == 0 {
        return;
    }
    let b = msg.as_bytes();
    let n = b.len().min(len - 1);
    unsafe {
        std::ptr::copy_nonoverlapping(b.as_ptr(), err as *mut u8, n);
        *err.add(n) = 0;
    }
}

fn gunzip(data: &[u8]) -> Result<Vec<u8>, String> {
    // RFC 1952 header
    if data.len() < 18 || data[0] != 0x1f || data[1] != 0x8b || data[2] != 8 {
        return Err("not a gzip file".into());
    }
    let flg = data[3];
    let mut p = 10usize;
    if flg & 4 != 0 {
        if p + 2 > data.len() { return Err("bad gzip header".into()); }
        let xlen = u16::from_le_bytes([data[p], data[p + 1]]) as usize;
        p += 2 + xlen;
    }
    for bit in [8u8, 16u8] {
        if flg & bit != 0 {
            while p < data.len() && data[p] != 0 { p += 1; }
            p += 1;
        }
    }
    if flg & 2 != 0 { p += 2; }
    if p >= data.len() { return Err("bad gzip header".into()); }
    let tail = &data[data.len() - 8..];
    let isize_ = u32::from_le_bytes([tail[4], tail[5], tail[6], tail[7]]) as usize;
    let out = miniz_oxide::inflate::decompress_to_vec_with_limit(&data[p..data.len() - 8], 1usize << 31)
        .map_err(|e| format!("inflate failed: {:?}", e.status))?;
    if out.len() as u32 != isize_ as u32 {
        return Err("gzip size mismatch".into());
    }
    Ok(out)
}

/// Unpack the gzip file at `src` into `dst` (UTF-8 paths). 1 on success,
/// 0 on failure with the reason in `err`.
#[unsafe(no_mangle)]
pub extern "C" fn matraki_asr_gunzip(src: *const c_char, dst: *const c_char, err: *mut c_char, err_len: usize) -> c_int {
    if src.is_null() || dst.is_null() {
        write_err(err, err_len, "null path");
        return 0;
    }
    let (s, d) = unsafe { (CStr::from_ptr(src).to_string_lossy().into_owned(), CStr::from_ptr(dst).to_string_lossy().into_owned()) };
    let r = (|| -> Result<(), String> {
        let mut buf = Vec::new();
        File::open(&s).map_err(|e| format!("open {s}: {e}"))?.read_to_end(&mut buf).map_err(|e| e.to_string())?;
        let out = gunzip(&buf)?;
        let mut f = File::create(&d).map_err(|e| format!("create {d}: {e}"))?;
        f.write_all(&out).map_err(|e| e.to_string())?;
        f.sync_all().ok();
        Ok(())
    })();
    match r {
        Ok(()) => 1,
        Err(e) => { write_err(err, err_len, &e); 0 }
    }
}
