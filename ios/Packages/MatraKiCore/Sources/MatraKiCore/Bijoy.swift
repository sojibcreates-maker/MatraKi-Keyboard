import Foundation

/// Bijoy (SutonnyMJ ASCII) ⇄ Unicode Bangla converter, both directions, offline (port of android Bijoy.kt).
public enum Bijoy {
    static let H: Unicode.Scalar = "\u{09CD}"
    static let NUKTA: Unicode.Scalar = "\u{09BC}"
    static let REPH: Unicode.Scalar = "\u{E000}"
    static let ZWNJ: Unicode.Scalar = "\u{200C}"
    static let ZWJ: Unicode.Scalar = "\u{200D}"

    static let fwd: [String: String] = {
        var m = Dictionary(BijoyTables.fwd, uniquingKeysWith: { _, b in b })
        m["o"] = "\u{09A1}\u{09BC}"; m["p"] = "\u{09A2}\u{09BC}"; m["q"] = "\u{09AF}\u{09BC}"
        m["\u{00A9}"] = String(REPH)
        return m
    }()
    static let rev: [String: String] = {
        var m = Dictionary(BijoyTables.rev, uniquingKeysWith: { _, b in b })
        m["\u{09A1}\u{09BC}"] = "o"; m["\u{09A2}\u{09BC}"] = "p"; m["\u{09AF}\u{09BC}"] = "q"
        m["\u{09DC}"] = "o"; m["\u{09DD}"] = "p"; m["\u{09DF}"] = "q"
        m["\u{09CD}"] = "&"
        return m
    }()
    static let fwdMax = fwd.keys.map { $0.unicodeScalars.count }.max()!
    static let revMax = rev.keys.map { $0.unicodeScalars.count }.max()!

    static func isConsonant(_ c: Unicode.Scalar) -> Bool { (c.v >= 0x0995 && c.v <= 0x09B9) || c.v == 0x09CE || (c.v >= 0x09DC && c.v <= 0x09DF) }
    static func isPreKar(_ c: Unicode.Scalar) -> Bool { c.v == 0x09BF || c.v == 0x09C7 || c.v == 0x09C8 }
    static func isPostKar(_ c: Unicode.Scalar) -> Bool { [0x09BE, 0x09C0, 0x09C1, 0x09C2, 0x09C3, 0x09D7, 0x09CB, 0x09CC].contains(c.v) }
    static func isKar(_ c: Unicode.Scalar) -> Bool { isPreKar(c) || isPostKar(c) }
    static func isSign(_ c: Unicode.Scalar) -> Bool { c.v == 0x0981 || c.v == 0x0982 || c.v == 0x0983 }

    /// Looks like Bijoy text: Latin letters only, with the typical kar/juktakkhor glyph letters.
    public static func looksBijoy(_ s: String) -> Bool {
        let u = S(s)
        if u.contains(where: { $0.isBangla }) { return false }
        let letters = u.filter { CharacterSet.letters.contains($0) || ($0.v >= 0x80 && $0.v <= 0x2122) }.count
        if letters < 2 { return false }
        let markSet = Set(S("vwxy\u{2021}\u{2020}\u{00A8}\u{00A9}\u{00AA}\u{00D6}\u{2026}|"))
        let marks = u.filter { markSet.contains($0) }.count
        return marks * 6 >= letters
    }

    static func clusterEnd(_ s: Scalars, _ i: Int) -> Int {
        var j = i
        if j >= s.count || !isConsonant(s[j]) { return i }
        j += 1
        if j < s.count && s[j] == NUKTA { j += 1 }
        while j + 1 < s.count && s[j] == H && isConsonant(s[j + 1]) {
            j += 2
            if j < s.count && s[j] == NUKTA { j += 1 }
        }
        return j
    }

    static func replaceAll(_ s: Scalars, _ a: Scalars, _ b: Scalars) -> Scalars {
        if a.isEmpty || s.count < a.count { return s }
        var out = Scalars(); out.reserveCapacity(s.count)
        var i = 0
        while i < s.count {
            if i + a.count <= s.count && Array(s[i..<(i + a.count)]) == a { out += b; i += a.count } else { out.append(s[i]); i += 1 }
        }
        return out
    }
    static func indexOf(_ s: Scalars, _ a: Scalars, from: Int = 0) -> Int {
        if a.isEmpty || s.count < a.count { return -1 }
        var i = from
        while i + a.count <= s.count { if Array(s[i..<(i + a.count)]) == a { return i }; i += 1 }
        return -1
    }

