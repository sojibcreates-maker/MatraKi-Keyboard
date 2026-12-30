import Foundation

/// What the typing engine needs from the text field (UITextDocumentProxy in the keyboard, a fake in tests / the
/// screenshot host). The word being typed is shown as marked (composing) text, like Android's setComposingText.
public protocol TextTarget: AnyObject {
    func insertText(_ s: String)
    func deleteBackward()
    /// Replaces the current marked text with [s] ("" removes it).
    func setMarkedText(_ s: String)
    /// Commits the marked text as it is.
    func unmarkText()
    /// Committed text before the cursor (without the marked text).
    var contextBefore: String { get }
    var selected: String { get }
}

/// One chip in the suggestion bar.
public struct Sugg: Equatable {
    public enum Kind: Equatable { case word, info(replace: Int), calc, domain, emoji, otp, prediction, smart, secret }
    public let text: String
    public let insert: String
    public let kind: Kind
    public init(_ text: String, insert: String? = nil, kind: Kind = .word) { self.text = text; self.insert = insert ?? text; self.kind = kind }
}

public struct TyperConfig {
    public var banglaDigits = true, phoneticDict = true, autoCorrect = true, autoCap = true, doubleSpace = true, nextWord = true
    public var mixEnglish = true, spellFix = true, smartTools = true, emojiSuggest = true, infoChips = true, suggestions = true
    /// Field rules: private / password fields never learn and never show «আমার তথ্য».
    public var privateOn = false
    /// «no suggestions» fields (autocorrectionType = .no): words are offered, but nothing is changed automatically.
    public var autoPick = true
    public var field: Field = .text
    public init() {}
}

/// The typing engine of the keyboard (port of the IME's word buffers, suggestion lists and commit rules).
/// UI-free and synchronous so it runs in unit tests on Linux.
public final class Typer {
    public var mode: Mode { didSet { if oldValue != mode { commitComposing(useDefault: true) } } }
    public var config: TyperConfig
    public weak var target: TextTarget?
    public let bn: WordDict?, en: WordDict?
    public let memory: PhoneticMemory?
    public var info: [InfoEntry] = []
    public var userSnippets: [(String, String)] = []
    public let undo = UndoHistory()
    /// Extra chips the keyboard adds (copied one-time code) when nothing is being typed.
    public var extraChips: [Sugg] = []

    public private(set) var roman = ""
    public private(set) var word = ""          // English letters
    public private(set) var fixed = FixedBuffer()
    public private(set) var smart = ""
    public private(set) var suggestions: [Sugg] = []
    public private(set) var defaultIndex = -1
    public private(set) var predictions = false
    public private(set) var lastWord = ""
    /// Shift state for auto-capitalisation (English): the keyboard reads it after every change.
    public private(set) var wantsCaps = false
    var lastSpaceAt: TimeInterval = -1
    var undoAutocorrect: (typed: String, chosen: String, suffix: String)? = nil
    public var now: () -> TimeInterval = { Date().timeIntervalSince1970 }
    public var onChange: (() -> Void)?

    public init(mode: Mode, config: TyperConfig = TyperConfig(), bn: WordDict?, en: WordDict?, memory: PhoneticMemory?) {
        self.mode = mode; self.config = config; self.bn = bn; self.en = en; self.memory = memory
    }

    public var composing: Bool { !roman.isEmpty || !word.isEmpty || !fixed.isEmpty || !smart.isEmpty }
    public var shown: String {
        if !smart.isEmpty { return smart }
        if !roman.isEmpty { return Phonetic.convert(roman, banglaDigits: config.banglaDigits) }
        if !word.isEmpty { return word }
        return fixed.shown
    }

    // ================================================================ keys
    static func isAsciiLetter(_ t: String) -> Bool { t.unicodeScalars.count == 1 && t.unicodeScalars.first!.isAsciiLetter }
    static func isDigit(_ t: String) -> Bool { t.unicodeScalars.count == 1 && (t.unicodeScalars.first!.isAsciiDigit || t.unicodeScalars.first!.isBanglaDigit) }
    static func isBangla(_ t: String) -> Bool { !t.isEmpty && t.unicodeScalars.allSatisfy { $0.isBangla } }
    static let triggers: Set<String> = ["=", "!", "@", ":"]

