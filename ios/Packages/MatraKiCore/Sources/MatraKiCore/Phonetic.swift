import Foundation

/// Avro-style phonetic transliterator (Roman → Bangla) and the loose "sound key" used to match dictionary words
/// against sloppy Roman spelling. Port of android/.../Phonetic.kt (same tables, same results).
public enum Phonetic {
    public static let HASANT: Unicode.Scalar = "\u{09CD}"
    public static let NUKTA: Unicode.Scalar = "\u{09BC}"

    struct V { let full: String; let kar: String }

    static let vowels: [String: V] = [
        "rri": V(full: "ঋ", kar: "ৃ"),
        "OI": V(full: "ঐ", kar: "ৈ"), "oi": V(full: "ঐ", kar: "ৈ"),
        "OU": V(full: "ঔ", kar: "ৌ"), "ou": V(full: "ঔ", kar: "ৌ"),
        "ee": V(full: "ঈ", kar: "ী"), "oo": V(full: "উ", kar: "ু"),
        "I": V(full: "ঈ", kar: "ী"), "U": V(full: "ঊ", kar: "ূ"), "O": V(full: "ও", kar: "ো"),
        "a": V(full: "আ", kar: "া"), "A": V(full: "আ", kar: "া"),
        "i": V(full: "ই", kar: "ি"), "u": V(full: "উ", kar: "ু"),
        "e": V(full: "এ", kar: "ে"), "E": V(full: "এ", kar: "ে"),
    ]

    static let consonants: [String: String] = [
        "kkh": "ক্ষ", "kSh": "ক্ষ", "kh": "খ", "k": "ক", "q": "ক", "K": "খ",
        "gh": "ঘ", "gg": "জ্ঞ", "g": "গ", "G": "গ", "Ng": "ঙ",
        "ch": "ছ", "c": "চ", "C": "চ",
        "jh": "ঝ", "j": "জ", "J": "জ", "NG": "ঞ",
        "Th": "ঠ", "T": "ট", "Dh": "ঢ", "D": "ড", "N": "ণ",
        "th": "থ", "t``": "ৎ", "t": "ত", "dh": "ধ", "d": "দ", "n": "ন",
        "ph": "ফ", "f": "ফ", "F": "ফ", "p": "প", "P": "প",
        "bh": "ভ", "v": "ভ", "V": "ভ", "b": "ব", "B": "ব",
        "m": "ম", "M": "ম", "z": "য", "r": "র", "l": "ল", "L": "ল",
        "Sh": "ষ", "sh": "শ", "S": "শ", "s": "স",
        "h": "হ", "H": "হ", "Rh": "ঢ়", "R": "ড়", "x": "ক্স", "X": "ক্স",
    ]

    static let conjuncts: Set<String> = {
        let src = "ক্ক ক্ট ক্ত ক্ন ক্ব ক্ম ক্ল ক্ষ ক্স গ্গ গ্ধ গ্ন গ্ব গ্ম গ্ল ঘ্ন ঙ্ক ঙ্খ ঙ্গ ঙ্ঘ চ্চ চ্ছ চ্ঞ জ্জ জ্ঝ জ্ঞ জ্ব " +
            "ঞ্চ ঞ্ছ ঞ্জ ঞ্ঝ ট্ট ড্ড ণ্ট ণ্ঠ ণ্ড ণ্ণ ণ্ম ত্ত ত্থ ত্ন ত্ব ত্ম দ্গ দ্দ দ্ধ দ্ব দ্ভ দ্ম ধ্ন ধ্ব " +
            "ন্ট ন্ঠ ন্ড ন্ত ন্থ ন্দ ন্ধ ন্ন ন্ব ন্ম ন্স প্ট প্ত প্ন প্প প্ল প্স ফ্ল ব্জ ব্দ ব্ধ ব্ব ব্ল ভ্ল " +
            "ম্ন ম্প ম্ফ ম্ব ম্ভ ম্ম ম্ল ল্ক ল্গ ল্ট ল্ড ল্প ল্ফ ল্ব ল্ম ল্ল শ্চ শ্ছ শ্ন শ্ব শ্ম শ্ল " +
            "ষ্ক ষ্ট ষ্ঠ ষ্ণ ষ্প ষ্ফ ষ্ম স্ক স্খ স্ট স্ত স্থ স্ন স্প স্ফ স্ব স্ম স্ল হ্ণ হ্ন হ্ব হ্ম হ্ল"
        return Set(splitScalars(src).map { let a = S($0); return str([a[0], a[2]]) })
    }()

    public static func isConsonant(_ c: Unicode.Scalar) -> Bool {
        (c.v >= 0x0995 && c.v <= 0x09B9) || c.v == 0x09DC || c.v == 0x09DD || c.v == 0x09DF || c == "ৎ"
    }

