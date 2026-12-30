import Foundation

/// Typing rules of the fixed Bangla layouts (port of the IME's probhatAppend / unijoyAppend / autoVowelAppend /
/// inscriptAppend / bijoyAppend and ProbhatCompose). Works on the word being composed; [afterLetter] = a Bangla letter
/// sits right before the word in the field.
public struct FixedBuffer: Equatable {
    public var word: Scalars = []
    /// Bijoy: a pre-base kar (ি ে ৈ) typed before its consonant, waiting for the cluster.
    public var bijoyKar: String? = nil
    public var bijoyAt: Int = -1
    public init() {}
    public var isEmpty: Bool { word.isEmpty && bijoyKar == nil }
    /// What the field shows while composing.
    public var shown: String { str(word) + (bijoyKar ?? "") }
    public mutating func clear() { word = []; bijoyKar = nil; bijoyAt = -1 }
    /// Puts a waiting Bijoy kar into the word.
    public mutating func flushBijoy() { if let k = bijoyKar { word += S(k) }; bijoyKar = nil; bijoyAt = -1 }
    /// ⌫ inside the composing word. Returns false when nothing was left to delete.
    public mutating func deleteLast() -> Bool {
        if bijoyKar != nil && (bijoyAt < 0 || word.count <= bijoyAt) { bijoyKar = nil; bijoyAt = -1; return true }
        if word.isEmpty { return false }
        word.removeLast(); return true
    }
}

public enum Compose {
    public static let karToVowel: [Unicode.Scalar: Unicode.Scalar] = ["া": "আ", "ি": "ই", "ী": "ঈ", "ু": "উ", "ূ": "ঊ", "ৃ": "ঋ", "ে": "এ", "ৈ": "ঐ", "ো": "ও", "ৌ": "ঔ"]
    static func isVowel(_ c: Unicode.Scalar) -> Bool { c.v >= 0x0985 && c.v <= 0x0994 }
    static func isKar(_ c: Unicode.Scalar) -> Bool { karToVowel[c] != nil || c == "ৗ" }
    static func isConsonant(_ c: Unicode.Scalar) -> Bool { (c.v >= 0x0995 && c.v <= 0x09B9) || (c.v >= 0x09DC && c.v <= 0x09DF) || c == "ৎ" }
    static func isMark(_ c: Unicode.Scalar) -> Bool { (c.v >= 0x09BE && c.v <= 0x09CC) || c == "ৗ" || (c.v >= 0x0981 && c.v <= 0x0983) }

    /// Probhat: a kar at word start / after হসন্ত / after a vowel becomes its full vowel; ে + া → ো; ে + ৗ → ৌ.
    public static func probhat(_ buf: String, _ t: String, afterLetter: Bool = false) -> String {
        let ts = S(t)
        if ts.count != 1 { return buf + t }
        let ch = ts[0]
        var b = S(buf)
        let last = b.last
        if ch == "্" && last == "্" { return buf }
        if ch == "া" && last == "ে" { b.removeLast(); return str(b) + "ো" }
        if ch == "ৗ" && last == "ে" { b.removeLast(); return str(b) + "ৌ" }
        guard let v = karToVowel[ch] else { return buf + t }
        guard let l = last else { return afterLetter ? buf + t : String(v) }
        if l == "্" { b.removeLast(); return str(b) + String(v) }
        if isVowel(l) || isKar(l) { return buf + String(v) }
        return buf + t
    }

    static let unijoyVowel: [String: String] = ["া": "আ", "ি": "ই", "ী": "ঈ", "ু": "উ", "ূ": "ঊ", "ৃ": "ঋ", "ে": "এ", "ৈ": "ঐ", "ৗ": "ঔ"]
    static let kar2vowel: [String: String] = ["া": "আ", "ি": "ই", "ী": "ঈ", "ু": "উ", "ূ": "ঊ", "ৃ": "ঋ", "ে": "এ", "ৈ": "ঐ", "ো": "ও", "ৌ": "ঔ"]

