import Foundation
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif
#if canImport(Compression)
import Compression
#endif

/// Offline voice typing (tinyasr, https://github.com/dkaraush/tinyasr, Apache-2.0): the pieces that need no C library,
/// so `swift test` checks them. The recognizer itself is linked only into the container app (TinyASR.xcframework).
public enum OfflineASR {
    /// One file of the Bangla model, pinned to a Hugging Face revision: the .gz we download and the file it unpacks to.
    public struct ModelFile: Equatable {
        public let name: String          // file name on disk (unpacked)
        public let url: URL              // pinned .gz
        public let gzSize: Int64
        public let gzSHA256: String
        public let size: Int64           // unpacked
        public let sha256: String        // unpacked
    }

    /// Hugging Face TelegramMessenger/TinyASR at revision 0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239 (2026-12-29); read by
    /// tinyasr 388ffb2 (library version 10). Same pin as the Android, desktop and web builds of MatraKi.
    public static let revision = "0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239"
    static let base = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/" + revision + "/models/"
    public static let bangla = ModelFile(name: "bn.tzf", url: URL(string: base + "bn.tzf.gz")!,
        gzSize: 35_834_382, gzSHA256: "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791",
        size: 40_115_488, sha256: "4ffebaba81f6b29ea4a17e36c7027469b582ef53bd813c640176db3418bb8d04")
    public static let vad = ModelFile(name: "silero_vad.onnx", url: URL(string: base + "silero_vad.onnx.gz")!,
        gzSize: 1_936_861, gzSHA256: "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
        size: 2_204_103, sha256: "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31")
    public static let files = [bangla, vad]
    public static var downloadBytes: Int64 { files.reduce(0) { $0 + $1.gzSize } }
    public static var diskBytes: Int64 { files.reduce(0) { $0 + $1.size } }

    public enum Failure: Error, Equatable {
        case badSize(String), badHash(String), notGzip, inflate, io
        public var bn: String {
            switch self {
            case .badSize, .badHash: return "নামানো ফাইল মেলেনি (আকার/SHA-256) — আবার চেষ্টা করুন"
            case .notGzip, .inflate: return "মডেল খোলা গেল না — আবার নামান"
            case .io: return "ফোনে জায়গা নেই বা ফাইল লেখা গেল না"
            }
        }
    }

    // MARK: hashing

    /// SHA-256 of a file, read in 1 MiB pieces.
    public static func sha256(of url: URL) -> String? {
        guard let h = FileHandle(forReadingAtPath: url.path) else { return nil }
        defer { try? h.close() }
        var hasher = SHA256()
        while true {
            let d = h.readData(ofLength: 1 << 20)
            if d.isEmpty { break }
            hasher.update(data: d)
        }
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }

    public static func fileSize(_ url: URL) -> Int64 {
        ((try? FileManager.default.attributesOfItem(atPath: url.path))?[.size] as? NSNumber)?.int64Value ?? -1
    }

    /// True when every unpacked file is in `dir` with its expected size (the full hash was checked when it was saved).
    public static func installed(in dir: URL) -> Bool {
        files.allSatisfy { fileSize(dir.appendingPathComponent($0.name)) == $0.size }
    }

    // MARK: gzip

    /// Where the DEFLATE data of a gzip member starts (RFC 1952 header: magic, CM 8, flags, then the optional fields).
    public static func gzipPayloadOffset(_ h: Data) -> Int? {
        let b = [UInt8](h.prefix(4096))
        guard b.count >= 18, b[0] == 0x1f, b[1] == 0x8b, b[2] == 8 else { return nil }
        let flg = b[3]
        var i = 10
        if flg & 0x04 != 0 { guard i + 2 <= b.count else { return nil }; i += 2 + (Int(b[i]) | (Int(b[i + 1]) << 8)) }  // FEXTRA
        if flg & 0x08 != 0 { while i < b.count && b[i] != 0 { i += 1 }; i += 1 }                                     // FNAME
        if flg & 0x10 != 0 { while i < b.count && b[i] != 0 { i += 1 }; i += 1 }                                     // FCOMMENT
        if flg & 0x02 != 0 { i += 2 }                                                                                 // FHCRC
        return i < b.count ? i : nil
    }

    #if canImport(Compression)
    /// Unpacks a .gz file to `dst`, streaming (never holds the whole model in memory).
    public static func gunzip(_ src: URL, to dst: URL) throws {
        guard let inH = FileHandle(forReadingAtPath: src.path) else { throw Failure.io }
        defer { try? inH.close() }
        guard let off = gzipPayloadOffset(inH.readData(ofLength: 4096)) else { throw Failure.notGzip }
        inH.seek(toFileOffset: UInt64(off))
        FileManager.default.createFile(atPath: dst.path, contents: nil)
        guard let outH = FileHandle(forWritingAtPath: dst.path) else { throw Failure.io }
        defer { try? outH.close() }

        let dummyDst = UnsafeMutablePointer<UInt8>.allocate(capacity: 1)
        let dummySrc = UnsafeMutablePointer<UInt8>.allocate(capacity: 1)
        defer { dummyDst.deallocate(); dummySrc.deallocate() }
        var stream = compression_stream(dst_ptr: dummyDst, dst_size: 0, src_ptr: UnsafePointer(dummySrc), src_size: 0, state: nil)
        guard compression_stream_init(&stream, COMPRESSION_STREAM_DECODE, COMPRESSION_ZLIB) == COMPRESSION_STATUS_OK else { throw Failure.inflate }
        defer { compression_stream_destroy(&stream) }

        let outCap = 1 << 20
        let outBuf = UnsafeMutablePointer<UInt8>.allocate(capacity: outCap)
        defer { outBuf.deallocate() }
        var finished = false
        while !finished {
            let chunk = inH.readData(ofLength: 1 << 20)
            let last = chunk.isEmpty
            try chunk.withUnsafeBytes { (raw: UnsafeRawBufferPointer) in
                let base = raw.bindMemory(to: UInt8.self).baseAddress ?? UnsafePointer(dummySrc)
                stream.src_ptr = base
                stream.src_size = chunk.count
                repeat {
                    stream.dst_ptr = outBuf
                    stream.dst_size = outCap
                    let st = compression_stream_process(&stream, last ? Int32(COMPRESSION_STREAM_FINALIZE.rawValue) : 0)
                    let n = outCap - stream.dst_size
                    if n > 0 { outH.write(Data(bytes: outBuf, count: n)) }
                    if st == COMPRESSION_STATUS_END { finished = true; break }
                    if st == COMPRESSION_STATUS_ERROR { throw Failure.inflate }
                } while stream.src_size > 0 || stream.dst_size == 0
            }
            // the gzip trailer (CRC32 + size) follows the DEFLATE end; we check SHA-256 of the output instead
            if last && !finished { throw Failure.inflate }
        }
    }
    #endif

