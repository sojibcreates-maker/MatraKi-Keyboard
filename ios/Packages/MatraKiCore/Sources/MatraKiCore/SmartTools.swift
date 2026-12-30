import Foundation

/// Inline calculator, units, Bangla dates, snippets, emoji shortcodes, spelling fixes and the v4.2 smart chips
/// (port of SmartTools.kt + Smart42 in V42.kt).
public enum SmartTools {
    public static let snippets: [String: String] = Dictionary(SmartData.snippets, uniquingKeysWith: { a, _ in a })
    public static let shortcodes: [String: String] = Dictionary(SmartData.shortcodes, uniquingKeysWith: { a, _ in a })
    public static let wordEmoji: [String: String] = Dictionary(SmartData.wordEmoji, uniquingKeysWith: { a, _ in a })
    public static let spelling: [String: String] = Dictionary(SmartData.spelling, uniquingKeysWith: { a, _ in a })

    public static func fmt(_ v: Double, bangla: Bool) -> String {
        var r: String
        if abs(v - v.rounded()) < 1e-9 { r = String(Int64(v.rounded())) }
        else {
            r = String(format: "%.4f", v)
            while r.hasSuffix("0") { r.removeLast() }
            if r.hasSuffix(".") { r.removeLast() }
        }
        return bangla ? Digits.bangla(r) : r
    }

    struct P {
        let s: [Character]; var i = 0
        init(_ s: String) { self.s = Array(s) }
        func peek() -> Character { i < s.count ? s[i] : "\0" }
        mutating func expr() throws -> Double {
            var v = try term()
            while true { switch peek() { case "+": i += 1; v += try term(); case "-": i += 1; v -= try term(); default: return v } }
        }
        mutating func term() throws -> Double {
            var v = try factor()
            while true {
                switch peek() {
                case "*", "x", "×": i += 1; v *= try factor()
                case "/", "÷": i += 1; v /= try factor()
                default: return v
                }
            }
        }
        mutating func factor() throws -> Double { var b = try unary(); if peek() == "^" { i += 1; b = pow(b, try factor()) }; return b }
        mutating func unary() throws -> Double {
            switch peek() { case "-": i += 1; return -(try unary()); case "+": i += 1; return try unary(); default: return try postfix() }
        }
        mutating func postfix() throws -> Double { var v = try atom(); while peek() == "%" { i += 1; v /= 100 }; return v }
        mutating func atom() throws -> Double {
            if peek() == "(" { i += 1; let v = try expr(); if peek() == ")" { i += 1 }; return v }
            let st = i
            while peek().isASCII && (peek().isNumber || peek() == ".") { i += 1 }
            if st == i { throw NSError(domain: "calc", code: 1) }
            guard let d = Double(String(s[st..<i])) else { throw NSError(domain: "calc", code: 2) }
            return d
        }
    }

    public static func calc(_ expr: String) -> Double? {
        let s = Digits.ascii(expr).replacingOccurrences(of: " ", with: "").replacingOccurrences(of: ",", with: "")
        if s.isEmpty || !s.contains(where: { $0.isASCII && $0.isNumber }) { return nil }
        var p = P(s)
        guard let v = try? p.expr(), p.i == p.s.count, !v.isNaN, !v.isInfinite else { return nil }
        return v
    }

    struct U { let from: String; let to: String; let label: String; let f: (Double) -> Double }
    static let units: [U] = [
        U(from: "km", to: "mi", label: "মাইল") { $0 * 0.621371 }, U(from: "mi", to: "km", label: "কিমি") { $0 * 1.609344 }, U(from: "mile", to: "km", label: "কিমি") { $0 * 1.609344 },
        U(from: "m", to: "ft", label: "ফুট") { $0 * 3.28084 }, U(from: "ft", to: "m", label: "মিটার") { $0 * 0.3048 }, U(from: "cm", to: "in", label: "ইঞ্চি") { $0 / 2.54 },
        U(from: "in", to: "cm", label: "সেমি") { $0 * 2.54 }, U(from: "inch", to: "cm", label: "সেমি") { $0 * 2.54 },
        U(from: "kg", to: "lb", label: "পাউন্ড") { $0 * 2.20462 }, U(from: "lb", to: "kg", label: "কেজি") { $0 * 0.453592 }, U(from: "g", to: "oz", label: "আউন্স") { $0 / 28.3495 },
        U(from: "mon", to: "kg", label: "কেজি") { $0 * 37.3242 }, U(from: "tola", to: "g", label: "গ্রাম") { $0 * 11.6638 }, U(from: "vori", to: "g", label: "গ্রাম") { $0 * 11.6638 },
        U(from: "c", to: "f", label: "°ফারেনহাইট") { $0 * 9 / 5 + 32 }, U(from: "f", to: "c", label: "°সেলসিয়াস") { ($0 - 32) * 5 / 9 },
        U(from: "l", to: "gal", label: "গ্যালন") { $0 * 0.264172 }, U(from: "gal", to: "l", label: "লিটার") { $0 * 3.78541 },
        U(from: "bigha", to: "shotok", label: "শতক") { $0 * 33 }, U(from: "katha", to: "sqft", label: "বর্গফুট") { $0 * 720 }, U(from: "shotok", to: "sqft", label: "বর্গফুট") { $0 * 435.6 },
        U(from: "acre", to: "shotok", label: "শতক") { $0 * 100 }, U(from: "decimal", to: "sqft", label: "বর্গফুট") { $0 * 435.6 }, U(from: "sqft", to: "sqm", label: "বর্গমিটার") { $0 * 0.092903 },
    ]
    public static func unit(_ expr: String, bangla: Bool) -> String? {
        guard let g = Rx("^([0-9০-৯.]+)\\s*([a-zA-Z]+)$").groups(expr.trimmingCharacters(in: .whitespaces)), let v = Double(Digits.ascii(g[1])) else { return nil }
        guard let u = units.first(where: { $0.from.caseInsensitiveCompare(g[2]) == .orderedSame }) else { return nil }
        return bangla ? "\(fmt(u.f(v), bangla: true)) \(u.label)" : "\(fmt(u.f(v), bangla: false)) \(u.to)"
    }

