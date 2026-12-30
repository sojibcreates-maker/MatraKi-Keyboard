import Foundation

/// Key-proximity weighted edit distance for English autocorrect, with a Bangla look-alike variant (port of Qwerty).
public enum Qwerty {
    static let near: [Bool] = {
        let rows = ["qwertyuiop", "asdfghjkl", "zxcvbnm"]; let offs: [Float] = [0, 0.5, 1.5]
        var px = [Float](repeating: 0, count: 26), py = [Float](repeating: 0, count: 26)
        for (r, row) in rows.enumerated() { for (i, c) in row.unicodeScalars.enumerated() { px[Int(c.value - 97)] = Float(i) + offs[r]; py[Int(c.value - 97)] = Float(r) } }
        var n = [Bool](repeating: false, count: 26 * 26)
        for a in 0..<26 { for b in 0..<26 where a != b { let dx = px[a] - px[b], dy = py[a] - py[b]; n[a * 26 + b] = dx * dx + dy * dy <= 1.3 * 1.3 } }
        return n
    }()
    static func ord(_ c: Unicode.Scalar) -> Int { c.v >= 97 && c.v <= 122 ? Int(c.v - 97) : (c.v >= 65 && c.v <= 90 ? Int(c.v - 65) : -1) }
    public static func neighbours(_ a: Unicode.Scalar, _ b: Unicode.Scalar) -> Bool { let x = ord(a); if x < 0 { return false }; let y = ord(b); return y >= 0 && near[x * 26 + y] }

    static let bnPair: [Bool] = {
        let groups = ["িী", "ুূ", "নণ", "সশষ", "জয", "র\u{09DC}\u{09DD}", "ত\u{09CE}", "ঙং", "ইঈ", "উঊ", "েৈ", "োৌ", "ছচ", "বভ", "দধ", "গঘ", "কখ", "টঠ", "পফ"]
        var p = [Bool](repeating: false, count: 128 * 128)
        for g in groups { for a in g.unicodeScalars { for b in g.unicodeScalars where a != b { p[Int(a.v - 0x0980) * 128 + Int(b.v - 0x0980)] = true } } }
        return p
    }()
    public static func bnSimilar(_ a: Unicode.Scalar, _ b: Unicode.Scalar) -> Bool {
        let x = Int(a.v) - 0x0980, y = Int(b.v) - 0x0980
        return x >= 0 && x < 128 && y >= 0 && y < 128 && bnPair[x * 128 + y]
    }
    static func subCost(_ a: Unicode.Scalar, _ b: Unicode.Scalar) -> Float {
        if a == b { return 0 }
        if a.v < 0x0980 && a.lowerAscii == b.lowerAscii { return 0 }
        if a.v < 0x80 { return neighbours(a, b) ? 0.45 : 1 }
        if bnSimilar(a, b) { return 0.5 }
        return 1
    }

    /// Cost of turning [typed] into the dictionary [word]; > cap as soon as it can only exceed it.
    public static func distance(_ typedS: String, _ wordS: String, cap: Float) -> Float {
        let typed = S(typedS), word = S(wordS)
        return distance(typed, word, cap: cap)
    }
    static func distance(_ typed: Scalars, _ word: Scalars, cap: Float) -> Float {
        let n = typed.count, m = word.count
        if n == 0 { return Float(m) }; if m == 0 { return Float(n) }
        var p2 = [Float](repeating: 0, count: m + 1), p1 = [Float](repeating: 0, count: m + 1), cur = [Float](repeating: 0, count: m + 1)
        for j in 1...m { p1[j] = p1[j - 1] + insCost(word, j - 1) }
        for i in 1...n {
            let a = typed[i - 1]
            cur[0] = p1[0] + delCost(typed, i - 1, word, 0)
            var rowMin = cur[0]
            for j in 1...m {
                let b = word[j - 1]
                var v = p1[j - 1] + (a == b ? 0 : subCost(a, b))
                let del = p1[j] + delCost(typed, i - 1, word, j); if del < v { v = del }
                let ins = cur[j - 1] + insCost(word, j - 1); if ins < v { v = ins }
                if i > 1 && j > 1 && a == word[j - 2] && typed[i - 2] == b && a != b { let t = p2[j - 2] + 0.6; if t < v { v = t } }
                cur[j] = v; if v < rowMin { rowMin = v }
            }
            if rowMin > cap { return cap + 1 }
            let t = p2; p2 = p1; p1 = cur; cur = t
        }
        return p1[m]
    }
    static func insCost(_ w: Scalars, _ j: Int) -> Float {
        let c = w[j]
        if c == "'" || c == "-" { return 0.3 }
        if j > 0 && w[j - 1] == c { return 0.45 }
        return 0.9
    }
    static func delCost(_ t: Scalars, _ i: Int, _ w: Scalars, _ j: Int) -> Float {
        let c = t[i]
        if i > 0 && t[i - 1] == c { return 0.45 }
        if (j > 0 && neighbours(c, w[j - 1])) || (j < w.count && neighbours(c, w[j])) { return 0.7 }
        return 1
    }
    public static func maxCost(_ len: Int) -> Float { len <= 2 ? 0.45 : len == 3 ? 0.6 : len <= 5 ? 1.0 : len <= 7 ? 1.5 : 2.0 }
    public static func maxSuggestCost(_ len: Int) -> Float { len <= 2 ? 0.5 : len == 3 ? 1.0 : len <= 5 ? 1.5 : len <= 7 ? 2.0 : 2.5 }
    /// 32-bit set of the characters of a word (ASCII letters 0–25, other scripts by code point mod 32).
    public static func mask(_ w: String) -> Int32 {
        var m: UInt32 = 0
        for c in w.unicodeScalars { let l = c.lowerAscii; m |= 1 << (l.v >= 97 && l.v <= 122 ? (l.v - 97) : (l.v & 31)) }
        return Int32(bitPattern: m)
    }
}