    func edit(_ kind: UndoHistory.Kind, _ f: () -> Void) {
        if let t = target as? UndoEditor { undo.before(kind, t, now: now()) }
        f()
        if let t = target as? UndoEditor { undo.after(t) }
    }

    /// A character key (letter, digit, sign, punctuation, emoji).
    public func key(_ text: String) {
        undoAutocorrect = nil
        let isLetter = Typer.isAsciiLetter(text) || Typer.isBangla(text)
        edit(isLetter ? .type : .wordEnd) { key0(text) }
        changed()
    }

    func key0(_ text: String) {
        guard target != nil else { return }
        // smart tokens: =12*5, !salam, @today, :smile typed at a word start
        if config.smartTools && !composing && Typer.triggers.contains(text) && atWordStart() && !(text == "@" && mode == .english) {
            smart = text; setMarked(); return
        }
        if !smart.isEmpty {
            if text.unicodeScalars.allSatisfy({ $0.isASCII && !CharacterSet.whitespaces.contains($0) }) && text != "\n" { smart += text; setMarked(); return }
            commitComposing(useDefault: false)
        }
        switch mode {
        case .phonetic:
            if Typer.isAsciiLetter(text) { roman += text; setMarked(); return }
            if Typer.isDigit(text) { roman += Digits.ascii(text); setMarked(); return }
            plain(text)
        case .english:
            if Typer.isAsciiLetter(text) || (text == "'" && !word.isEmpty) { word += text; setMarked(); return }
            plain(text)
        default:
            if Typer.isBangla(text) {
                Compose.append(mode, &fixed, text, afterLetter: !composing && afterBanglaLetter())
                setMarked(); return
            }
            plain(text)
        }
    }

    func plain(_ text: String) {
        // punctuation ends the word with the auto pick (like space)
        let punct = ".,?!;:।)\"'".contains(text) || text == "\n"
        commitComposing(useDefault: punct)
        target?.insertText(text)
        if text == "=" , config.smartTools, let r = Smart42.trailingCalc(target?.contextBefore ?? "") {
            suggestionsOverride = [Sugg("= " + r, insert: r, kind: .calc)]
        }
        lastWord = ""
    }
    var suggestionsOverride: [Sugg]? = nil

    func atWordStart() -> Bool {
        guard let c = target?.contextBefore.unicodeScalars.last else { return true }
        return CharacterSet.whitespacesAndNewlines.contains(c)
    }
    func afterBanglaLetter() -> Bool { target?.contextBefore.unicodeScalars.last?.isBangla ?? false }

    public func space() {
        let t = now()
        edit(.wordEnd) {
            if composing { commitComposing(useDefault: true, suffix: " ") }
            else if config.doubleSpace, t - lastSpaceAt < 0.6, let tgt = target, tgt.contextBefore.hasSuffix(" "),
                    let prev = tgt.contextBefore.unicodeScalars.dropLast().last, !CharacterSet.whitespacesAndNewlines.contains(prev), !".।?!,".unicodeScalars.contains(prev) {
                tgt.deleteBackward(); tgt.insertText((mode == .english ? "." : "।") + " ")
                undoAutocorrect = nil
            } else { target?.insertText(" "); undoAutocorrect = nil }
        }
        lastSpaceAt = t
        changed()
    }

    public func enter() {
        undoAutocorrect = nil
        edit(.wordEnd) {
            if composing { commitComposing(useDefault: true) } else { target?.insertText("\n") }
        }
        changed()
    }

    public func backspace() {
        edit(.delete) {
            if !smart.isEmpty { smart.removeLast(); setMarked(); return }
            if !roman.isEmpty { roman.removeLast(); setMarked(); return }
            if !word.isEmpty { word.removeLast(); setMarked(); return }
            if !fixed.isEmpty { _ = fixed.deleteLast(); setMarked(); return }
            if let u = undoAutocorrect, let t = target, t.contextBefore.hasSuffix(u.chosen + u.suffix) {
                for _ in 0..<(u.chosen + u.suffix).count { t.deleteBackward() }
                t.insertText(u.typed)
                (mode == .english ? en : bn)?.learn(u.typed)
                undoAutocorrect = nil
                return
            }
            target?.deleteBackward()
        }
        predictions = false
        changed()
    }