    /// 1250000 → বারো লক্ষ পঞ্চাশ হাজার.
    public static func bnWords(_ n0: Int64) -> String {
        let W = SmartData.w100
        if n0 == 0 { return W[0] }
        if n0 < 0 { return "ঋণাত্মক " + bnWords(-n0) }
        var n = n0; var parts: [String] = []
        if n >= 10_000_000 { parts.append(bnWords(n / 10_000_000) + " কোটি"); n %= 10_000_000 }
        if n >= 100_000 { parts.append(W[Int(n / 100_000)] + " লক্ষ"); n %= 100_000 }
        if n >= 1000 { parts.append(W[Int(n / 1000)] + " হাজার"); n %= 1000 }
        if n >= 100 { parts.append(W[Int(n / 100)] + "শত"); n %= 100 }
        if n > 0 { parts.append(W[Int(n)]) }
        return parts.joined(separator: " ")
    }

    static let bnMonths = ["জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"]
    static let bnDays = ["রবিবার", "সোমবার", "মঙ্গলবার", "বুধবার", "বৃহস্পতিবার", "শুক্রবার", "শনিবার"]
    static let bongMonths = ["বৈশাখ", "জ্যৈষ্ঠ", "আষাঢ়", "শ্রাবণ", "ভাদ্র", "আশ্বিন", "কার্তিক", "অগ্রহায়ণ", "পৌষ", "মাঘ", "ফাল্গুন", "চৈত্র"]
    static var greg: Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = .current; return c }

    public static func banglaDate(_ d: Date = Date()) -> String {
        let c = greg.dateComponents([.day, .month, .year, .weekday], from: d)
        return "\(Digits.bangla(String(c.day!))) \(bnMonths[c.month! - 1]) \(Digits.bangla(String(c.year!))), \(bnDays[c.weekday! - 1])"
    }

    /// Bangladesh revised (2019) Bangla calendar.
    public static func bongabdo(_ d: Date = Date()) -> String {
        let cal = greg
        let c = cal.dateComponents([.year, .month, .day], from: d)
        let y = c.year!
        func day(_ y: Int, _ m: Int, _ dd: Int) -> Date { cal.date(from: DateComponents(year: y, month: m, day: dd))! }
        let today = day(y, c.month!, c.day!)
        let baseYear = today < day(y, 4, 14) ? y - 1 : y
        var days = cal.dateComponents([.day], from: day(baseYear, 4, 14), to: today).day!
        let g = baseYear + 1
        let leap = (g % 4 == 0 && g % 100 != 0) || g % 400 == 0
        let lens = (0..<12).map { $0 < 6 ? 31 : ($0 == 10 ? (leap ? 30 : 29) : 30) }
        var mo = 0
        while mo < 11 && days >= lens[mo] { days -= lens[mo]; mo += 1 }
        return "\(Digits.bangla(String(days + 1))) \(bongMonths[mo]) \(Digits.bangla(String(baseYear - 593))) বঙ্গাব্দ"
    }

    static let hijriMonths = ["মুহাররম", "সফর", "রবিউল আউয়াল", "রবিউস সানি", "জমাদিউল আউয়াল", "জমাদিউস সানি", "রজব", "শাবান", "রমজান", "শাওয়াল", "জিলকদ", "জিলহজ"]
    public static func hijriDate(_ d: Date = Date()) -> String {
        let cal = Calendar(identifier: .islamicUmmAlQura)
        let c = cal.dateComponents([.day, .month, .year], from: d)
        return "\(Digits.bangla(String(c.day!))) \(hijriMonths[(c.month! - 1) % 12]) \(Digits.bangla(String(c.year!))) হিজরি"
    }

    public static let meAliases: [(String, [String])] = [("name", ["name", "naam", "nam", "me"]), ("phone", ["phone", "mobile", "fon", "number", "num", "mob"]),
                                                       ("email", ["email", "mail", "gmail"]), ("addr", ["addr", "address", "thikana", "home"])]

    /// Results for a smart token typed after a trigger character (=, !, @, :).
    public static func smart(_ token: String, bangla: Bool, user: [(String, String)] = [], info: [InfoEntry] = []) -> [String] {
        if token.count < 2 { return [] }
        let body = String(token.dropFirst()), low = body.lowercased()
        var out: [String] = []
        func add(_ s: String?) { if let s = s, !out.contains(s) { out.append(s) } }
        switch token.first! {
        case "=":
            let v = calc(body)
            let words = (v != nil && v! == v!.rounded(.down) && abs(v!) < 1e15) ? bnWords(Int64(v!)) : nil
            add(unit(body, bangla: bangla)); add(unit(body, bangla: !bangla)); add(v.map { fmt($0, bangla: bangla) }); add(v.map { fmt($0, bangla: !bangla) })
            add(words); add(words.map { "\($0) টাকা মাত্র" })
        case "!":
            for u in user where u.0.caseInsensitiveCompare(body) == .orderedSame { add(u.1) }
            add(snippets[low])
            for u in user.filter({ $0.0.lowercased().hasPrefix(low) && $0.0.lowercased() != low }).prefix(2) { add(u.1) }
            for k in snippets.keys.sorted() where k.hasPrefix(low) && k != low { add(snippets[k]); if out.count > 5 { break } }
        case "@":
            switch low {
            case "today", "date", "aj":
                add(banglaDate()); add(bongabdo()); add(hijriDate())
                let f = DateFormatter(); f.locale = Locale(identifier: "en_US"); f.dateFormat = "d MMMM yyyy"; add(f.string(from: Date()))
            case "hijri", "arbi", "islamic": add(hijriDate())
            case "bong", "bangla": add(bongabdo())
            case "time", "somoy":
                let c = greg.dateComponents([.hour, .minute], from: Date())
                let h = c.hour! % 12 == 0 ? 12 : c.hour! % 12
                add(Digits.bangla(String(format: "%d:%02d", h, c.minute!)) + (c.hour! < 12 ? " (সকাল)" : " (বিকাল/রাত)"))
            case "tomorrow", "kal": add(banglaDate(Date().addingTimeInterval(86_400)))
            default: for v in InfoMatch.alias(body, info) { add(v) }
            }
        case ":":
            add(shortcodes[low])
            for k in shortcodes.keys.sorted() where k.hasPrefix(low) && k != low { add(shortcodes[k]); if out.count >= 5 { break } }
        default: break
        }
        return out
    }
}