public enum EnAuto {
    public static let contractions: [String: String] = [
        "dont": "don't", "cant": "can't", "wont": "won't", "im": "I'm", "ive": "I've", "isnt": "isn't",
        "arent": "aren't", "wasnt": "wasn't", "werent": "weren't", "hasnt": "hasn't", "havent": "haven't",
        "hadnt": "hadn't", "doesnt": "doesn't", "didnt": "didn't", "couldnt": "couldn't", "shouldnt": "shouldn't",
        "wouldnt": "wouldn't", "mustnt": "mustn't", "neednt": "needn't", "youre": "you're", "youve": "you've",
        "youll": "you'll", "youd": "you'd", "theyre": "they're", "theyve": "they've", "theyll": "they'll",
        "theyd": "they'd", "thats": "that's", "whats": "what's", "wheres": "where's", "theres": "there's",
        "heres": "here's", "whos": "who's", "hows": "how's", "whens": "when's", "whys": "why's", "shes": "she's",
        "hes": "he's", "aint": "ain't", "yall": "y'all", "itll": "it'll", "thatll": "that'll", "wed": "we'd",
        "weve": "we've", "itd": "it'd", "shouldve": "should've", "couldve": "could've", "wouldve": "would've",
        "mightve": "might've", "mustve": "must've", "lets": "let's", "i'm": "I'm", "i've": "I've", "i'll": "I'll", "i'd": "I'd",
    ]
    static let ambiguous: Set<String> = ["cant", "wont", "wed", "lets", "hes", "shes", "whos", "hows", "whens", "whys", "itd", "youd", "theyd"]

    /// The cased fix (contraction or the pronoun I) and whether it is safe to apply automatically.
    public static func fix(_ typed: String) -> (String, Bool)? {
        if typed.isEmpty || typed.count > 12 { return nil }
        let lower = typed.lowercased()
        if lower == "i" { return ("I", true) }
        guard let c = contractions[lower] else { return nil }
        let cased: String
        if typed.count > 1 && typed.allSatisfy({ $0.isUppercase || $0 == "'" }) { cased = c.uppercased() }
        else if typed.first!.isUppercase { cased = c.prefix(1).uppercased() + c.dropFirst() }
        else { cased = c }
        return (cased, !ambiguous.contains(lower))
    }

    public static func decide(_ typed: String, known: Bool, _ corr: [Candidate]) -> String? {
        if known || typed.count < 3 || corr.isEmpty { return nil }
        if typed.dropFirst().contains(where: { $0.isUppercase }) && !typed.allSatisfy({ $0.isUppercase }) { return nil }
        if typed.contains(where: { $0.isNumber }) { return nil }
        let best = corr[0]
        if best.dist > Qwerty.maxCost(typed.count) { return nil }
        if typed.count <= 4, corr.count > 1, corr[1].dist <= best.dist, best.score - corr[1].score < 0.3 { return nil }
        return best.word
    }

    public static func applyCase(_ typed: String, _ w: String) -> String {
        if typed.count > 1 && typed.allSatisfy({ $0.isUppercase }) { return w.uppercased() }
        if typed.first?.isUppercase == true { return w.prefix(1).uppercased() + w.dropFirst() }
        return w
    }
}

public enum Suggest {
    public static let MAX = 8
    public static func rank(_ typed: String, _ completions: [Candidate], _ typos: [Candidate], _ predicted: [String],
                            context: (String) -> Float, limit: Int = MAX, freqOf: (String) -> Float = { _ in 6 }) -> [String] {
        var best: [String: Float] = [:]; var order: [String] = []
        func add(_ w: String, _ s: Float) { if let o = best[w] { if s > o { best[w] = s } } else { best[w] = s; order.append(w) } }
        for c in completions { let exact = c.word.caseInsensitiveCompare(typed) == .orderedSame; add(c.word, c.score + context(c.word) + (exact ? 1.5 : 0)) }
        for c in typos { add(c.word, c.score + context(c.word) - 0.5) }
        let lt = typed.lowercased()
        for p in predicted where !lt.isEmpty && p.scalarCount > lt.scalarCount && p.lowercased().hasScalarPrefix(lt) { add(p, max(freqOf(p), 3) + context(p) + 0.3) }
        // stable sort (equal scores keep first-seen order, like LinkedHashMap + sortedByDescending)
        return order.enumerated().sorted { a, b in let x = best[a.element]!, y = best[b.element]!; return x != y ? x > y : a.offset < b.offset }
            .prefix(limit).map { $0.element }
    }
    public static func contextBonus(_ count: Int, _ learned: Int) -> Float {
        var b: Float = 0
        if count > 0 { b += 1.2 + log(Float(count)) * 0.25 }
        if learned > 0 { b += 2 + log(Float(learned)) * 0.8 }
        return min(b, 7)
    }
}
