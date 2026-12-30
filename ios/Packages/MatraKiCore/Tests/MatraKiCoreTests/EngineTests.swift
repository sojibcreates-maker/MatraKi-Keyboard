import XCTest
@testable import MatraKiCore

/// Assets are shared with the Android app (android/app/src/main/assets) — the iOS port reads the same files.
let assets: URL = {
    var u = URL(fileURLWithPath: #filePath)
    for _ in 0..<5 { u.deleteLastPathComponent() } // Tests/MatraKiCoreTests/X.swift -> ios/
    return u.deletingLastPathComponent().appendingPathComponent("android/app/src/main/assets")
}()

final class PhoneticTests: XCTestCase {
    func testConvert() {
        XCTAssertEqual(Phonetic.convert("ami"), "আমি")
        XCTAssertEqual(Phonetic.convert("amra"), "আম্রা") // raw; the dictionary picks আমরা
        XCTAssertEqual(Phonetic.convert("bangla"), "বাংলা")
        XCTAssertEqual(Phonetic.convert("kemon"), "কেমন")
        XCTAssertEqual(Phonetic.convert("ki"), "কি")
        XCTAssertEqual(Phonetic.convert("123"), "১২৩")
        XCTAssertEqual(Phonetic.convert("123", banglaDigits: false), "123")
        XCTAssertEqual(Phonetic.convert("kSh"), "ক্ষ")
    }
    func testSpecial() {
        XCTAssertEqual(Phonetic.special("500tk"), "৳৫০০")
        XCTAssertEqual(Phonetic.special("21she"), "২১শে")
        XCTAssertNil(Phonetic.special("ami"))
    }
    func testSignature() {
        XCTAssertEqual(Phonetic.keyOf(Phonetic.signature("আমি")), "Vm")
        XCTAssertLessThan(Phonetic.distance(Phonetic.signature("আমরা"), Phonetic.signature("আমরা")), 0.01)
    }
}

final class DictTests: XCTestCase {
    static var bn: WordDict = WordDict(words: assets.appendingPathComponent("bn_index.bin"), bigrams: assets.appendingPathComponent("bn_bigrams.bin"), phonetic: true, userURL: nil)
    static var en: WordDict = WordDict(words: assets.appendingPathComponent("en_words.bin"), bigrams: assets.appendingPathComponent("en_bigrams.bin"), phonetic: false, userURL: nil)
    func testLoad() {
        XCTAssertTrue(Self.bn.ready); XCTAssertTrue(Self.bn.bigramsReady)
        XCTAssertGreaterThan(Self.bn.size, 10000)
        XCTAssertTrue(Self.bn.contains("আমি"))
        XCTAssertTrue(Self.en.contains("hello"))
    }
    func testPhoneticLookup() {
        let c = Self.bn.phonetic(Phonetic.convert("khoma"), limit: 5).map { $0.word }
        XCTAssertTrue(c.contains("ক্ষমা"), "\(c)")
        let b = Self.bn.phonetic(Phonetic.convert("bisshas"), limit: 5).map { $0.word }
        XCTAssertTrue(b.contains("বিশ্বাস"), "\(b)")
    }
    func testCompleteAndNext() {
        XCTAssertFalse(Self.bn.complete("বাংলা").isEmpty)
        XCTAssertFalse(Self.bn.next("আমি").isEmpty)
        XCTAssertFalse(Self.en.complete("hel").isEmpty)
        XCTAssertTrue(Self.en.corrections("helo").map { $0.word }.contains("hello"))
        XCTAssertFalse(Self.en.next("thank").isEmpty)
    }
}

func gold(_ name: String) -> [[String]] {
    let u = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("Gold/" + name)
    return (try! String(contentsOf: u, encoding: .utf8)).split(separator: "\n", omittingEmptySubsequences: true).map { $0.split(separator: "\t", omittingEmptySubsequences: false).map(String.init) }
}

/// Golden files written by the Android Kotlin code (Phonetic.kt, Bijoy.kt, TypingEngine.kt) — the Swift port must agree.
final class AndroidParityTests: XCTestCase {
    func testPhoneticGold() {
        var bad = 0
        for r in gold("phonetic_gold.tsv") where r.count == 4 {
            let c = Phonetic.convert(r[0]); let sg = Phonetic.signature(c)
            if c != r[1] || sg != r[2] || Phonetic.keyOf(sg) != r[3] { bad += 1; if bad < 6 { print("PHONETIC", r, c, sg) } }
        }
        XCTAssertEqual(bad, 0)
    }
    func testBijoyGold() {
        var bad = 0
        for r in gold("bijoy_gold.tsv") where r.count == 3 {
            let bj = Bijoy.toBijoy(r[0]); let back = Bijoy.toUnicode(r[1])
            if bj != r[1] || back != r[2] { bad += 1; if bad < 6 { print("BIJOY", r, bj, back) } }
        }
        XCTAssertEqual(bad, 0)
    }
    func testDistanceGold() {
        for r in gold("dist_gold.tsv") where r.count == 4 {
            XCTAssertEqual(Qwerty.distance(r[0], r[1], cap: 9), Float(r[2])!, accuracy: 0.001, "\(r)")
            XCTAssertEqual(Phonetic.distance(Phonetic.signature(Phonetic.convert(r[0])), Phonetic.signature(Phonetic.convert(r[1]))), Float(r[3])!, accuracy: 0.001, "\(r)")
        }
    }
    /// The Kotlin WordDict on the same .bin assets: top phonetic candidates, next words, completions, corrections.
    func testDictionaryGold() {
        let bn = DictTests.bn, en = DictTests.en
        var bad = 0
        for r in gold("dictph_gold.tsv") where r.count == 2 {
            let got = bn.phonetic(Phonetic.convert(r[0]), limit: 9).map { $0.word }.joined(separator: " ")
            if got != r[1] { bad += 1; if bad < 6 { print("DICT", r[0], "android:", r[1], "ios:", got) } }
        }
        XCTAssertEqual(bad, 0)
        for r in gold("next_gold.tsv") where r.count == 2 {
            let d = r[0].unicodeScalars.first!.value < 0x0980 ? en : bn
            XCTAssertEqual(d.next(r[0], limit: 8).joined(separator: " "), r[1], r[0])
        }
        for r in gold("complete_gold.tsv") where r.count == 3 {
            let d = r[0].unicodeScalars.first!.value < 0x0980 ? en : bn
            XCTAssertEqual(d.complete(r[0], limit: 8).map { $0.word }.joined(separator: " "), r[1], r[0])
            XCTAssertEqual(d.corrections(r[0], limit: 4).map { $0.word }.joined(separator: " "), r[2], r[0])
        }
    }
    func testProbhatGold() {
        for r in gold("probhat_gold.tsv") where r.count == 2 {
            XCTAssertEqual(Compose.type(.probhat, splitScalars(r[0])), r[1], "\(r)")
        }
    }
}

final class ToolsTests: XCTestCase {
    func testSecretGold() throws {
        for r in gold("secret_gold.tsv") where r.count == 3 {
            XCTAssertEqual(try SecretBox.open("চ্যাট: " + r[2] + " ✓", pass: r[0]), r[1])
            XCTAssertThrowsError(try SecretBox.open(r[2], pass: "wrong-pass"))
        }
        let row = gold("secret_gold.tsv")[0]
        XCTAssertEqual(try SecretBox.seal(row[1], pass: row[0], salt: Data((0..<16).map { UInt8($0) }), iv: Data((0..<12).map { UInt8(100 + $0) })), row[2])
        let s = try SecretBox.seal("হ্যালো", pass: "abcd"); XCTAssertTrue(SecretBox.isSecret(s)); XCTAssertEqual(try SecretBox.open(s, pass: "abcd"), "হ্যালো")
    }
    func testAesGcm() {
        let k = AesGcm.newKey(); let s = AesGcm.seal(k, "আমার তথ্য")!
        XCTAssertEqual(AesGcm.open(k, s), "আমার তথ্য"); XCTAssertNil(AesGcm.open(AesGcm.newKey(), s))
    }
    func testCalcAndChips() {
        XCTAssertEqual(Smart42.trailingCalc("দাম 12*5="), "60")
        XCTAssertEqual(Smart42.trailingCalc("১২+৩="), "১৫")
        XCTAssertNil(Smart42.trailingCalc("12/5="))
        XCTAssertNil(Smart42.trailingCalc("৫০="))
        XCTAssertEqual(Smart42.emailDomains("mail me at sojib@gm").first?.1, "ail.com")
        XCTAssertEqual(SmartTools.bnWords(1250000), "বারো লক্ষ পঞ্চাশ হাজার")
        XCTAssertEqual(SmartTools.smart("=2^10", bangla: true).first, "১০২৪")
        XCTAssertEqual(SmartTools.unit("5 km", bangla: false), "3.1069 mi")
        XCTAssertEqual(SmartTools.bongabdo(DateComponents(calendar: Calendar(identifier: .gregorian), year: 2026, month: 4, day: 14).date!), "১ বৈশাখ ১৪৩৩ বঙ্গাব্দ")
    }
    func testInfoMatch() {
        let e = [InfoEntry(id: "a", type: .name, label: "নিজের", value: "Md Sojib Hossain"), InfoEntry(id: "b", type: .phone, label: "", value: "+880 1700-000000"),
                 InfoEntry(id: "c", type: .email, label: "", value: "sojib@example.com")]
        XCTAssertEqual(InfoMatch.match(e, committed: "Md ", typed: "Soj", roman: nil, field: .text).first?.entry.id, "a")
        XCTAssertEqual(InfoMatch.match(e, committed: "", typed: "", roman: nil, field: .text).count, 0)
        XCTAssertEqual(InfoMatch.match(e, committed: "017", typed: "", roman: nil, field: .phone).first?.entry.id, "b")
        XCTAssertEqual(InfoMatch.match(e, committed: "", typed: "soj", roman: nil, field: .email).first?.entry.id, "c")
        XCTAssertTrue(InfoMatch.match(e, committed: "", typed: "soj", roman: nil, field: .blocked).isEmpty)
        XCTAssertEqual(InfoMatch.insertText(e[1], .phone), "+8801700000000")
        XCTAssertEqual(InfoMatch.field(keyboardType: 0, contentType: "password", secure: false, privateOn: false), .blocked)
        XCTAssertEqual(InfoMatch.field(keyboardType: 7, contentType: nil, secure: false, privateOn: false), .email)
        XCTAssertEqual(InfoCodec.decode(InfoCodec.encode(e)), e)
    }
    func testClipRules() {
        XCTAssertEqual(ClipKind.of("Your code is 482913"), .code)
        XCTAssertEqual(ClipKind.of("01700000000"), .phone)
        XCTAssertEqual(ClipKind.of("https://example.com/x"), .link)
        XCTAssertEqual(ClipKind.of("sojib@example.com"), .email)
        XCTAssertTrue(ClipGuard.looksSecret("4111 1111 1111 1111"))
        XCTAssertTrue(ClipGuard.looksSecret("aB3$kd93LmQ!x7zP"))
        XCTAssertFalse(ClipGuard.looksSecret("আমি ভাত খাই"))
        var l = ClipSafety.add([], "482913", now: 0)
        l = ClipSafety.add(l, "hello", now: 10)
        XCTAssertEqual(l.map { $0.text }, ["hello", "482913"])
        XCTAssertEqual(ClipSafety.prune(l, now: 11 * 60, expireH: 0, codeMin: 10).map { $0.text }, ["hello"])
        XCTAssertEqual(ClipSafety.add(l, "aB3$kd93LmQ!x7zP", now: 1).count, 2)
    }
    final class Ed: UndoEditor {
        var t = ""
        func textBeforeCursor(_ n: Int) -> String { String(t.suffix(n)) }
        func selectedText() -> String { "" }
        func replaceBefore(_ d: Int, _ ins: String) { t = String(t.dropLast(d)) + ins }
    }
    func testUndo() {
        let u = UndoHistory(); let e = Ed()
        u.before(.type, e, now: 0); e.t += "আমি"; u.after(e)
        u.before(.wordEnd, e, now: 1); e.t += " "; u.after(e)
        u.before(.type, e, now: 2); e.t += "ভাত"; u.after(e)
        XCTAssertTrue(u.undo(e)); XCTAssertEqual(e.t, "আমি ")
        XCTAssertTrue(u.redo(e)); XCTAssertEqual(e.t, "আমি ভাত")
        e.t += "x" // the app changed the text: history must not apply
        XCTAssertFalse(u.undo(e))
    }
    func testFindToolbar() {
        XCTAssertEqual(FindReplace.replaceAll("Ami ami AMI", "ami", "তুমি").1, 3)
        XCTAssertEqual(ToolbarTools.parse(nil), ToolbarTools.DEFAULT)
        XCTAssertEqual(ToolbarTools.parse("-"), [])
        XCTAssertEqual(ToolbarTools.toggle(["emoji"], "qr"), ["emoji", "qr"])
        XCTAssertEqual(ToolbarTools.move(["a", "b", "c"], from: 0, to: 2), ["b", "c", "a"])
    }
    func testThemesAndFiles() {
        XCTAssertEqual(Themes.all.count, 77)
        XCTAssertEqual(Set(Themes.groups.flatMap { $0.ids }).count, Themes.groups.flatMap { $0.ids }.count)
        for (id, _, t) in Themes.all { XCTAssertGreaterThan(Themes.contrast(t.text, t.key | 0xFF000000), 2.5, id) }
        let f = ThemeFile.Data(name: "আমার থিম", base: "m4_dark", bg: 0xFF101010, key: 0xFF202020, text: 0xFFFFFFFF, accent: 0xFF5AAEFF)
        XCTAssertEqual(try ThemeFile.parse(ThemeFile.write(f)), f)
        XCTAssertEqual(ThemeFile.fileName("My Theme!"), "my-theme.matrakitheme")
    }
    func testBackup() throws {
        let s = Backup.export(prefs: ["theme": "m4_dark", "vibrate": false, "height": 110, "modes": ["PHONETIC", "ENGLISH"], "clips": "x"],
                              files: ["user_bn.txt": "আমি\t3"], appVersion: "1.0", info: nil)
        let d = try Backup.parse(s)
        XCTAssertEqual(d.prefs["theme"] as? String, "m4_dark"); XCTAssertEqual(d.prefs["vibrate"] as? Bool, false)
        XCTAssertEqual(d.prefs["height"] as? Int, 110); XCTAssertEqual(d.prefs["modes"] as? [String], ["ENGLISH", "PHONETIC"])
        XCTAssertNil(d.prefs["clips"]); XCTAssertEqual(d.files["user_bn.txt"], "আমি\t3")
        XCTAssertEqual(Backup.mergeLines("আমি\t3\nভাত\t1", "আমি\t5\nমাছ\t2"), "আমি\t5\nভাত\t1\nমাছ\t2")
        XCTAssertThrowsError(try Backup.parse("{\"app\":\"X\"}"))
    }
    func testComposeRules() {
        XCTAssertEqual(Compose.type(.bijoy, ["ে", "ক"]), "কে")
        XCTAssertEqual(Compose.type(.bijoy, ["ে", "ক", "া"]), "কো")
        XCTAssertEqual(Compose.type(.bijoy, ["ে", "ক", "্", "ষ"]), "ক্ষে")
        XCTAssertEqual(Compose.type(.bijoy, ["ম", "র্"]), "র্ম")
        XCTAssertEqual(Compose.type(.unijoy, ["া"]), "আ")
        XCTAssertEqual(Compose.type(.unijoy, ["ক", "্", "া"]), "কআ")
        XCTAssertEqual(Compose.type(.inscript, ["ড", "়"]), "ড়")
        XCTAssertEqual(Compose.type(.jatiya, ["ি", "ক"]), "ইক")
        for m in Mode.allCases { XCTAssertGreaterThanOrEqual(Layouts.rows(m).count, 4, m.rawValue) }
        XCTAssertEqual(Layouts.probhat()[0][1].popup, ["ঊ", "উ", "ু"])
    }
}