    public static func toUnicode(_ src: String) -> String {
        if src.isEmpty { return src }
        var s = S(src)
        for (a, b) in BijoyTables.pre { s = replaceAll(s, S(a), S(b)) }
        var m = Scalars(); m.reserveCapacity(s.count * 2)
        var i = 0
        while i < s.count {
            var done = false
            var len = min(fwdMax, s.count - i)
            while len > 0 {
                if let v = fwd[str(s[i..<(i + len)])] { m += S(v); i += len; done = true; break }
                len -= 1
            }
            if !done { m.append(s[i]); i += 1 }
        }
        // half-forms followed by a phala glyph give a double হসন্ত
        while true { let k = indexOf(m, [H, H]); if k < 0 { break }; m.remove(at: k) }
        // pre-base kars move after the consonant cluster; ে+া → ো, ে+ৗ → ৌ
        var a = Scalars(); a.reserveCapacity(m.count)
        i = 0
        while i < m.count {
            let c = m[i]
            if isPreKar(c) {
                var k = i + 1
                var signs = Scalars()
                while k < m.count && m[k] == "\u{0981}" { signs.append(m[k]); k += 1 }
                let e = clusterEnd(m, k)
                if e > k {
                    a += m[k..<e]
                    var next = e
                    let reph = next < m.count && m[next] == REPH
                    if reph { next += 1 }
                    if c == "\u{09C7}" && next < m.count && m[next] == "\u{09BE}" { a.append("\u{09CB}"); next += 1 }
                    else if c == "\u{09C7}" && next < m.count && m[next] == "\u{09D7}" { a.append("\u{09CC}"); next += 1 }
                    else { a.append(c) }
                    if reph { a.append(REPH) }
                    a += signs
                    i = next; continue
                }
                a.append(c); a += signs; i = k; continue
            }
            a.append(c); i += 1
        }
        // reph: র্ goes in front of the cluster it was typed after
        var b = a
        var p = b.firstIndex(of: REPH) ?? -1
        while p >= 0 {
            b.remove(at: p)
            var q = p
            while q > 0 && (isKar(b[q - 1]) || isSign(b[q - 1])) { q -= 1 }
            var st = q
            while true {
                var t = st
                if t > 0 && b[t - 1] == NUKTA { t -= 1 }
                if t > 0 && isConsonant(b[t - 1]) { t -= 1 } else { break }
                st = t
                if st >= 2 && b[st - 1] == H {
                    var t2 = st - 1
                    if t2 > 0 && b[t2 - 1] == NUKTA { t2 -= 1 }
                    if t2 > 0 && isConsonant(b[t2 - 1]) { st -= 1; continue }
                }
                break
            }
            b.insert(contentsOf: ["\u{09B0}", H], at: st)
            p = b.firstIndex(of: REPH) ?? -1
        }
        var outS = replaceAll(b, [H, H], [H])
        outS = replaceAll(outS, ["\u{0985}", "\u{09BE}"], ["\u{0986}"])
        var out = str(outS)
        out = Rx("([\u{09BE}\u{09C0}\u{09C1}\u{09C2}\u{09C3}])\u{09CD}([\u{0995}-\u{09B9}])").replace(out) { "\u{09CD}" + $0[2] + $0[1] }
        out = Rx("([\u{09E6}-\u{09EF} ])\u{0983}").replace(out) { $0[1] + ":" }
        return out
    }

    static func revLookup(_ s: Scalars, _ from: Int, _ to: Int, _ out: inout Scalars) {
        var i = from
        while i < to {
            var len = min(revMax, to - i)
            var done = false
            while len > 0 {
                if let v = rev[str(s[i..<(i + len)])] { out += S(v); i += len; done = true; break }
                len -= 1
            }
            if !done { out.append(s[i]); i += 1 }
        }
    }

    public static func toBijoy(_ src: String) -> String {
        if src.isEmpty { return src }
        var s = S(src)
        s = replaceAll(s, ["\u{09DC}"], ["\u{09A1}", NUKTA]); s = replaceAll(s, ["\u{09DD}"], ["\u{09A2}", NUKTA]); s = replaceAll(s, ["\u{09DF}"], ["\u{09AF}", NUKTA])
        s = replaceAll(s, ["\u{09CB}"], ["\u{09C7}", "\u{09BE}"]); s = replaceAll(s, ["\u{09CC}"], ["\u{09C7}", "\u{09D7}"])
        s = replaceAll(s, ["\u{09B0}", ZWNJ, H, "\u{09AF}"], ["\u{09B0}", H, ZWNJ, "\u{09AF}"])
        var out = Scalars()
        var i = 0
        while i < s.count {
            let c = s[i]
            if c == ZWJ { i += 1; continue }
            if c == "\u{09B0}" && i + 2 < s.count && s[i + 1] == H && s[i + 2] == ZWNJ { out.append("i"); i += 3; continue }
            var reph = false
            var st = i
            if c == "\u{09B0}" && i + 2 < s.count && s[i + 1] == H && isConsonant(s[i + 2]) { reph = true; st = i + 2 }
            if isConsonant(s[st]) {
                let e = clusterEnd(s, st)
                var k = e
                var preKar: Unicode.Scalar? = nil, postKar: Unicode.Scalar? = nil
                if k < s.count && isPreKar(s[k]) {
                    preKar = s[k]; k += 1
                    if preKar == "\u{09C7}" && k < s.count && (s[k] == "\u{09BE}" || s[k] == "\u{09D7}") { postKar = s[k]; k += 1 }
                } else if k < s.count && isPostKar(s[k]) { postKar = s[k]; k += 1 }
                if let pk = preKar, let r = rev[String(pk)] { out += S(r) }
                let withKar: String? = (postKar != nil && preKar == nil) ? rev[str(s[st..<e]) + String(postKar!)] : nil
                if let wk = withKar {
                    out += S(wk); if reph { out.append("\u{00A9}") }
                } else {
                    revLookup(s, st, e, &out)
                    if reph { out.append("\u{00A9}") }
                    if let pk = postKar, let r = rev[String(pk)] { out += S(r) }
                }
                i = k; continue
            }
            if c == ZWNJ { i += 1; continue }
            revLookup(s, i, i + 1, &out); i += 1
        }
        return str(out)
    }
}
