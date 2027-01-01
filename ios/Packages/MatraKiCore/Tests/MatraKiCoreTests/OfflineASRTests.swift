import XCTest
@testable import MatraKiCore

final class OfflineASRTests: XCTestCase {
    func testPins() {
        XCTAssertEqual(OfflineASR.bangla.url.absoluteString,
                       "https://huggingface.co/TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models/bn.tzf.gz")
        for f in OfflineASR.files { XCTAssertEqual(f.sha256.count, 64); XCTAssertEqual(f.gzSHA256.count, 64) }
        XCTAssertEqual(OfflineASR.downloadBytes, 37_771_243)
    }

    func testGzipHeader() {
        // plain header, FNAME "bn.tzf", FEXTRA of 3 bytes + FCOMMENT
        var h: [UInt8] = [0x1f, 0x8b, 8, 0x08, 0, 0, 0, 0, 0, 3]; h += Array("bn.tzf".utf8) + [0]
        XCTAssertEqual(OfflineASR.gzipPayloadOffset(Data(h + [UInt8](repeating: 1, count: 20))), 17)
        var x: [UInt8] = [0x1f, 0x8b, 8, 0x04 | 0x10, 0, 0, 0, 0, 0, 3, 3, 0, 9, 9, 9]; x += Array("hi".utf8) + [0]
        XCTAssertEqual(OfflineASR.gzipPayloadOffset(Data(x + [UInt8](repeating: 1, count: 20))), 18)
        XCTAssertNil(OfflineASR.gzipPayloadOffset(Data([0x50, 0x4b, 3, 4] + [UInt8](repeating: 0, count: 30))))
    }

    #if canImport(Compression) && os(macOS)
    /// A real gzip file (made by /usr/bin/gzip, with its file name in the header), bigger than one 1 MiB read.
    func testGunzipStreams() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("asrtest-" + UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }
        var bytes = [UInt8](); bytes.reserveCapacity(3_500_000)
        var r: UInt32 = 12345
        while bytes.count < 3_500_000 { r = r &* 1103515245 &+ 12345; bytes.append(UInt8(truncatingIfNeeded: r >> 16) % 40 + 48) }
        let src = dir.appendingPathComponent("m.bin"); try Data(bytes).write(to: src)
        let p = Process(); p.executableURL = URL(fileURLWithPath: "/usr/bin/gzip"); p.arguments = ["-k", "-6", src.path]
        try p.run(); p.waitUntilExit()
        let gz = dir.appendingPathComponent("m.bin.gz")
        XCTAssertTrue(FileManager.default.fileExists(atPath: gz.path))
        let out = dir.appendingPathComponent("out.bin")
        try OfflineASR.gunzip(gz, to: out)
        XCTAssertEqual(OfflineASR.fileSize(out), Int64(bytes.count))
        XCTAssertEqual(OfflineASR.sha256(of: out), OfflineASR.sha256(of: src))

        // install(): wrong size / hash are refused
        let spec = OfflineASR.ModelFile(name: "m.bin", url: URL(string: "https://example.com/m.bin.gz")!,
                                        gzSize: OfflineASR.fileSize(gz), gzSHA256: OfflineASR.sha256(of: gz)!,
                                        size: Int64(bytes.count), sha256: OfflineASR.sha256(of: src)!)
        let inst = dir.appendingPathComponent("inst")
        try OfflineASR.install(spec, gz: gz, into: inst)
        XCTAssertEqual(OfflineASR.sha256(of: inst.appendingPathComponent("m.bin")), spec.sha256)
        let bad = OfflineASR.ModelFile(name: "m.bin", url: spec.url, gzSize: spec.gzSize, gzSHA256: String(repeating: "0", count: 64),
                                       size: spec.size, sha256: spec.sha256)
        XCTAssertThrowsError(try OfflineASR.install(bad, gz: gz, into: inst)) { XCTAssertEqual($0 as? OfflineASR.Failure, .badHash("m.bin")) }
    }
    #endif

    func testTranscriptEvents() {
        var t = OfflineASR.Transcript()
        t.apply(#"[{"type":"partial","open":[{"text":"আমি","start":0.1,"end":0.4}],"tail":[{"text":"বাংলায়","start":0.5,"end":0.9}]}]"#)
        XCTAssertEqual(t.text, "আমি বাংলায়")
        t.apply(#"[{"type":"commit","words":[{"text":"আমি","start":0.1,"end":0.4},{"text":"বাংলায়","start":0.5,"end":0.9},{"text":"গান","start":1,"end":1.2}]},{"type":"eou","at":1.5,"p":0.3}]"#)
        XCTAssertEqual(t.text, "আমি বাংলায় গান")
        t.apply(#"[{"type":"partial","open":[{"text":"গাই","start":1.3,"end":1.5},{"text":"।","start":1.5,"end":1.5,"join":true}],"tail":[]}]"#)
        XCTAssertEqual(t.text, "আমি বাংলায় গান গাই।")
        t.close()
        XCTAssertEqual(t.committed.count, 5); XCTAssertTrue(t.partial.isEmpty)
        t.apply("not json"); t.apply("[]")
        XCTAssertEqual(t.text, "আমি বাংলায় গান গাই।")
        t.apply(#"[{"type":"replace","words":[{"text":"নতুন","start":0,"end":1}]}]"#)
        XCTAssertEqual(t.text, "নতুন")
    }

    func testEngineChoice() {
        XCTAssertEqual(OfflineASR.resolve(.auto, bangla: true, modelReady: true), .tinyasr)
        XCTAssertEqual(OfflineASR.resolve(.auto, bangla: true, modelReady: false), .online)
        XCTAssertEqual(OfflineASR.resolve(.auto, bangla: false, modelReady: true), .online)
        XCTAssertEqual(OfflineASR.resolve(.offline, bangla: true, modelReady: true), .tinyasr)
        XCTAssertEqual(OfflineASR.resolve(.online, bangla: true, modelReady: true), .online)
        XCTAssertEqual(OfflineASR.migrate(oldEngine: nil).0, .auto)
        XCTAssertEqual(OfflineASR.migrate(oldEngine: "apple").0, .auto)
        XCTAssertEqual(OfflineASR.migrate(oldEngine: "groq").0, .online)
        XCTAssertEqual(OfflineASR.migrate(oldEngine: "groq").1, "groq")
        XCTAssertEqual(OfflineASR.append("আমি", " ভালো "), "আমি ভালো")
        XCTAssertEqual(OfflineASR.append("", "ভালো"), "ভালো")
    }
}
