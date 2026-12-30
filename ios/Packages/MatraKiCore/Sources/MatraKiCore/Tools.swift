import Foundation

/// «টুলবার»: up to MAX shortcuts the user picks and orders, the rest in the all-tools panel (port of ToolbarTools).
public enum ToolbarTools {
    public static let MAX = 6
    public struct Tool: Equatable { public let id: String; public let bn: String; public let en: String; public let icon: String }
    /// iOS: tools that Android has but iOS cannot do inside a keyboard (floating, one-handed resize of the system
    /// keyboard frame, handwriting, AI rewrite / translate without network) are left out of the list.
    public static let all: [Tool] = [
        Tool(id: "emoji", bn: "ইমোজি", en: "Emoji", icon: "face.smiling"), Tool(id: "clip", bn: "ক্লিপবোর্ড", en: "Clipboard", icon: "doc.on.clipboard"),
        Tool(id: "mic", bn: "ভয়েস", en: "Voice", icon: "mic"), Tool(id: "settings", bn: "সেটিংস", en: "Settings", icon: "gearshape"),
        Tool(id: "theme", bn: "থিম", en: "Theme", icon: "paintpalette"), Tool(id: "layouts", bn: "লেআউট", en: "Layouts", icon: "keyboard"),
        Tool(id: "qr", bn: "QR কোড", en: "QR code", icon: "qrcode"), Tool(id: "find", bn: "খুঁজে বদলান", en: "Find & replace", icon: "magnifyingglass"),
        Tool(id: "secret", bn: "গোপন বার্তা", en: "Secret message", icon: "lock"), Tool(id: "incognito", bn: "প্রাইভেট", en: "Private", icon: "eye.slash"),
        Tool(id: "cursor", bn: "কার্সর ও এডিট", en: "Cursor & edit", icon: "arrow.left.and.right"), Tool(id: "calc", bn: "ক্যালকুলেটর", en: "Calculator", icon: "plus.forwardslash.minus"),
        Tool(id: "convert", bn: "Banglish › বাংলা", en: "Banglish › Bangla", icon: "character.bubble"), Tool(id: "myinfo", bn: "আমার তথ্য", en: "My details", icon: "person.text.rectangle"),
        Tool(id: "undo", bn: "আনডু", en: "Undo", icon: "arrow.uturn.backward"), Tool(id: "redo", bn: "রিডু", en: "Redo", icon: "arrow.uturn.forward"),
        Tool(id: "bijoy", bn: "বিজয় ⇄ ইউনিকোড", en: "Bijoy ⇄ Unicode", icon: "arrow.left.arrow.right"),
    ]
    public static var ids: [String] { all.map { $0.id } }
    public static let DEFAULT = ["emoji", "clip", "mic", "undo", "myinfo", "settings"]
    public static func tool(_ id: String) -> Tool? { all.first { $0.id == id } }
    public static func parse(_ raw: String?) -> [String] {
        guard let raw = raw, !raw.trimmingCharacters(in: .whitespaces).isEmpty else { return DEFAULT }
        if raw.trimmingCharacters(in: .whitespaces) == "-" { return [] }
        var out: [String] = []
        for p in raw.components(separatedBy: ",") { let id = p.trimmingCharacters(in: .whitespaces); if ids.contains(id) && !out.contains(id) && out.count < MAX { out.append(id) } }
        return out
    }
    public static func encode(_ l: [String]) -> String { l.isEmpty ? "-" : parse(l.joined(separator: ",")).joined(separator: ",") }
    public static func toggle(_ l: [String], _ id: String) -> [String] {
        if l.contains(id) { return l.filter { $0 != id } }
        if !ids.contains(id) || l.count >= MAX { return l }
        return l + [id]
    }
    public static func move(_ l: [String], from: Int, to: Int) -> [String] {
        guard l.indices.contains(from) else { return l }
        var m = l; let x = m.remove(at: from); m.insert(x, at: min(max(to, 0), m.count)); return m
    }
}

/// «খুঁজে বদলান».
public enum FindReplace {
    public static func count(_ text: String, _ q: String, ignoreCase: Bool = true) -> Int {
        if q.isEmpty { return 0 }
        var n = 0; var r = text.startIndex..<text.endIndex
        while let f = text.range(of: q, options: ignoreCase ? [.caseInsensitive, .literal] : [.literal], range: r) { n += 1; r = f.upperBound..<text.endIndex }
        return n
    }
    public static func replaceAll(_ text: String, _ q: String, _ r: String, ignoreCase: Bool = true) -> (String, Int) {
        if q.isEmpty { return (text, 0) }
        let n = count(text, q, ignoreCase: ignoreCase)
        return (text.replacingOccurrences(of: q, with: r, options: ignoreCase ? [.caseInsensitive, .literal] : [.literal]), n)
    }
}

// =================================================================== undo / redo (port of UndoHistory.kt)

public protocol UndoEditor: AnyObject {
    func textBeforeCursor(_ n: Int) -> String
    func selectedText() -> String
    func replaceBefore(_ deleteCount: Int, _ insert: String)
}