    /// Text inserted from a panel (emoji, clipboard, my-info): commits the word first.
    public func insert(_ s: String, asStep: Bool = true) {
        edit(.insert) { commitComposing(useDefault: false); target?.insertText(s) }
        changed()
    }

    // ================================================================ composing / committing
    func setMarked() { target?.setMarkedText(shown) }

    /// Commits the word being typed: [useDefault] applies the auto pick (dictionary / autocorrect).
    public func commitComposing(useDefault: Bool, suffix: String = "") {
        guard let tgt = target else { return }
        if !composing { if !suffix.isEmpty { tgt.insertText(suffix) }; return }
        if !smart.isEmpty {
            let chosen = useDefault ? (suggestions.first { $0.kind == .smart }?.insert ?? smart) : smart
            smart = ""; finish(chosen, suffix: suffix, typed: nil, learn: false); return
        }
        fixed.flushBijoy()
        let typed = shown
        let chosen: String
        if useDefault && config.autoPick && defaultIndex >= 0 && defaultIndex < suggestions.count { chosen = suggestions[defaultIndex].insert } else { chosen = typed }
        let romanWas = roman
        finish(chosen, suffix: suffix, typed: typed, learn: true)
        if !romanWas.isEmpty && chosen != typed && !config.privateOn { memory?.put(romanWas, chosen) }
    }

    func finish(_ chosen: String, suffix: String, typed: String?, learn: Bool) {
        guard let tgt = target else { return }
        tgt.setMarkedText(chosen); tgt.unmarkText()
        if !suffix.isEmpty { tgt.insertText(suffix) }
        if let t = typed, t != chosen, mode == .english || mode == .phonetic { undoAutocorrect = (t, chosen, suffix) } else if typed != nil { undoAutocorrect = nil }
        let isWord = chosen.unicodeScalars.contains { CharacterSet.letters.contains($0) || $0.isBangla }
        if learn && isWord && !config.privateOn {
            let d = chosen.unicodeScalars.contains { $0.isBangla } ? bn : en
            d?.learn(mode == .english ? chosen.lowercased() : chosen, prev: lastWord)
        }
        lastWord = isWord ? (mode == .english ? chosen.lowercased() : chosen) : ""
        roman = ""; word = ""; fixed.clear(); smart = ""
    }

    /// Tap on chip [i].
    public func pick(_ i: Int) {
        guard i >= 0 && i < suggestions.count, let tgt = target else { return }
        let s = suggestions[i]
        edit(.insert) {
            switch s.kind {
            case .info(let replace):
                let typedNow = composing
                if typedNow { tgt.setMarkedText(""); tgt.unmarkText(); roman = ""; word = ""; fixed.clear() }
                for _ in 0..<replace { tgt.deleteBackward() }
                tgt.insertText(s.insert); lastWord = ""
            case .calc, .domain, .otp, .emoji:
                if composing && s.kind == .emoji { commitComposing(useDefault: true, suffix: " ") }
                tgt.insertText(s.insert); lastWord = ""
            case .prediction:
                tgt.insertText(s.insert + " "); if let d = bn ?? en { d.learn(s.insert, prev: lastWord) }; lastWord = s.insert
            case .smart:
                smart = ""; finish(s.insert, suffix: "", typed: nil, learn: false)
            case .word, .secret:
                let romanWas = roman
                if composing {
                    finish(s.insert, suffix: " ", typed: nil, learn: true)
                    if !romanWas.isEmpty && !config.privateOn { memory?.put(romanWas, s.insert) }
                } else { tgt.insertText(s.insert + " ") }
            }
        }
        undoAutocorrect = nil
        changed()
    }

    public func reset() { roman = ""; word = ""; fixed.clear(); smart = ""; suggestions = []; defaultIndex = -1; predictions = false; lastWord = ""; undoAutocorrect = nil; suggestionsOverride = nil }

    /// The host moved the cursor / changed the text: drop the composing word (already in the field as marked text).
    public func cursorMoved() {
        if composing { target?.unmarkText(); roman = ""; word = ""; fixed.clear(); smart = "" }
        undoAutocorrect = nil
        changed()
    }

    // ================================================================ suggestions
    func changed() {
        computeSuggestions()
        updateCaps()
        onChange?()
    }