    static func canJoin(_ a: Unicode.Scalar, _ b: Unicode.Scalar) -> Bool {
        if a == "ৎ" || b == "ৎ" || a == NUKTA || b == NUKTA { return false }
        if a == "র" && b != "র" { return true }
        if b == "র" && a != "র" { return true }
        return conjuncts.contains(str([a, b]))
    }

    /// Transliterate one Roman word to Bangla.
    public static func convert(_ inputStr: String, banglaDigits: Bool = true) -> String {
        let input = S(inputStr)
        var out = Scalars()
        var state = 0 // 0 start, 1 after consonant, 2 after vowel/sign, 3 inherent vowel
        var lastCons: Unicode.Scalar = " "
        var i = 0
        let n = input.count
        while i < n {
            var matched = false
            var len = 3
            lenLoop: while len >= 1 {
                defer { len -= 1 }
                if i + len > n { continue }
                let tok = str(input[i..<(i + len)])
                if tok == "o" {
                    if state == 1 { state = 3 } else if state == 0 { out.append("অ"); state = 2 } else { out.append("ও"); state = 2 }
                    i += 1; matched = true; break lenLoop
                }
                let v = vowels[tok] ?? (len == 1 ? vowels[tok.lowercased()] : nil)
                if let v = v {
                    out.append(contentsOf: S(state == 1 ? v.kar : v.full))
                    state = 2; i += len; matched = true; break lenLoop
                }
                if tok == "ng" { out.append("ং"); state = 2; i += 2; matched = true; break lenLoop }
                if len == 1 && (tok == "w" || tok == "W") {
                    if state == 1 { out.append(HASANT); out.append("ব"); lastCons = "ব" } else {
                        let nx: Unicode.Scalar? = i + 1 < n ? input[i + 1] : nil
                        switch nx {
                        case "a": out.append(contentsOf: S("ওয়া")); i += 1; state = 2
                        case "e": out.append(contentsOf: S("ওয়ে")); i += 1; state = 2
                        case "i": out.append(contentsOf: S("উই")); i += 1; state = 2
                        default: out.append("ও"); state = 2
                        }
                    }
                    i += 1; matched = true; break lenLoop
                }
                if len == 1 && (tok == "y" || tok == "Y") {
                    if state == 1 { out.append(HASANT); out.append("য") } else { out.append(contentsOf: S("য়")); lastCons = NUKTA }
                    state = 1; i += 1; matched = true; break lenLoop
                }
                if len == 1 && tok == "Z" {
                    if state == 1 { out.append(HASANT); out.append("য") } else { out.append("য") }
                    state = 1; i += 1; matched = true; break lenLoop
                }
                let c = consonants[tok] ?? (len == 1 ? consonants[tok.lowercased()] : nil)
                if let c = c {
                    let cs = S(c)
                    if state == 1 && !cs.contains(NUKTA) && canJoin(lastCons, cs[0]) { out.append(HASANT) }
                    out.append(contentsOf: cs)
                    lastCons = cs.last!; state = (c == "ৎ") ? 2 : 1
                    i += len; matched = true; break lenLoop
                }
            }
            if !matched {
                let ch = input[i]
                if ch.isAsciiDigit && banglaDigits { out.append(sc(0x09E6 + ch.value - 48)) }
                else if ch == "`" {}
                else { out.append(ch) }
                state = 2; i += 1
            }
        }
        return str(out)
    }

    // ---------------- sound key / signature ----------------

    static func consClass(_ c: Unicode.Scalar) -> Unicode.Scalar {
        switch c {
        case "ক", "খ": return "k"
        case "গ", "ঘ": return "g"
        case "ঙ", "ং": return "N"
        case "চ", "ছ": return "c"
        case "জ", "ঝ", "য": return "j"
        case "ট", "ঠ", "ত", "থ", "ৎ": return "t"
        case "ড", "ঢ", "দ", "ধ": return "d"
        case "ণ", "ন", "ঞ": return "n"
        case "প", "ফ": return "p"
        case "ব", "ভ": return "b"
        case "ম": return "m"
        case "র", "\u{09DC}", "\u{09DD}": return "r"
        case "ল": return "l"
        case "শ", "ষ", "স": return "s"
        case "হ": return "h"
        case "\u{09DF}": return "y"
        default: return "?"
        }
    }

    static func vowelClass(_ c: Unicode.Scalar) -> Unicode.Scalar {
        switch c {
        case "অ", "ও", "ো": return "5"
        case "আ", "া": return "1"
        case "ই", "ঈ", "ি", "ী": return "2"
        case "উ", "ঊ", "ু", "ূ": return "3"
        case "এ", "ে", "ৈ", "ঐ": return "4"
        case "ঔ", "ৌ": return "7"
        default: return " "
        }
    }

    static func isVowelSign(_ c: Unicode.Scalar) -> Bool { (c.v >= 0x09BE && c.v <= 0x09CC) || c.v == 0x09D7 }
    static func isIndepVowel(_ c: Unicode.Scalar) -> Bool { c.v >= 0x0985 && c.v <= 0x0994 }

