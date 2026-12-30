import Foundation

// =================================================================== «আমার তথ্য» (port of V42.kt)

public enum InfoType: String, CaseIterable, Codable {
    case name, phone, email, addr
    public var bn: String { switch self { case .name: return "নাম"; case .phone: return "ফোন"; case .email: return "ইমেইল"; case .addr: return "ঠিকানা" } }
    public var en: String { switch self { case .name: return "Name"; case .phone: return "Phone"; case .email: return "Email"; case .addr: return "Address" } }
}

/// One saved detail with the user's own label («বাড়ি», «অফিস»…).
public struct InfoEntry: Equatable, Identifiable, Codable {
    public var id: String
    public var type: InfoType
    public var label: String
    public var value: String
    public init(id: String, type: InfoType, label: String, value: String) { self.id = id; self.type = type; self.label = label; self.value = value }
}

/// The saved list as JSON (same shape as Android: [{"id","t","l","v"}]), only ever stored sealed.
public enum InfoCodec {
    public static let MAX = 40
    public static let labelChips = [("নিজের", "Own"), ("বাড়ি", "Home"), ("অফিস", "Office"), ("অন্য", "Other")]
    public static func encode(_ l: [InfoEntry]) -> String {
        let arr = l.prefix(MAX).map { ["id": $0.id, "t": $0.type.rawValue, "l": $0.label, "v": $0.value] }
        let d = try! JSONSerialization.data(withJSONObject: Array(arr), options: [.sortedKeys])
        return String(data: d, encoding: .utf8)!
    }
    public static func decode(_ s: String?) -> [InfoEntry] {
        guard let s = s, !s.trimmingCharacters(in: .whitespaces).isEmpty, let d = s.data(using: .utf8),
              let arr = (try? JSONSerialization.jsonObject(with: d)) as? [Any] else { return [] }
        var out: [InfoEntry] = []
        for o in arr {
            guard let m = o as? [String: Any], let t = InfoType(rawValue: m["t"] as? String ?? "") else { continue }
            let v = (m["v"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines); if v.isEmpty { continue }
            let id = (m["id"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "e\(out.count)"
            out.append(InfoEntry(id: id, type: t, label: (m["l"] as? String ?? "").trimmingCharacters(in: .whitespaces), value: v))
            if out.count >= MAX { break }
        }
        return out
    }
    public static func newId(_ now: Date = Date(), _ n: Int) -> String { "e" + String(Int64(now.timeIntervalSince1970 * 1000), radix: 36) + String(n) }
    public static func chip(_ e: InfoEntry) -> String {
        let v = e.value.replacingOccurrences(of: "\n", with: " ").replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
        let t = e.label.isEmpty ? v : e.label + " · " + v
        return t.count > 30 ? String(t.prefix(28)) + "…" : t
    }
}

/// What kind of field the keyboard is typing into.
public enum Field { case text, email, phone, address, name, number, blocked }

public enum InfoMatch {
    public static let MIN = 2
    public static let MAX_CHIPS = 3

    /// iOS mapping (UIKeyboardType raw value, UITextContentType raw string, secure entry) → Field. Pure so it is
    /// unit-tested; the extension passes `textDocumentProxy` traits in.
    /// keyboardType: 1 asciiCapable, 2 numbersAndPunctuation, 3 URL, 4 numberPad, 5 phonePad, 6 namePhonePad,
    /// 7 emailAddress, 8 decimalPad, 9 twitter, 10 webSearch, 11 asciiCapableNumberPad.
    public static func field(keyboardType: Int, contentType: String?, secure: Bool, privateOn: Bool) -> Field {
        if privateOn || secure { return .blocked }
        switch contentType ?? "" {
        case "password", "newPassword", "oneTimeCode", "creditCardNumber": return .blocked
        case "emailAddress", "username": return .email
        case "telephoneNumber": return .phone
        case "fullStreetAddress", "streetAddressLine1", "streetAddressLine2", "addressCity", "postalCode", "location": return .address
        case "name", "givenName", "familyName", "middleName", "nickname", "namePrefix", "nameSuffix": return .name
        default: break
        }
        switch keyboardType {
        case 7: return .email
        case 5, 6: return .phone
        case 4, 8, 11: return .number
        default: return .text
        }
    }
    static func prefers(_ f: Field) -> InfoType? { switch f { case .email: return .email; case .phone: return .phone; case .address: return .addr; case .name: return .name; default: return nil } }
    static func allowed(_ f: Field, _ t: InfoType) -> Bool {
        switch f { case .blocked: return false; case .email: return t == .email; case .phone, .number: return t == .phone; default: return true }
    }

    public struct Hit: Equatable { public let entry: InfoEntry; public let replace: Int }

    static func sep(_ c: Unicode.Scalar) -> Bool { CharacterSet.whitespacesAndNewlines.contains(c) || ",;:/()[]<>\"'|।".unicodeScalars.contains(c) }
    static func norm(_ s: String) -> Scalars {
        var out = Scalars(); var sp = false
        for c in s.lowercased().unicodeScalars {
            if CharacterSet.whitespacesAndNewlines.contains(c) { if !sp && !out.isEmpty { out.append(" ") }; sp = true }
            else { out.append(c.isBanglaDigit ? sc(c.value - 0x09E6 + 48) : c); sp = false }
        }
        while out.last == " " { out.removeLast() }
        return out
    }
    static func alnum(_ s: Scalars) -> Int { s.filter { CharacterSet.alphanumerics.contains($0) }.count }
    static func digits(_ s: String) -> String { str(s.unicodeScalars.compactMap { $0.isAsciiDigit ? $0 : ($0.isBanglaDigit ? sc($0.value - 0x09E6 + 48) : nil) }) }
    static func starts(_ s: Scalars) -> [Int] { s.indices.filter { ($0 == 0 || sep(s[$0 - 1])) && !sep(s[$0]) } }
    static func startsAt(_ v: Scalars, _ t: Scalars, _ at: Int) -> Bool { at + t.count <= v.count && Array(v[at..<(at + t.count)]) == t }

    /// Saved entries that the text being typed starts (see Android InfoMatch.match).
    public static func match(_ entries: [InfoEntry], committed: String, typed: String, roman: String?, field f: Field) -> [Hit] {
        if f == .blocked || entries.isEmpty { return [] }
        let cl = committed.scalarCount
        var tails = [(committed + typed, cl)]
        if let r = roman, !r.isEmpty, r != typed { tails.append((committed + r, cl)) }
        let pref = prefers(f)
        var hits: [(Hit, Int)] = []
        for e in entries where allowed(f, e.type) {
            var best: Hit? = nil
            for (full, c) in tails {
                let h = e.type == .phone ? phoneHit(e, S(full), c) : textHit(e, S(full), c)
                if let h = h, best == nil || h.replace > best!.replace { best = h }
            }
            if let b = best { hits.append((b, e.type == pref ? 0 : 1)) }
        }
        return hits.enumerated().sorted { $0.element.1 != $1.element.1 ? $0.element.1 < $1.element.1 : $0.offset < $1.offset }.prefix(MAX_CHIPS).map { $0.element.0 }
    }

    static func textHit(_ e: InfoEntry, _ full: Scalars, _ cl: Int) -> Hit? {
        guard let last = full.last, !sep(last) else { return nil }
        let v = norm(e.value), vStarts = starts(v)
        let st = starts(full)
        if st.suffix(6).contains(where: { norm(str(full[$0...])) == v }) { return nil }
        for p in st.suffix(4) {
            let tail = Array(full[p...])
            if alnum(tail) < MIN { continue }
            let t = norm(str(tail))
            if t.isEmpty || t == v { continue }
            if vStarts.contains(where: { startsAt(v, t, $0) }) { return Hit(entry: e, replace: max(cl - p, 0)) }
        }
        return nil
    }

    static func phoneHit(_ e: InfoEntry, _ full: Scalars, _ cl: Int) -> Hit? {
        var i = full.count
        while i > 0 && (full[i - 1].isAsciiDigit || full[i - 1].isBanglaDigit || "+- ()".unicodeScalars.contains(full[i - 1])) { i -= 1 }
        while i < full.count && full[i] == " " { i += 1 }
        let tail = str(full[i...]); let d = digits(tail)
        if d.count < MIN { return nil }
        if let l = tail.unicodeScalars.last, !(l.isAsciiDigit || l.isBanglaDigit) { return nil }
        let pd = digits(e.value); if pd.isEmpty || d == pd { return nil }
        var groups = Set<Int>(); var n = 0; var prevDigit = false
        for c in e.value.unicodeScalars { let dg = c.isAsciiDigit || c.isBanglaDigit; if dg { if !prevDigit { groups.insert(n) }; n += 1 }; prevDigit = dg }
        let pds = S(pd), ds = S(d)
        var ok = pd.hasPrefix(d) || groups.contains(where: { startsAt(pds, ds, $0) }) || (d.count >= 4 && pd.contains(d))
        if !ok && d.hasPrefix("0") && d.count >= 3, let r = pd.range(of: String(d.dropFirst())) {
            let at = pd.distance(from: pd.startIndex, to: r.lowerBound); ok = at >= 1 && at <= 3
        }
        return ok ? Hit(entry: e, replace: max(cl - i, 0)) : nil
    }

    /// An empty field of a known kind offers its entries straight away.
    public static func offers(_ entries: [InfoEntry], _ f: Field) -> [InfoEntry] {
        guard let t = prefers(f) else { return [] }
        return Array(entries.filter { $0.type == t }.prefix(MAX_CHIPS))
    }
    /// «@mail», «@phone» …: every saved entry of the type the alias names.
    public static func alias(_ body: String, _ entries: [InfoEntry]) -> [String] {
        let b = body.lowercased(); if b.count < MIN { return [] }
        let types = Set(SmartTools.meAliases.filter { $0.1.contains { $0.hasPrefix(b) } }.map { $0.0 })
        return entries.filter { types.contains($0.type.rawValue) }.map { $0.value }
    }
    /// What a chip types: phone fields get the digits (and a leading +) only.
    public static func insertText(_ e: InfoEntry, _ f: Field) -> String {
        if e.type == .phone && (f == .phone || f == .number) { return (e.value.trimmingCharacters(in: .whitespaces).hasPrefix("+") ? "+" : "") + digits(e.value) }
        return e.value
    }
}