    /// Checks a downloaded .gz, unpacks it into `dir` (atomically: a temp name, then rename) and checks the result.
    public static func install(_ f: ModelFile, gz: URL, into dir: URL) throws {
        guard fileSize(gz) == f.gzSize else { throw Failure.badSize(f.name) }
        guard sha256(of: gz) == f.gzSHA256 else { throw Failure.badHash(f.name) }
        #if canImport(Compression)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let tmp = dir.appendingPathComponent(f.name + ".part")
        try? FileManager.default.removeItem(at: tmp)
        try gunzip(gz, to: tmp)
        guard fileSize(tmp) == f.size else { try? FileManager.default.removeItem(at: tmp); throw Failure.badSize(f.name) }
        guard sha256(of: tmp) == f.sha256 else { try? FileManager.default.removeItem(at: tmp); throw Failure.badHash(f.name) }
        let final = dir.appendingPathComponent(f.name)
        try? FileManager.default.removeItem(at: final)
        do { try FileManager.default.moveItem(at: tmp, to: final) } catch { throw Failure.io }
        #else
        throw Failure.inflate
        #endif
    }

    // MARK: recognizer events

    public struct Word: Equatable {
        public let text: String
        public let join: Bool
        public init(_ text: String, join: Bool = false) { self.text = text; self.join = join }
    }

    /// Words → text: a space before each word except the first and those marked join (tinyasr's "join": true).
    public static func text(_ ws: [Word]) -> String {
        var s = ""
        for w in ws {
            if !s.isEmpty && !w.join && !w.text.hasPrefix("\n") && !s.hasSuffix("\n") { s += " " }
            s += w.text
        }
        return s
    }

    /// The text of a live session: committed words (final) + the current partial (replaced on every event array).
    public struct Transcript: Equatable {
        public var committed: [Word] = []
        public var partial: [Word] = []
        public init() {}
        public var text: String { OfflineASR.text(committed + partial) }

        /// Applies one JSON event array from tinyasr_session_push / _finish.
        public mutating func apply(_ json: String) {
            guard let d = json.data(using: .utf8),
                  let arr = (try? JSONSerialization.jsonObject(with: d)) as? [[String: Any]] else { return }
            for e in arr {
                switch e["type"] as? String {
                case "commit":
                    committed += words(e["words"]); partial = []
                case "replace":
                    committed = words(e["words"]); partial = []
                case "partial":
                    partial = words(e["open"]) + words(e["tail"])
                default: break   // "eou": nothing to show
                }
            }
        }
        /// At finish: whatever is still partial becomes final.
        public mutating func close() { committed += partial; partial = [] }

        func words(_ any: Any?) -> [Word] {
            ((any as? [[String: Any]]) ?? []).compactMap { w in
                guard let t = w["text"] as? String, !t.isEmpty else { return nil }
                return Word(t, join: (w["join"] as? Bool) ?? false)
            }
        }
    }

    /// Joins a new piece of dictation onto what is already in the box.
    public static func append(_ base: String, _ piece: String) -> String {
        let p = piece.trimmingCharacters(in: .whitespaces)
        if p.isEmpty { return base }
        if base.isEmpty || base.hasSuffix(" ") || base.hasSuffix("\n") { return base + p }
        return base + " " + p
    }

    /// Engine choice, the same three on every MatraKi platform: «অটো» (default: offline when the Bangla model is
    /// downloaded and the language is Bangla, else the online one), «অফলাইন (tinyasr)», «অনলাইন».
    public enum Engine: String, CaseIterable { case auto, offline, online }

    public enum Resolved: Equatable { case tinyasr, online }

    /// Which recognizer runs. The offline model is Bangla only, so English always goes online.
    public static func resolve(_ e: Engine, bangla: Bool, modelReady: Bool) -> Resolved {
        switch e {
        case .online: return .online
        case .auto, .offline: return bangla && modelReady ? .tinyasr : .online
        }
    }

    /// 1.2 keys: ios_voice_mode (auto|offline|online) + ios_voice_online (apple|groq). 1.0/1.1 stored ios_voice_engine
    /// (apple|groq) on every start, so "apple" was just the default → auto; "groq" was a real choice → online + groq.
    public static func migrate(oldEngine: String?) -> (Engine, String) {
        oldEngine == "groq" ? (.online, "groq") : (.auto, "apple")
    }
}