    /// Signature: consonant classes (letters) + vowel classes (digits), inherent vowel = "0".
    public static func signature(_ ws: String) -> String {
        let w = S(ws)
        var sb = Scalars()
        var i = 0
        let n = w.count
        func inherent(_ i: Int) {
            if i >= n { sb.append("0"); return }
            let nx = w[i]
            if nx == HASANT || isVowelSign(nx) || nx == "ৃ" { return }
            sb.append("0")
        }
        while i < n {
            let c = w[i]
            if c == "ক" && i + 2 < n && w[i + 1] == HASANT && w[i + 2] == "ষ" { sb.append("k"); i += 3; inherent(i); continue }
            if c == "জ" && i + 2 < n && w[i + 1] == HASANT && w[i + 2] == "ঞ" { sb.append("g"); i += 3; inherent(i); continue }
            if c == HASANT && i + 1 < n && (w[i + 1] == "য" || w[i + 1] == "ব") && !(i > 0 && w[i - 1] == "র") { i += 2; inherent(i); continue }
            if c == "ঋ" || c == "ৃ" { sb.append("r"); sb.append("2"); i += 1; continue }
            if c == "ং" { sb.append("N"); i += 1; continue }
            if isConsonant(c) {
                if i + 1 < n && w[i + 1] == NUKTA {
                    sb.append(c == "য" ? "y" : (c == "ড" || c == "ঢ") ? "r" : consClass(c)); i += 2
                    inherent(i); continue
                }
                sb.append(consClass(c)); i += 1
                if c != "ৎ" { inherent(i) }
                continue
            }
            if isIndepVowel(c) || isVowelSign(c) {
                let v = vowelClass(c); if v != " " { sb.append(v) }
                i += 1; continue
            }
            i += 1
        }
        return str(sb)
    }

    /// Key used for dictionary lookup: initial-vowel marker + collapsed consonant classes.
    public static func keyOf(_ sig: String) -> String {
        var sb = Scalars()
        let s = S(sig)
        if let f = s.first, f.isAsciiDigit { sb.append("V") }
        var last: Unicode.Scalar = " "
        for ch in s {
            if ch.isAsciiDigit { continue }
            if ch == last { continue }
            sb.append(ch); last = ch
        }
        return str(sb)
    }

    /// Weighted edit distance between two signatures (only the first bLen scalars of b).
    public static func distance(_ aS: String, _ bS: String, bLen: Int? = nil) -> Float {
        let a = S(aS), b = S(bS)
        let n = a.count, m = min(bLen ?? b.count, b.count)
        var prev = [Float](repeating: 0, count: m + 1), cur = [Float](repeating: 0, count: m + 1)
        if m > 0 { for j in 1...m { prev[j] = prev[j - 1] + indel(b[j - 1]) } }
        if n > 0 {
            for i in 1...n {
                cur[0] = prev[0] + indel(a[i - 1])
                if m > 0 {
                    for j in 1...m {
                        let s = prev[j - 1] + sub(a[i - 1], b[j - 1])
                        let d = prev[j] + indel(a[i - 1])
                        let ins = cur[j - 1] + indel(b[j - 1])
                        cur[j] = min(s, d, ins)
                    }
                }
                swap(&prev, &cur)
            }
        }
        return prev[m]
    }

    static func indel(_ c: Unicode.Scalar) -> Float { c == "0" ? 0.15 : (c.isAsciiDigit ? 0.8 : 0.6) }

    static func sub(_ a: Unicode.Scalar, _ b: Unicode.Scalar) -> Float {
        if a == b { return 0 }
        let ad = a.isAsciiDigit, bd = b.isAsciiDigit
        if ad && bd {
            if (a == "0" && b == "5") || (a == "5" && b == "0") { return 0.1 }
            if a == "0" || b == "0" { return 0.7 }
            if (a == "2" && b == "4") || (a == "4" && b == "2") { return 0.7 }
            return 0.9
        }
        if ad != bd { return 1.2 }
        return 1.0
    }

    /// Roman patterns that become special text in phonetic mode: 500tk → ৳৫০০, 1la → ১লা, 21she → ২১শে.
    public static func special(_ roman: String) -> String? {
        if let g = Rx("^(\\d+(?:\\.\\d+)?)(tk|taka)$", .caseInsensitive).groups(roman) { return "৳" + Digits.bangla(g[1]) }
        if let g = Rx("^(\\d+)(la|ra|tha|i|she|shey|e|o)$", .caseInsensitive).groups(roman) {
            let suf: String
            switch g[2].lowercased() { case "la": suf = "লা"; case "ra": suf = "রা"; case "tha": suf = "ঠা"; case "i": suf = "ই"; case "she", "shey": suf = "শে"; case "e": suf = "এ"; default: suf = "ও" }
            return Digits.bangla(g[1]) + suf
        }
        return nil
    }
}
