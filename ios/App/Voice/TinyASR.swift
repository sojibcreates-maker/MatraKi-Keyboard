import Foundation
import AVFoundation
import TinyASRC
import MatraKiCore

// =================================================================== model download
/// The offline Bangla model of tinyasr: downloaded on demand (pinned URL, size + SHA-256 checked, see
/// MatraKiCore/OfflineASR.swift), unpacked into Application Support/tinyasr/<revision>/ (not backed up to iCloud).
final class ModelStore: NSObject, ObservableObject, URLSessionDownloadDelegate {
    static let shared = ModelStore()

    enum State: Equatable {
        case missing, downloading(Double), installing, ready, failed(String)
    }
    @Published var state: State = .missing
    @Published var gotBytes: Int64 = 0

    let dir: URL = {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return base.appendingPathComponent("tinyasr", isDirectory: true).appendingPathComponent(String(OfflineASR.revision.prefix(7)), isDirectory: true)
    }()
    var asrPath: String { dir.appendingPathComponent(OfflineASR.bangla.name).path }
    var vadPath: String { dir.appendingPathComponent(OfflineASR.vad.name).path }
    var ready: Bool { state == .ready }

    private var session: URLSession?
    private var queue: [OfflineASR.ModelFile] = []
    private var current: OfflineASR.ModelFile?
    private var doneBytes: Int64 = 0
    private let work = DispatchQueue(label: "matraki.model", qos: .userInitiated)
    private var waiters: [(Bool) -> Void] = []

    override init() {
        super.init()
        state = OfflineASR.installed(in: dir) ? .ready : .missing
    }

    /// Bytes on disk of the unpacked model (for «মডেল মুছুন»).
    var diskBytes: Int64 { OfflineASR.files.reduce(0) { $0 + max(0, OfflineASR.fileSize(dir.appendingPathComponent($1.name))) } }

    func download(then done: ((Bool) -> Void)? = nil) {
        if let d = done { waiters.append(d) }
        if state == .ready { finish(true); return }
        if case .downloading = state { return }
        if state == .installing { return }
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var v = URLResourceValues(); v.isExcludedFromBackup = true
        var d = dir.deletingLastPathComponent(); try? d.setResourceValues(v)
        queue = OfflineASR.files.filter { OfflineASR.fileSize(dir.appendingPathComponent($0.name)) != $0.size }
        doneBytes = OfflineASR.files.filter { !queue.contains($0) }.reduce(0) { $0 + $1.gzSize }
        gotBytes = doneBytes
        state = .downloading(Double(doneBytes) / Double(OfflineASR.downloadBytes))
        if session == nil {
            let cfg = URLSessionConfiguration.default
            cfg.waitsForConnectivity = false
            cfg.timeoutIntervalForRequest = 60
            session = URLSession(configuration: cfg, delegate: self, delegateQueue: nil)
        }
        next()
    }

    func cancel() {
        session?.invalidateAndCancel(); session = nil; queue = []; current = nil
        DispatchQueue.main.async { self.state = OfflineASR.installed(in: self.dir) ? .ready : .missing; self.finish(false) }
    }

    func delete() {
        OfflineRecognizer.shared.unload()
        try? FileManager.default.removeItem(at: dir)
        state = .missing; gotBytes = 0
    }

    private func next() {
        guard let f = queue.first else {
            DispatchQueue.main.async {
                self.state = OfflineASR.installed(in: self.dir) ? .ready : .failed(OfflineASR.Failure.io.bn)
                self.finish(self.state == .ready)
            }
            return
        }
        queue.removeFirst(); current = f
        session?.downloadTask(with: f.url).resume()
    }

    private func finish(_ ok: Bool) { let w = waiters; waiters = []; w.forEach { $0(ok) } }

    private func fail(_ msg: String) {
        DispatchQueue.main.async { self.queue = []; self.current = nil; self.state = .failed(msg); self.finish(false) }
    }

