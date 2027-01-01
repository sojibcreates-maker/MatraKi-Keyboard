/* MatraKi Live Studio — offline Bangla voice (tinyasr, WebAssembly, one thread).
   Based on the tinyasr web demo (https://github.com/dkaraush/tinyasr, commit 388ffb2, web/index.html), Apache-2.0.
   Models: TelegramMessenger/TinyASR (Apache-2.0; trained on YODAS, CC BY 3.0); VAD: Silero VAD (MIT).
   Messages in:  {type:"init", wasmUrls:[relaxed, plain], files:{model, vad, para}, cache}
                 {type:"start", lang} · {type:"audio", x:Float32Array 16 kHz} · {type:"stop"}
                 {type:"file", x:Float32Array 16 kHz, lang}  (whole clip at once, used by the self-test)
   Messages out: {type:"progress", got, total} · {type:"ready", ms} · {type:"events", ev} · {type:"stopped"}
                 {type:"filedone", rtf} · {type:"error", text} */
"use strict";
let x = null, MEM = null, M = 0, S = 0;
const mem = () => new Uint8Array(MEM.buffer);
function str(p) { if (!p) return null; const m = mem(); let e = p; while (m[e]) e++; return new TextDecoder().decode(m.slice(p, e)); }
function put(b) { const p = x.tinyasr_alloc(b.length); mem().set(b, p); return [p, b.length]; }
function cstr(s) { return put(new TextEncoder().encode(s + "\0")); }
function free([p, n]) { x.tinyasr_dealloc(p, n); }
function withPcm(a, f) {
  const p = x.tinyasr_alloc(a.length * 4);
  new Float32Array(MEM.buffer, p, a.length).set(a);
  try { return f(p); } finally { x.tinyasr_dealloc(p, a.length * 4); }
}
async function gunzip(buf) {
  const b = new Uint8Array(buf, 0, Math.min(2, buf.byteLength));
  if (b[0] !== 0x1f || b[1] !== 0x8b) return buf;
  return new Response(new Blob([buf]).stream().pipeThrough(new DecompressionStream("gzip"))).arrayBuffer();
}
// a file from the cache, else downloaded (with progress for the big one) and put in the cache
async function getFile(url, cacheName, prog) {
  let cache = null;
  try { cache = await caches.open(cacheName); } catch (e) {}
  if (cache) { const hit = await cache.match(url); if (hit) return gunzip(await hit.arrayBuffer()); }
  const r = await fetch(url, { mode: "cors" });
  if (!r.ok) throw new Error(url.split("/").pop() + ": HTTP " + r.status);
  const total = +r.headers.get("content-length") || 0, rd = r.body.getReader(), parts = [];
  let got = 0, last = 0;
  for (;;) {
    const { done, value } = await rd.read(); if (done) break;
    parts.push(value); got += value.length;
    if (prog && performance.now() - last > 120) { last = performance.now(); prog(got, total); }
  }
  if (prog) prog(got, total || got);
  const blob = new Blob(parts);
  if (cache) { try { await cache.put(url, new Response(blob, { headers: { "content-type": "application/gzip" } })); } catch (e) {} }
  return gunzip(await blob.arrayBuffer());
}
async function instantiate(urls) {
  const now = () => performance.now() / 1000;
  for (const u of urls) {
    try {
      const r = await fetch(u); if (!r.ok) continue;
      const b = await r.arrayBuffer();
      if (!WebAssembly.validate(b)) continue;   // relaxed SIMD not in this browser: the plain build
      const ex = (await WebAssembly.instantiate(b, { env: { now } })).instance.exports;
      MEM = ex.memory; return ex;
    } catch (e) {}
  }
  throw new Error("WebAssembly SIMD is not supported in this browser");
}
function create(make, lang) {
  const l = cstr(lang || "bn"), err = x.tinyasr_alloc(512);
  mem()[err] = 0;
  const p = make(l[0], err, 512), e = str(err);
  free(l); x.tinyasr_dealloc(err, 512);
  if (!p) throw new Error(e || "could not start recognition");
  return p;
}
function stop() {
  if (!S) return;
  postMessage({ type: "events", ev: JSON.parse(str(x.tinyasr_session_finish(S))) });
  x.tinyasr_session_free(S); S = 0;
}
onmessage = async ev => {
  const m = ev.data;
  try {
    if (m.type === "init") {
      const t = performance.now(), f = m.files;
      const [, vad, para, model] = await Promise.all([
        instantiate(m.wasmUrls).then(e => { x = e; }),
        getFile(f.vad, m.cache), getFile(f.para, m.cache).catch(() => null),
        getFile(f.model, m.cache, (got, total) => postMessage({ type: "progress", got, total })),
      ]);
      postMessage({ type: "loading" });
      const a = put(new Uint8Array(model)), v = put(new Uint8Array(vad)), err = x.tinyasr_alloc(256);
      M = x.tinyasr_load(a[0], a[1], v[0], v[1], err, 256);
      free(a); free(v);
      const e = str(err); x.tinyasr_dealloc(err, 256);
      if (!M) throw new Error(e || "could not load the model");
      if (para) { const pb = put(new Uint8Array(para)), pe = x.tinyasr_alloc(256); x.tinyasr_set_para(M, pb[0], pb[1], pe, 256); free(pb); x.tinyasr_dealloc(pe, 256); }
      postMessage({ type: "ready", ms: performance.now() - t });
    } else if (m.type === "start") {
      stop();
      S = create((l, err, n) => x.tinyasr_session_new(M, l, x.tinyasr_clock(), 1, 0, err, n), m.lang);
    } else if (m.type === "audio") {
      if (S) postMessage({ type: "events", ev: JSON.parse(str(withPcm(m.x, p => x.tinyasr_session_push(S, p, m.x.length)))) });
    } else if (m.type === "stop") {
      stop(); postMessage({ type: "stopped" });
    } else if (m.type === "file") {
      stop();
      const t = performance.now(), sec = m.x.length / 16000;
      const f = create((l, err, n) => x.tinyasr_file_new(M, l, 1, err, n), m.lang);
      const drain = () => { for (let r; (r = x.tinyasr_file_next(f));) postMessage({ type: "events", ev: [{ type: "commit", words: JSON.parse(str(r)) }] }); };
      for (let off = 0; off < m.x.length; off += 80000) {
        const ch = m.x.subarray(off, Math.min(off + 80000, m.x.length));
        withPcm(ch, p => x.tinyasr_file_push(f, p, ch.length)); drain();
      }
      x.tinyasr_file_finish(f); drain(); x.tinyasr_file_free(f);
      postMessage({ type: "filedone", rtf: (performance.now() - t) / 1000 / sec });
    }
  } catch (err) { postMessage({ type: "error", text: String(err && err.message || err) }); }
};