/// v4.2 smart chips: trailing «12*5=» calculator, e-mail domains after «@», the one-time-code window.
public enum Smart42 {
    public static let OTP_WINDOW: TimeInterval = 120
    public static func otpFresh(now: TimeInterval, first: TimeInterval) -> Bool { now - first >= 0 && now - first <= OTP_WINDOW }

    public static func trailingCalc(_ before: String) -> String? {
        let tail = String(before.unicodeScalars.suffix(64).map(Character.init))
        guard let g = Rx("([0-9০-৯.,+\\-*/×÷%^() ]+)=$").groups(tail) else { return nil }
        let e = g[1].trimmingCharacters(in: .whitespaces)
        let ops = Set("+-*/×÷%^")
        if e.isEmpty || !e.contains(where: { $0.isNumber }) || !e.contains(where: { ops.contains($0) }) { return nil }
        let ns = e.replacingOccurrences(of: " ", with: "")
        if Rx("^[0-9০-৯]{1,2}[/\\-][0-9০-৯]{1,2}([/\\-][0-9০-৯]{2,4})?$").matches(ns) { return nil }
        if Rx("^[+\\-]?[0-9০-৯.,]+%?$").matches(ns) { return nil }
        guard let v = SmartTools.calc(e) else { return nil }
        return SmartTools.fmt(v, bangla: e.unicodeScalars.contains(where: { $0.isBanglaDigit }))
    }

    public static let domains = ["gmail.com", "yahoo.com", "outlook.com", "hotmail.com", "icloud.com", "proton.me", "live.com"]
    /// After «name@» or «name@gm»: (chip label "@gmail.com", text to add "mail.com").
    public static func emailDomains(_ before: String, saved: [String] = []) -> [(String, String)] {
        let tail = String(before.suffix(80))
        guard let g = Rx("(?:^|[\\s<(,;:])[A-Za-z0-9._%+\\-]+@([A-Za-z0-9.\\-]*)$").groups(tail) else { return [] }
        let typed = g[1].lowercased()
        let own = saved.compactMap { s -> String? in guard let at = s.firstIndex(of: "@") else { return nil }; let d = s[s.index(after: at)...].lowercased().trimmingCharacters(in: .whitespaces); return d.isEmpty ? nil : d }
        var seen = Set<String>(); var out: [(String, String)] = []
        for d in own + domains where seen.insert(d).inserted && d.hasPrefix(typed) && d != typed {
            out.append(("@" + d, String(d.dropFirst(typed.count)))); if out.count >= 3 { break }
        }
        return out
    }
}