    // URLSessionDownloadDelegate
    func urlSession(_ s: URLSession, downloadTask: URLSessionDownloadTask, didWriteData _: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite _: Int64) {
        let got = doneBytes + totalBytesWritten
        DispatchQueue.main.async {
            self.gotBytes = got
            if case .downloading = self.state { self.state = .downloading(min(1, Double(got) / Double(OfflineASR.downloadBytes))) }
        }
    }

    func urlSession(_ s: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let f = current else { return }
        if let h = downloadTask.response as? HTTPURLResponse, h.statusCode != 200 { fail("ডাউনলোড হলো না (HTTP \(h.statusCode))"); return }
        // the temp file is gone when this returns: move it first, check + unpack off the delegate queue
        let gz = dir.appendingPathComponent(f.name + ".gz")
        try? FileManager.default.removeItem(at: gz)
        do { try FileManager.default.moveItem(at: location, to: gz) } catch { fail(OfflineASR.Failure.io.bn); return }
        doneBytes += f.gzSize
        let last = queue.isEmpty
        if last { DispatchQueue.main.async { self.state = .installing } }
        work.async {
            do { try OfflineASR.install(f, gz: gz, into: self.dir) }
            catch let e as OfflineASR.Failure { try? FileManager.default.removeItem(at: gz); self.fail(e.bn); return }
            catch { try? FileManager.default.removeItem(at: gz); self.fail(OfflineASR.Failure.io.bn); return }
            try? FileManager.default.removeItem(at: gz)
            self.next()
        }
    }

    func urlSession(_ s: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let e = error as NSError? else { return }
        if e.code == NSURLErrorCancelled { return }
        fail(e.code == NSURLErrorNotConnectedToInternet ? "নেট নেই — মডেল নামাতে একবার নেট লাগে" : "ডাউনলোড থেমে গেল — আবার চেষ্টা করুন")
    }
}

