import XCTest
@testable import MatraKiCore

/// A text field: committed text + marked text, like UITextDocumentProxy.
final class FakeField: TextTarget, UndoEditor {
    var text = ""; var marked = ""
    func insertText(_ s: String) { if !marked.isEmpty { unmarkText() }; text += s }
    func deleteBackward() { if !marked.isEmpty { marked = String(marked.dropLast()); return }; if !text.isEmpty { text.removeLast() } }
    func setMarkedText(_ s: String) { marked = s }
    func unmarkText() { text += marked; marked = "" }
    var contextBefore: String { text }
    var selected: String { "" }
    var all: String { text + marked }
    func textBeforeCursor(_ n: Int) -> String { String(all.suffix(n)) }
    func selectedText() -> String { "" }
    func replaceBefore(_ d: Int, _ ins: String) { unmarkText(); text = String(text.dropLast(d)) + ins }
}

final class TyperTests: XCTestCase {
    static let bn = DictTests.bn, en = DictTests.en
    func make(_ m: Mode) -> (Typer, FakeField) {
        let t = Typer(mode: m, bn: Self.bn, en: Self.en, memory: PhoneticMemory(url: nil)); let f = FakeField(); t.target = f; return (t, f)
    }
    func type(_ t: Typer, _ s: String) { for c in s.unicodeScalars { let k = String(c); if k == " " { t.space() } else { t.key(k) } } }

    func testPhonetic() {
        let (t, f) = make(.phonetic)
        type(t, "ami ")
        XCTAssertEqual(f.all, "আমি ")
        type(t, "amra")
        XCTAssertEqual(f.marked, "আম্রা")
        XCTAssertEqual(t.suggestions[t.defaultIndex].insert, "আমরা")
        t.space()
        XCTAssertEqual(f.all, "আমি আমরা ")
        XCTAssertTrue(t.predictions || t.suggestions.isEmpty)
        type(t, "500tk ")
        XCTAssertTrue(f.all.hasSuffix("৳৫০০ "))
    }
    func testEnglishAutocorrectAndUndo() {
        let (t, f) = make(.english)
        type(t, "I think teh ")
        XCTAssertEqual(f.all, "I think the ")
        t.backspace()
        XCTAssertEqual(f.all, "I think teh")
        type(t, " dont ")
        XCTAssertTrue(f.all.hasSuffix("don't "), f.all)
    }
    func testFixedLayouts() {
        let (t, f) = make(.bijoy)
        for k in ["ে", "ক", "া"] { t.key(k) }
        t.space()
        XCTAssertEqual(f.all, "কো ")
        let (p, g) = make(.probhat)
        for k in ["ব", "া", "ং", "ল", "া"] { p.key(k) }
        XCTAssertEqual(g.marked, "বাংলা")
        XCTAssertFalse(p.suggestions.isEmpty)
    }
    func testChips() {
        let (t, f) = make(.english)
        t.config.smartTools = true
        f.text = "price 12*5"
        t.key("=")
        XCTAssertEqual(t.suggestions.first?.kind, .calc)
        t.pick(0)
        XCTAssertEqual(f.all, "price 12*5=60")
        let (u, g) = make(.phonetic)
        u.info = [InfoEntry(id: "a", type: .email, label: "", value: "sojib@example.com")]
        g.text = "mail: "
        type(u, "soj")
        let i = u.suggestions.firstIndex { if case .info = $0.kind { return true }; return false }
        XCTAssertNotNil(i)
        u.pick(i!)
        XCTAssertEqual(g.all, "mail: sojib@example.com")
        u.config.privateOn = true
        type(u, " soj")
        XCTAssertFalse(u.suggestions.contains { if case .info = $0.kind { return true }; return false })
    }
    func testSmartToken() {
        let (t, f) = make(.phonetic)
        type(t, "=2+3")
        XCTAssertEqual(t.suggestions.first?.text, "৫")
        t.pick(0)
        XCTAssertEqual(f.all, "৫")
    }
    func testUndoRedo() {
        let (t, f) = make(.phonetic)
        type(t, "ami bhalobasha ")
        XCTAssertTrue(t.undo.undo(f))
        XCTAssertEqual(f.all, "আমি ")
        XCTAssertTrue(t.undo.redo(f))
        XCTAssertEqual(f.all, "আমি ভালোবাসা ")
    }
    func testBanglish() {
        let (t, _) = make(.phonetic)
        XCTAssertEqual(t.banglishToBangla("ami tomake bhalobashi"), "আমি তোমাকে ভালোবাসি")
    }
}
