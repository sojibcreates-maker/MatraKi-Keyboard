//! Host check of the wrapper: cargo run --release --example transcribe -- bn.tzf silero_vad.onnx test.wav [lang]
//! Reads a 16 kHz mono 16-bit WAV, feeds it in 100 ms chunks like the keyboard does, prints the final text.
use std::time::Instant;

fn main() {
    let a: Vec<String> = std::env::args().collect();
    if a.len() < 4 { eprintln!("usage: transcribe model.tzf vad.onnx audio.wav [lang]"); std::process::exit(2) }
    let wav = std::fs::read(&a[3]).expect("wav");
    assert!(&wav[0..4] == b"RIFF" && &wav[8..12] == b"WAVE", "not a WAV");
    let ch = u16::from_le_bytes([wav[22], wav[23]]);
    let rate = u32::from_le_bytes([wav[24], wav[25], wav[26], wav[27]]);
    let bits = u16::from_le_bytes([wav[34], wav[35]]);
    assert!(ch == 1 && rate == 16000 && bits == 16, "need 16 kHz mono 16-bit, got {ch} ch {rate} Hz {bits} bit");
    let mut i = 12;
    let mut data: &[u8] = &[];
    while i + 8 <= wav.len() {
        let len = u32::from_le_bytes([wav[i + 4], wav[i + 5], wav[i + 6], wav[i + 7]]) as usize;
        if &wav[i..i + 4] == b"data" { data = &wav[i + 8..(i + 8 + len).min(wav.len())]; break }
        i += 8 + len + (len & 1);
    }
    let pcm: Vec<i16> = data.chunks_exact(2).map(|b| i16::from_le_bytes([b[0], b[1]])).collect();
    let t0 = Instant::now();
    let m = matraki_asr::load(&a[1], &a[2], 2);
    assert!(m != 0, "load failed: {}", matraki_asr::last_error());
    eprintln!("tinyasr v{} loaded in {:?}, langs {}", matraki_asr::version(), t0.elapsed(), matraki_asr::langs(m));
    let s = matraki_asr::session_new(m, a.get(4).map(|s| s.as_str()).unwrap_or("bn"), 0, false);
    assert!(s != 0, "session failed: {}", matraki_asr::last_error());
    let t1 = Instant::now();
    let mut partials = 0;
    for c in pcm.chunks(1600) {
        let ev = matraki_asr::push_i16(s, c);
        partials += ev.matches("\"partial\"").count();
        if ev.contains("\"commit\"") { eprintln!("commit: {ev}") }
    }
    let fin = matraki_asr::finish(s);
    let secs = pcm.len() as f64 / 16000.0;
    eprintln!("finish: {fin}");
    eprintln!("audio {secs:.1} s, decode {:?} (RTF {:.3}), partial events {partials}", t1.elapsed(), t1.elapsed().as_secs_f64() / secs);
    matraki_asr::session_free(s);
    matraki_asr::free(m);
}