    /// Appends key text [t] to [b] following the rules of [mode].
    public static func append(_ mode: Mode, _ b: inout FixedBuffer, _ t: String, afterLetter: Bool) {
        switch mode {
        case .probhat:
            let after = b.word.isEmpty && (S(t).first.map { karToVowel[$0] != nil } ?? false) && afterLetter
            b.word = S(probhat(str(b.word), t, afterLetter: after))
        case .borno:
            b.word += S(t)
        case .unijoy:
            let v = unijoyVowel[t]
            if let v = v, b.word.last == "্" { b.word.removeLast(); b.word += S(v) }
            else if let v = v, b.word.isEmpty, !afterLetter { b.word += S(v) }
            else if t == "া" && b.word.last == "ে" { b.word.removeLast(); b.word += S("ো") }
            else if t == "ৗ" && b.word.last == "ে" { b.word.removeLast(); b.word += S("ৌ") }
            else { b.word += S(t) }
        case .jatiya, .avroEasy:
            if let v = kar2vowel[t], b.word.isEmpty, !afterLetter { b.word += S(v) } else { b.word += S(t) }
        case .inscript:
            let nukta: [Unicode.Scalar: String] = ["ড": "ড়", "ঢ": "ঢ়", "য": "য়"]
            if t == "়", let l = b.word.last, let n = nukta[l] { b.word.removeLast(); b.word += S(n) } else { b.word += S(t) }
        case .bijoy:
            bijoy(&b, t)
        case .english, .phonetic:
            b.word += S(t)
        }
    }

    /// Start index of the last consonant cluster in word, skipping trailing kars; -1 if none.
    static func clusterStart(_ w: Scalars) -> Int {
        var i = w.count
        while i > 0 && isMark(w[i - 1]) { i -= 1 }
        if i == 0 || !isConsonant(w[i - 1]) { return -1 }
        i -= 1
        while i >= 2 && w[i - 1] == "্" && isConsonant(w[i - 2]) { i -= 2 }
        return i
    }

    /// Bijoy classic order: ি ে ৈ typed before the consonant wait until its cluster is complete; র্ after the consonant.
    static func bijoy(_ b: inout FixedBuffer, _ t: String) {
        let ts = S(t)
        let v = unijoyVowel[t]
        if let v = v, b.bijoyKar == nil, b.word.last == "্" { b.word.removeLast(); b.word += S(v); return }
        if let kar = b.bijoyKar {
            if b.bijoyAt < 0 {
                if let f = ts.first, isConsonant(f) { b.bijoyAt = b.word.count; b.word += ts; return }
                b.word += S(kar); b.bijoyKar = nil
            } else {
                if t == "্" || ts.first == "্" || (b.word.last == "্" && ts.first.map(isConsonant) == true) { b.word += ts; return }
                if t == "র্" { b.word.insert(contentsOf: S("র্"), at: b.bijoyAt); return }
                b.word += S(kar); b.bijoyKar = nil; b.bijoyAt = -1
            }
        }
        if t == "ি" || t == "ে" || t == "ৈ" { b.bijoyKar = t; b.bijoyAt = -1 }
        else if t == "র্" { let st = clusterStart(b.word); if st >= 0 { b.word.insert(contentsOf: S("র্"), at: st) } else { b.word += ts } }
        else if t == "া" && b.word.last == "ে" { b.word.removeLast(); b.word += S("ো") }
        else if t == "ৗ" && b.word.last == "ে" { b.word.removeLast(); b.word += S("ৌ") }
        else { b.word += ts }
    }

    /// Types a sequence of keys (tests).
    public static func type(_ mode: Mode, _ keys: [String]) -> String {
        var b = FixedBuffer(); for k in keys { append(mode, &b, k, afterLetter: false) }; b.flushBijoy(); return str(b.word)
    }
}