public final class UndoHistory {
    public enum Kind { case type, wordEnd, delete, insert, other }
    struct Snap { let before: String; let selected: String }
    private var undoSteps: [Snap] = [], redoSteps: [Snap] = []
    private var lastKind = Kind.other
    private var lastTime: TimeInterval = -.infinity
    private var lastTail: String? = nil
    let maxSteps: Int, window: Int
    public static let PAUSE: TimeInterval = 2.5
    public static let TAIL = 48
    public init(maxSteps: Int = 40, window: Int = 2000) { self.maxSteps = maxSteps; self.window = window }
    public var canUndo: Bool { !undoSteps.isEmpty }
    public var canRedo: Bool { !redoSteps.isEmpty }
    public func clear() { undoSteps.removeAll(); redoSteps.removeAll(); lastKind = .other; lastTime = -.infinity; lastTail = nil }

    public func before(_ kind: Kind, _ editor: UndoEditor, now: TimeInterval) {
        if kind == .other { return }
        if !stillHere(editor) { undoSteps.removeAll(); redoSteps.removeAll(); lastKind = .other }
        let pause = lastTime != -.infinity && now - lastTime > UndoHistory.PAUSE
        let boundary: Bool
        switch kind {
        case .type: boundary = lastKind != .type || pause
        case .wordEnd: boundary = lastKind == .delete || lastKind == .other || pause
        case .delete: boundary = lastKind != .delete || pause
        case .insert: boundary = true
        case .other: boundary = false
        }
        if boundary {
            let snap = Snap(before: editor.textBeforeCursor(window), selected: String(editor.selectedText().prefix(window)))
            if let top = undoSteps.last, top.before == snap.before, top.selected == snap.selected {} else {
                undoSteps.append(snap); if undoSteps.count > maxSteps { undoSteps.removeFirst() }
            }
            redoSteps.removeAll()
        }
        lastKind = kind; lastTime = now
    }
    public func after(_ editor: UndoEditor) { lastTail = editor.textBeforeCursor(UndoHistory.TAIL) }
    public func undo(_ editor: UndoEditor) -> Bool { move(editor, forward: false) }
    public func redo(_ editor: UndoEditor) -> Bool { move(editor, forward: true) }
    private func move(_ editor: UndoEditor, forward: Bool) -> Bool {
        if !editor.selectedText().isEmpty || !stillHere(editor) { clear(); return false }
        let current = editor.textBeforeCursor(window)
        while let target = (forward ? redoSteps.popLast() : undoSteps.popLast()) {
            if target.before == current && target.selected.isEmpty { continue }
            guard let edit = TextDiff.between(current, target.before, window: window) else { clear(); return false }
            editor.replaceBefore(edit.deleteCount, edit.insert + target.selected)
            if forward { undoSteps.append(Snap(before: current, selected: "")) } else { redoSteps.append(Snap(before: current, selected: "")) }
            lastKind = .other
            after(editor)
            return true
        }
        return false
    }
    private func stillHere(_ editor: UndoEditor) -> Bool { guard let t = lastTail else { return true }; return editor.textBeforeCursor(UndoHistory.TAIL) == t }
}

public struct TextEdit: Equatable { public let deleteCount: Int; public let insert: String }

/// The single edit at the cursor that turns one text into another. Counts are in Characters (grapheme clusters),
/// because UITextDocumentProxy.deleteBackward removes one Character.
public enum TextDiff {
    static let ANCHOR = 32
    public static func between(_ current: String, _ target: String, window: Int) -> TextEdit? {
        let c = Array(current), t = Array(target)
        guard let (oc, ot) = align(c, t, window) else { return nil }
        var p = 0
        while oc + p < c.count && ot + p < t.count && c[oc + p] == t[ot + p] { p += 1 }
        return TextEdit(deleteCount: c.count - (oc + p), insert: String(t[(ot + p)...]))
    }
    static func align(_ a: [Character], _ b: [Character], _ window: Int) -> (Int, Int)? {
        let aWhole = a.count < window, bWhole = b.count < window
        if aWhole && bWhole { return (0, 0) }
        func idx(_ h: [Character], _ k: [Character]) -> [Int] { guard h.count >= k.count else { return [] }; return (0...(h.count - k.count)).filter { Array(h[$0..<($0 + k.count)]) == k } }
        if !aWhole && a.count >= ANCHOR { let k = Array(a[0..<ANCHOR]); let i = idx(b, k); if i.count == 1 { return (0, i[0]) } }
        if !bWhole && b.count >= ANCHOR { let k = Array(b[0..<ANCHOR]); let j = idx(a, k); if j.count == 1 { return (j[0], 0) } }
        return nil
    }
}

// =================================================================== clipboard (port of ClipDraw.kt ClipKind / ClipSafety, PrivateMode.kt ClipGuard)