    func updateCaps() {
        guard mode == .english, config.autoCap, !composing else { wantsCaps = false; return }
        let b = target?.contextBefore ?? ""
        let t = b.trimmingCharacters(in: CharacterSet(charactersIn: " "))
        wantsCaps = t.isEmpty || t.hasSuffix(".") || t.hasSuffix("?") || t.hasSuffix("!") || t.hasSuffix("\n") || b.hasSuffix("\n")
    }

    public func computeSuggestions() {
        defaultIndex = -1; predictions = false
        var list: [Sugg] = []
        if let o = suggestionsOverride { suggestionsOverride = nil; suggestions = o; return }
        let before = target?.contextBefore ?? ""
        if !smart.isEmpty {
            let r = SmartTools.smart(smart, bangla: mode != .english, user: userSnippets, info: config.privateOn ? [] : info)
            suggestions = r.map { Sugg($0, kind: .smart) }; return
        }
        if composing && config.suggestions {
            switch mode {
            case .phonetic: (list, defaultIndex) = phoneticList()
            case .english: (list, defaultIndex) = englishList()
            default: (list, defaultIndex) = fixedList()
            }
        }
        // «আমার তথ্য» chips first
        if config.infoChips && config.field != .blocked && !config.privateOn && !info.isEmpty {
            let committed = String(before.unicodeScalars.suffix(64).map(Character.init))
            var hits = InfoMatch.match(info, committed: committed, typed: composing ? shown : "", roman: roman.isEmpty ? nil : roman, field: config.field)
                .map { Sugg("👤 " + InfoCodec.chip($0.entry), insert: InfoMatch.insertText($0.entry, config.field), kind: .info(replace: $0.replace)) }
            if hits.isEmpty && !composing && before.isEmpty { hits = InfoMatch.offers(info, config.field).map { Sugg("👤 " + InfoCodec.chip($0), insert: InfoMatch.insertText($0, config.field), kind: .info(replace: 0)) } }
            if !hits.isEmpty { list = hits + list; if defaultIndex >= 0 { defaultIndex += hits.count } }
        }
        // e-mail domains after «name@»
        if config.smartTools {
            let doms = Smart42.emailDomains(before + (composing ? shown : ""), saved: info.filter { $0.type == .email }.map { $0.value })
            if !doms.isEmpty && !composing { list = doms.map { Sugg($0.0, insert: $0.1, kind: .domain) } + list }
        }
        if !composing {
            if config.nextWord && !lastWord.isEmpty, let d = lastWord.unicodeScalars.contains(where: { $0.isBangla }) ? bn : en {
                let nx = d.next(lastWord, limit: 8)
                if !nx.isEmpty { predictions = true; list += nx.map { Sugg($0, kind: .prediction) } }
            }
            if list.isEmpty { list = extraChips }
        }
        // emoji for the word
        if config.emojiSuggest {
            let w = composing ? (defaultIndex >= 0 && defaultIndex < list.count ? list[defaultIndex].insert : shown) : lastWord
            if let e = SmartTools.wordEmoji[w.lowercased()] ?? SmartTools.wordEmoji[w] { list.append(Sugg(e, kind: .emoji)) }
        }
        suggestions = list
    }