// =================================================================== recognizer
/// tinyasr on the container app's own thread (user-initiated QoS). The models (~120 MB in memory) are loaded on the
/// first use and freed when the voice screen closes or the model is deleted.
final class OfflineRecognizer {
    static let shared = OfflineRecognizer()
    private let q = DispatchQueue(label: "matraki.tinyasr", qos: .userInitiated)
    private var models: OpaquePointer?
    private var session: OpaquePointer?
    private var transcript = OfflineASR.Transcript()
    private let audio = AVAudioEngine()
    private var onText: ((String) -> Void)?
    static let outFormat = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 16000, channels: 1, interleaved: false)!

    /// Performance cores (tinyasr: "the cores of the fastest cluster").
    static var threads: UInt32 {
        var n: Int32 = 0; var sz = MemoryLayout<Int32>.size
        if sysctlbyname("hw.perflevel0.physicalcpu", &n, &sz, nil, 0) == 0, n > 0 { return UInt32(min(n, 4)) }
        return 2
    }

    /// On q. nil or the reason.
    private func load() -> String? {
        if models != nil { return nil }
        let st = ModelStore.shared
        var err = [CChar](repeating: 0, count: 512)
        guard let m = tinyasr_load_file(st.asrPath, st.vadPath, &err, 512) else { return String(cString: err) }
        tinyasr_set_threads(m, Self.threads)
        models = m
        return nil
    }

    private func newSession() -> String? {
        if let e = load() { return e }
        var err = [CChar](repeating: 0, count: 512)
        guard let s = tinyasr_session_new(models, "bn", nil, 0, 0, &err, 512) else { return String(cString: err) }
        session = s; transcript = OfflineASR.Transcript()
        return nil
    }

    private func push(_ pcm: [Float]) {
        guard let s = session, !pcm.isEmpty else { return }
        let ev = pcm.withUnsafeBufferPointer { tinyasr_session_push(s, $0.baseAddress, $0.count) }
        if let ev = ev { transcript.apply(String(cString: ev)) }
    }

    private func finishSession() -> String {
        if let s = session {
            if let ev = tinyasr_session_finish(s) { transcript.apply(String(cString: ev)) }
            transcript.close()
            tinyasr_session_free(s); session = nil
        }
        return transcript.text
    }

    /// Live: microphone → 16 kHz mono → tinyasr. onText gets the whole text of this take (committed + partial).
    func start(onText: @escaping (String) -> Void, onReady: @escaping (String?) -> Void) {
        self.onText = onText
        q.async {
            let e = self.newSession()
            DispatchQueue.main.async {
                if let e = e { onReady(e); return }
                do {
                    let node = self.audio.inputNode
                    let inFmt = node.outputFormat(forBus: 0)
                    guard inFmt.sampleRate > 0, let conv = AVAudioConverter(from: inFmt, to: Self.outFormat) else { onReady("মাইক চালু হলো না"); return }
                    node.installTap(onBus: 0, bufferSize: 4096, format: inFmt) { [weak self] buf, _ in
                        guard let self = self else { return }
                        let pcm = Self.convert(buf, conv, last: false)
                        self.q.async {
                            self.push(pcm)
                            let t = self.transcript.text
                            DispatchQueue.main.async { self.onText?(t) }
                        }
                    }
                    self.audio.prepare(); try self.audio.start()
                    onReady(nil)
                } catch { onReady("মাইক চালু হলো না") }
            }
        }
    }

    func stop(done: @escaping (String) -> Void) {
        if audio.isRunning { audio.stop(); audio.inputNode.removeTap(onBus: 0) }
        q.async {
            let t = self.finishSession()
            DispatchQueue.main.async { self.onText = nil; done(t) }
        }
    }

    func unload() {
        if audio.isRunning { audio.stop(); audio.inputNode.removeTap(onBus: 0) }
        q.async {
            if let s = self.session { tinyasr_session_free(s); self.session = nil }
            if let m = self.models { tinyasr_free(m); self.models = nil }
        }
    }

    /// A recorded file (CI test, -MKASRTest): the same live session path, fed in 100 ms pieces + 1 s of silence.
    func transcribe(file url: URL, done: @escaping (Result<(String, Double), Error>) -> Void) {
        q.async {
            let t0 = Date()
            do {
                if let e = self.newSession() { throw NSError(domain: "tinyasr", code: 1, userInfo: [NSLocalizedDescriptionKey: e]) }
                let f = try AVAudioFile(forReading: url)
                guard let buf = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: AVAudioFrameCount(f.length)) else { throw NSError(domain: "tinyasr", code: 2) }
                try f.read(into: buf)
                guard let conv = AVAudioConverter(from: f.processingFormat, to: Self.outFormat) else { throw NSError(domain: "tinyasr", code: 3) }
                var pcm = Self.convert(buf, conv, last: true)
                pcm += [Float](repeating: 0, count: 16000)
                var i = 0
                while i < pcm.count { self.push(Array(pcm[i..<min(i + 1600, pcm.count)])); i += 1600 }
                let text = self.finishSession()
                let secs = Date().timeIntervalSince(t0)
                DispatchQueue.main.async { done(.success((text, secs))) }
            } catch { DispatchQueue.main.async { done(.failure(error)) } }
        }
    }

    static func convert(_ buf: AVAudioPCMBuffer, _ conv: AVAudioConverter, last: Bool) -> [Float] {
        let cap = AVAudioFrameCount(Double(buf.frameLength) * 16000 / buf.format.sampleRate) + 64
        guard let out = AVAudioPCMBuffer(pcmFormat: outFormat, frameCapacity: cap) else { return [] }
        var given = false
        var err: NSError?
        _ = conv.convert(to: out, error: &err) { _, status in
            if given { status.pointee = last ? .endOfStream : .noDataNow; return nil }
            given = true; status.pointee = .haveData; return buf
        }
        guard out.frameLength > 0, let ch = out.floatChannelData?[0] else { return [] }
        return Array(UnsafeBufferPointer(start: ch, count: Int(out.frameLength)))
    }
}