public enum ClipKind: String { case text, link, phone, code, email
    static let reEmail = Rx("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9\\-]+(\\.[A-Za-z0-9\\-]+)+$")
    static let url = Rx("(https?://|www\\.)\\S+|\\b[A-Za-z0-9\\-]+\\.(com|org|net|io|bd|app|dev|me|co|gov|edu|info|xyz)(/\\S*)?\\b", .caseInsensitive)
    static let codeWord = Rx("(code|otp|pin|verification|passcode|কোড|ওটিপি|পিন)", .caseInsensitive)
    static let digits = Rx("(?<![0-9])[0-9]{4,8}(?![0-9])")
    static let rePhone = Rx("^(\\+?88)?01[3-9][0-9]{8}$|^\\+[0-9]{8,15}$|^0[0-9]{9,11}$")
    public static func of(_ raw: String) -> ClipKind {
        let t = Digits.ascii(raw.trimmingCharacters(in: .whitespacesAndNewlines))
        if t.isEmpty { return .text }
        if t.count <= 80 && !t.contains(" ") && reEmail.matches(t) { return .email }
        let bare = t.replacingOccurrences(of: "[\\s\\-().]", with: "", options: .regularExpression)
        if bare.count <= 16 && rePhone.matches(bare) { return .phone }
        if (4...8).contains(bare.count) && bare.allSatisfy({ $0.isASCII && $0.isNumber }) { return .code }
        if t.count <= 240 && codeWord.contains(t) && digits.contains(t) { return .code }
        if t.count <= 400 && url.contains(t) && (t.split(whereSeparator: { $0.isWhitespace }).count <= 6 || t.hasPrefix("http")) { return .link }
        return .text
    }
    public static func code(_ raw: String) -> String? { digits.groups(Digits.ascii(raw))?.first }
}

public enum ClipGuard {
    /// A lone 16–128 character token mixing cases, digits and symbols (a generated password / API key) or a card number.
    public static func looksSecret(_ t: String) -> Bool {
        let s = t.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty { return false }
        let d = s.filter { $0 != "-" && $0 != " " }
        if (13...19).contains(d.count) && d.allSatisfy({ $0.isASCII && $0.isNumber }) && luhn(d) { return true }
        if s.contains(where: { $0.isWhitespace }) { return false }
        if !(16...128).contains(s.count) || s.hasPrefix("http") || s.contains("@") || s.filter({ $0 == "." }).count >= 2 { return false }
        let lower = s.contains { $0.isLowercase }, upper = s.contains { $0.isUppercase }
        let digit = s.contains { $0.isNumber }, sym = s.contains { !$0.isLetter && !$0.isNumber }
        return lower && upper && digit && sym && !s.unicodeScalars.contains(where: { $0.isBangla })
    }
    static func luhn(_ d: String) -> Bool {
        var sum = 0, alt = false
        for ch in d.reversed() { var n = Int(String(ch))!; if alt { n *= 2; if n > 9 { n -= 9 } }; sum += n; alt.toggle() }
        return sum % 10 == 0
    }
}

public struct ClipItem: Codable, Equatable {
    public var text: String
    public var at: TimeInterval
    public var pinned: Bool
    public init(text: String, at: TimeInterval, pinned: Bool = false) { self.text = text; self.at = at; self.pinned = pinned }
    public var kind: ClipKind { ClipKind.of(text) }
}

/// Clipboard history rules (Android ClipSafety + Prefs.addClip/pruneClips): max 30, newest first, never secrets,
/// verification codes auto-removed after [codeMin] minutes, everything unpinned after [expireH] hours.
public enum ClipSafety {
    public static let MAX = 30
    public static func keep(_ c: ClipItem, now: TimeInterval, expireH: Int, codeMin: Int) -> Bool {
        if c.pinned { return true }
        if ClipGuard.looksSecret(c.text) { return false }
        let age = now - c.at
        if codeMin > 0 && c.kind == .code && age >= Double(codeMin) * 60 { return false }
        if expireH > 0 && age >= Double(expireH) * 3600 { return false }
        return true
    }
    public static func add(_ list: [ClipItem], _ t: String, now: TimeInterval) -> [ClipItem] {
        if t.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || ClipGuard.looksSecret(t) { return list }
        let old = list.first { $0.text == t }
        return Array(([ClipItem(text: t, at: now, pinned: old?.pinned ?? false)] + list.filter { $0.text != t }).prefix(MAX))
    }
    public static func prune(_ list: [ClipItem], now: TimeInterval, expireH: Int, codeMin: Int) -> [ClipItem] { list.filter { keep($0, now: now, expireH: expireH, codeMin: codeMin) } }
    /// Masked text for codes when «সংবেদনশীল ক্লিপ লুকান» is on.
    public static func shown(_ c: ClipItem, hide: Bool) -> String {
        if hide && c.kind == .code && !c.pinned { return "•••• (লুকানো কোড, ট্যাপে বসবে)" }
        return c.text
    }
    public static func join(_ parts: [String]) -> String {
        parts.map { $0.replacingOccurrences(of: "\\s+$", with: "", options: .regularExpression) }.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.joined(separator: "\n")
    }
}