    func phoneticList() -> ([Sugg], Int) {
        let r = roman
        let raw = Phonetic.convert(r, banglaDigits: config.banglaDigits)
        var list: [String] = []
        var def = raw
        let special = Phonetic.special(r)
        let remembered = config.privateOn ? nil : memory?.get(r)
        let dict = config.phoneticDict ? (bn?.phonetic(raw, limit: 9) ?? []) : []
        let prev = lastWord
        if let s = special { def = s; list.append(s) }
        else if !config.autoPick { if let m = remembered { list.append(m) } }
        else if let m = remembered { def = m; list.append(m) }
        else if let d0 = dict.first, d0.dist <= 1.0 {
            if prev.isEmpty { def = d0.word }
            else { def = dict.filter { $0.dist <= 1.0 }.max { ($0.score + (bn?.context(prev, $0.word) ?? 0)) < ($1.score + (bn?.context(prev, $1.word) ?? 0)) }?.word ?? d0.word }
        }
        if config.spellFix && config.autoPick, let f = SmartTools.spelling[def] { def = f }
        if !list.contains(def) { list.insert(def, at: 0) }
        if !prev.isEmpty && !raw.isEmpty, let b = bn {
            for w in b.next(prev, limit: 24).filter({ $0.scalarCount > raw.scalarCount && $0.hasScalarPrefix(raw) }).prefix(2) where !list.contains(w) { list.append(w) }
        }
        if !list.contains(raw) { list.append(raw) }
        let ranked = prev.isEmpty ? dict : dict.sorted { ($0.score + (bn?.context(prev, $0.word) ?? 0)) > ($1.score + (bn?.context(prev, $1.word) ?? 0)) }
        for c in ranked where !list.contains(c.word) { list.append(c.word) }
        let lower = Phonetic.convert(r.lowercased(), banglaDigits: config.banglaDigits)
        if !list.contains(lower) { list.append(lower) }
        if config.mixEnglish && r.count >= 3, let e = en {
            for c in e.complete(r.lowercased(), limit: 3) {
                let w2 = r.first!.isUppercase ? c.word.prefix(1).uppercased() + c.word.dropFirst() : c.word
                if !list.contains(w2) && list.count < 14 { list.append(w2) }
            }
        }
        if r.count > 1 && r.contains(where: { $0.isLetter }) && !list.contains(r) { list.append(r) }
        return (list.map { Sugg($0) }, list.firstIndex(of: def) ?? 0)
    }

    func englishList() -> ([Sugg], Int) {
        let t = word
        var list = [t]
        var def = t
        if let d = en, d.ready {
            let lower = t.lowercased()
            let known = d.contains(lower) || d.contains(t)
            let comps = d.complete(lower, limit: 16)
            let corr = (!known && t.count >= 2) ? d.corrections(lower, limit: 4) : []
            let autoOk = config.autoCorrect && config.autoPick && !inLink()
            let fix = autoOk && !d.isLearned(lower) ? EnAuto.fix(t) : nil
            if let f = fix { if f.1 { def = f.0 }; if !list.contains(f.0) { list.append(f.0) } }
            else if autoOk, let c = EnAuto.decide(t, known: known, corr) { def = EnAuto.applyCase(t, c) }
            if !list.contains(def) { list.append(def) }
            let ranked = Suggest.rank(lower, comps, corr, d.next(lastWord, limit: 24), context: { d.context(self.lastWord, $0) }, limit: Suggest.MAX, freqOf: { d.freqOf($0) })
            for w0 in ranked { let w = EnAuto.applyCase(t, w0); if !list.contains(w) && list.count < 11 { list.append(w) } }
        }
        return (list.map { Sugg($0) }, list.firstIndex(of: def) ?? 0)
    }

    func inLink() -> Bool {
        let b = target?.contextBefore ?? ""
        let tail = b.split(whereSeparator: { $0 == " " || $0 == "\n" }).last.map(String.init) ?? ""
        guard let l = tail.last else { return false }
        return "./@:_-#".contains(l) || tail.contains("://") || tail.contains("www")
    }

    func fixedList() -> ([Sugg], Int) {
        let t = fixed.shown
        var list: [String] = []
        let fix = config.spellFix ? SmartTools.spelling[t] : nil
        if let f = fix, config.autoPick { list.append(f) }
        list.append(t)
        if let f = fix, !config.autoPick { list.append(f) }
        if let d = bn, d.ready, !t.isEmpty {
            let comps = d.complete(t, limit: 16)
            let typos = comps.count < 4 && t.scalarCount >= 3 ? d.corrections(t, limit: 3, scan: Int.max) : []
            for w in Suggest.rank(t, comps, typos, d.next(lastWord, limit: 24), context: { d.context(self.lastWord, $0) }, limit: Suggest.MAX, freqOf: { d.freqOf($0) }) where !list.contains(w) && list.count < 11 { list.append(w) }
        }
        return (list.map { Sugg($0) }, 0)
    }

    // ================================================================ selected-text tools
    /// Banglish → Bangla for a whole text (each word through the phonetic dictionary pick).
    public func banglishToBangla(_ text: String) -> String {
        Rx("[A-Za-z]+").replace(text) { g in
            let raw = Phonetic.convert(g[0], banglaDigits: config.banglaDigits)
            if let d = bn?.phonetic(raw, limit: 1).first, d.dist <= 1.0 { return d.word }
            return raw
        }
    }
}
