import Foundation

/// ARGB colours as on Android (0xAARRGGBB).
public typealias ARGB = UInt32

public extension ARGB {
    var a: Double { Double((self >> 24) & 255) / 255 }
    var r: Double { Double((self >> 16) & 255) / 255 }
    var g: Double { Double((self >> 8) & 255) / 255 }
    var b: Double { Double(self & 255) / 255 }
}

/// A keyboard theme (same fields as Android `Theme`). bg2/art = gradient and procedural art.
public struct Theme: Equatable {
    public var bg, key, keyPressed, special, text, hint, accent, accentText, strip, shadow, border: ARGB
    public var dark: Bool
    public var bg2: ARGB = 0
    public var art: String = ""
    public var ink1: ARGB = 0, ink2: ARGB = 0
    /// Photo theme: the background image file in the App Group (nil = none).
    public var photo: String? = nil

    static func make(_ bg: ARGB, _ key: ARGB, _ kp: ARGB, _ sp: ARGB, _ tx: ARGB, _ hint: ARGB, _ acc: ARGB, _ accT: ARGB, _ strip: ARGB, _ sh: ARGB, _ br: ARGB, _ dark: Bool) -> Theme {
        Theme(bg: bg, key: key, keyPressed: kp, special: sp, text: tx, hint: hint, accent: acc, accentText: accT, strip: strip, shadow: sh, border: br, dark: dark)
    }
    static func t(_ bg: ARGB, _ key: ARGB, _ kp: ARGB, _ sp: ARGB, _ tx: ARGB, _ hint: ARGB, _ acc: ARGB, _ accT: ARGB, _ strip: ARGB, _ sh: ARGB, _ br: ARGB, _ dark: Bool) -> Theme {
        make(bg, key, kp, sp, tx, hint, acc, accT, strip, sh, br, dark)
    }
    static func art(_ bg: ARGB, _ bg2: ARGB, _ key: ARGB, _ tx: ARGB, _ hint: ARGB, _ acc: ARGB, _ accT: ARGB, _ dark: Bool, _ art: String, _ ink1: ARGB, _ ink2: ARGB) -> Theme {
        var th = make(bg, key, Themes.mix(key, tx, dark ? 0.18 : 0.10), Themes.mix(key, bg, dark ? 0.40 : 0.30), tx, hint, acc, accT,
                      Themes.mix(bg, key, 0.5), dark ? 0x55000000 : 0x1A000000, Themes.mix(key, tx, dark ? 0.14 : 0.10), dark)
        th.bg2 = bg2; th.art = art; th.ink1 = ink1; th.ink2 = ink2
        return th
    }
    public static let onyx = make(0xFF0A0B0C, 0xFF191C1F, 0xFF2C3033, 0xFF121416, 0xFFF2EEE6, 0xFF96988F, 0xFFC9A961, 0xFF15130E, 0xFF0E1012, 0x66000000, 0xFF2C3033, true)
    public static let paper = make(0xFFEDE9E0, 0xFFFAF8F3, 0xFFEFE6D1, 0xFFE2DCCF, 0xFF1A1A18, 0xFF6E6A60, 0xFF8A6A2F, 0xFFFFFFFF, 0xFFF1EDE4, 0x22000000, 0xFFD8D1C2, false)
    /// v4 default look: cool grey page, white rounded keys, blue accent.
    public static let m4Light = make(0xFFE8EBF1, 0xFFFFFFFF, 0xFFD9DFE8, 0xFFD3D9E2, 0xFF1B1F27, 0xFF5F6875, 0xFF1A73E8, 0xFFFFFFFF, 0xFFEEF1F5, 0x1A000000, 0xFFD7DCE4, false)
    public static let m4Dark = make(0xFF16181D, 0xFF2B2F37, 0xFF3B414B, 0xFF3A3F48, 0xFFF1F3F7, 0xFF9AA3B0, 0xFF5AAEFF, 0xFF0B1220, 0xFF1B1E24, 0x55000000, 0xFF343943, true)
}

public struct ThemeGroup { public let id: String; public let bn: String; public let en: String; public let ids: [String] }

public enum Themes {
    public static func mix(_ a: ARGB, _ b: ARGB, _ t: Double) -> ARGB {
        func ch(_ s: ARGB) -> ARGB { ARGB(Int(Double((a >> s) & 255) * (1 - t) + Double((b >> s) & 255) * t) & 255) << s }
        return 0xFF000000 | ch(16) | ch(8) | ch(0)
    }
    public static func lum(_ c: ARGB) -> Double { 0.299 * Double((c >> 16) & 255) / 255 + 0.587 * Double((c >> 8) & 255) / 255 + 0.114 * Double(c & 255) / 255 }
    /// WCAG relative luminance and contrast ratio.
    public static func relLum(_ c: ARGB) -> Double {
        func f(_ v: Double) -> Double { v <= 0.03928 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4) }
        return 0.2126 * f(c.r) + 0.7152 * f(c.g) + 0.0722 * f(c.b)
    }
    public static func contrast(_ a: ARGB, _ b: ARGB) -> Double { let x = relLum(a), y = relLum(b); return (max(x, y) + 0.05) / (min(x, y) + 0.05) }
    /// Nudges [c] towards black or white until it reaches [ratio] against every background.
    public static func ensure(_ c: ARGB, on bgs: [ARGB], _ ratio: Double) -> ARGB {
        if bgs.allSatisfy({ contrast(c, $0) >= ratio }) { return c }
        let darkBg = bgs.map { relLum($0) }.reduce(0, +) / Double(bgs.count) < 0.4
        var t = 0.0; var x = c
        while t < 1 && !bgs.allSatisfy({ contrast(x, $0) >= ratio }) { t += 0.05; x = mix(c, darkBg ? 0xFFFFFFFF : 0xFF000000, t) }
        return x
    }

    public static func custom(bg: ARGB, key: ARGB, text: ARGB, accent: ARGB) -> Theme {
        let dark = lum(bg) < 0.5
        return Theme.make(bg, key, mix(key, text, 0.16), mix(key, bg, 0.45), text, mix(text, bg, 0.42), accent,
                          lum(accent) > 0.55 ? 0xFF15130E : 0xFFFFFFFF, mix(bg, key, 0.35), dark ? 0x66000000 : 0x22000000, mix(key, text, 0.12), dark)
    }

    /// Photo theme palette from the photo's pixels (port of PhotoPalette.from): [bg, key, text, accent].
    public static func photoPalette(_ px: [ARGB]) -> [ARGB] {
        if px.isEmpty { return [0xFF16181D, 0xFF2B2F37, 0xFFF1F3F7, 0xFF5AAEFF] }
        var r = 0, g = 0, b = 0; var vivid: ARGB = 0; var best: Double = -1
        for c in px {
            let cr = Int((c >> 16) & 255), cg = Int((c >> 8) & 255), cb = Int(c & 255)
            r += cr; g += cg; b += cb
            let mx = max(cr, cg, cb), mn = min(cr, cg, cb)
            let score = mx == 0 ? 0 : Double(mx - mn) / Double(mx) * (Double(mx) / 255)
            if score > best { best = score; vivid = c | 0xFF000000 }
        }
        let n = px.count
        let avg: ARGB = 0xFF000000 | ARGB(r / n) << 16 | ARGB(g / n) << 8 | ARGB(b / n)
        let dark = lum(avg) < 0.5
        let bg = dark ? mix(avg, 0xFF000000, 0.55) : mix(avg, 0xFFFFFFFF, 0.5)
        let key = dark ? mix(avg, 0xFF000000, 0.35) : mix(avg, 0xFFFFFFFF, 0.85)
        let text: ARGB = dark ? 0xFFF5F5F5 : 0xFF1B1F27
        let acc: ARGB = best < 0.25 ? (dark ? 0xFF5AAEFF : 0xFF1A73E8) : vivid
        return [bg, key, text, acc]
    }

    public static let all: [(id: String, name: String, theme: Theme)] = table.map { ($0.0, $0.1, $0.2()) }
    public static func theme(_ id: String, systemDark: Bool = false) -> Theme {
        if id == "auto" { return systemDark ? Theme.m4Dark : Theme.m4Light }
        return all.first { $0.id == id }?.theme ?? Theme.m4Light
    }
    public static func name(_ id: String, english: Bool = false) -> String {
        english ? (en[id] ?? id) : (all.first { $0.id == id }?.name ?? id)
    }
    /// v4.1 classic themes: the key shape each one sets, and whether it turns the RGB-wave letters on.
    public static let classicLook: [String: (KeyShape, Bool)] = [
        "c_dotpop": (.pixel, false), "c_pixel": (.pixel, false), "c_typewriter": (.typewriter, false), "c_vintage": (.typewriter, false),
        "c_matcha": (.soft3d, false), "c_pink": (.soft3d, false), "c_frost": (.soft3d, false), "c_choco": (.keycap, false), "c_rgb": (.normal, true), "c_cyber": (.cyber, false)]

    /// Categories for the themes tab (port of ThemeCats).
    public static func category(_ id: String) -> String {
        let t = theme(id)
        if id.hasPrefix("c_") { return "classic" }
        if id == "custom" || id == "photo" { return "custom" }
        if !t.art.isEmpty || t.bg2 != 0 { return "color" }
        return t.dark ? "dark" : "light"
    }
    public static func search(_ q: String) -> [String] {
        let s = q.trimmingCharacters(in: .whitespaces).lowercased()
        if s.isEmpty { return all.map { $0.id } }
        return all.filter { $0.name.lowercased().contains(s) || (en[$0.id] ?? "").lowercased().contains(s) || $0.id.contains(s) }.map { $0.id }
    }
}

/// «কী-গুলোর শেপ»: the 17 Android key shapes (ids kept the same so settings/backups match).
public enum KeyShape: Int, CaseIterable, Codable {
    case normal = 0, pill, rect, keycap, soft3d, typewriter, pixel, cyber, squircle, hexagon, bubble, neumorph, outline, glass, flat, octagon, mech
    public var labels: (String, String) {
        let l = [("সাধারণ", "Normal"), ("পিল / রাউন্ড", "Pill / round"), ("আয়তক্ষেত্র", "Rectangle"), ("3D কীক্যাপ", "3D keycap"),
                 ("সফট 3D", "Soft 3D"), ("টাইপরাইটার", "Typewriter"), ("পিক্সেল 3D", "Pixel 3D"), ("সাইবার ট্যাব", "Cyber tab"),
                 ("স্কুইর্কল", "Squircle"), ("ষড়ভুজ", "Hexagon"), ("বাবল / গোল", "Bubble"), ("নিউমরফিক", "Neumorphic"), ("শুধু আউটলাইন", "Outline only"),
                 ("গ্লাস / ফ্রস্টেড", "Frosted glass"), ("ফ্ল্যাট মিনিমাল", "Flat minimal"), ("কাটা কোণ", "Cut corners"), ("মেকানিক্যাল", "Mechanical")]
        return l[rawValue]
    }
    /// Depth of the 3D skirt under the key face, in points.
    public var depth: Double { switch self { case .keycap: return 3.6; case .soft3d: return 2.2; case .pixel: return 3; case .mech: return 4; default: return 0 } }
    public func radius(user r: Double, w: Double, h: Double) -> Double {
        switch self {
        case .pill, .typewriter, .bubble: return min(w, h) / 2
        case .rect: return min(2, h / 2)
        case .pixel, .hexagon, .octagon: return 0
        case .cyber: return min(3, h / 2)
        case .soft3d, .neumorph: return min(max(r, 10), h / 2)
        case .squircle: return min(w, h) * 0.42
        case .glass: return min(max(r, 8), h / 2)
        case .flat: return min(max(r * 0.5, 3), h / 2)
        case .mech: return min(max(r * 0.6, 4), h / 2)
        default: return min(r, h / 2)
        }
    }
    public func round(letter: Bool) -> Bool { (self == .typewriter || self == .bubble) && letter }
    public var ownShadow: Bool { depth > 0 || self == .neumorph || self == .outline || self == .glass || self == .flat }
    /// Key fill a shape needs: outline = none, glass = frost, neumorph = page colour.
    public func fill(key: ARGB, bg: ARGB, dark: Bool) -> ARGB {
        switch self {
        case .outline: return 0
        case .glass: return dark ? 0x2EFFFFFF : 0x8CFFFFFF
        case .neumorph: return (bg >> 24) >= 0xF0 ? bg : (dark ? 0xFF23262C : 0xFFE6E9EF)
        default: return key
        }
    }
    public static func hexPoints(_ w: Double, _ h: Double) -> [(Double, Double)] {
        if w > h * 1.25 { let k = min(h * 0.32, w * 0.25) / w; return [(k, 0), (1 - k, 0), (1, 0.5), (1 - k, 1), (k, 1), (0, 0.5)] }
        let k = min(w * 0.30, h * 0.24) / h; return [(0.5, 0), (1, k), (1, 1 - k), (0.5, 1), (0, 1 - k), (0, k)]
    }
    public static func octPoints(_ w: Double, _ h: Double) -> [(Double, Double)] {
        let c = min(w, h) * 0.22, kx = c / w, ky = c / h
        return [(kx, 0), (1 - kx, 0), (1, ky), (1, 1 - ky), (1 - kx, 1), (kx, 1), (0, 1 - ky), (0, ky)]
    }
}

/// «কী-প্রেস ইফেক্ট» (same ids as Android KeyAnim).
public enum KeyEffect: Int, CaseIterable, Codable {
    case none = 0, ripple, pop, glow, sparkle, circuit, particle, flame, web, wave
    public var labels: (String, String) {
        let l = [("কিছু না", "None"), ("রিপল", "Ripple"), ("পপ", "Pop"), ("নিয়ন গ্লো", "Neon glow"), ("স্পার্কল", "Sparkle"),
                 ("সার্কিট পালস", "Circuit pulse"), ("পার্টিকেল বার্স্ট", "Particle burst"), ("অগ্নিশিখা", "Flame"), ("মাকড়সার জাল", "Spider web"), ("কালার ওয়েভ", "Colour wave")]
        return l[rawValue]
    }
}

/// .matrakitheme files — same JSON as Android ThemeFile ("MatraKi-theme" v1), so themes move between phones.
public enum ThemeFile {
    public static let APP = "MatraKi-theme"
    public static let EXT = "matrakitheme"
    public struct Data: Equatable {
        public var name: String; public var base: String?; public var bg: ARGB; public var key: ARGB; public var text: ARGB; public var accent: ARGB
        public var gradient: ARGB = 0; public var shape: Int = 0; public var effect: Int = 1; public var radius: Int = 12; public var borders = true
        public var jpeg: Foundation.Data? = nil; public var dim: Int = 35
        public init(name: String, base: String?, bg: ARGB, key: ARGB, text: ARGB, accent: ARGB) {
            self.name = name; self.base = base; self.bg = bg; self.key = key; self.text = text; self.accent = accent
        }
    }
    public static func hex(_ c: ARGB) -> String { String(format: "#%08X", c) }
    public static func color(_ v: Any?) -> ARGB? {
        guard var s = (v as? String)?.trimmingCharacters(in: .whitespaces) else { return nil }
        if s.hasPrefix("#") { s.removeFirst() }
        guard s.count == 6 || s.count == 8, let x = UInt32(s, radix: 16) else { return nil }
        return s.count == 6 ? x | 0xFF000000 : x
    }
    public static func write(_ d: Data) -> String {
        var m: [String: Any] = ["app": APP, "version": 1, "name": String(d.name.prefix(60)),
            "colors": ["bg": hex(d.bg), "key": hex(d.key), "text": hex(d.text), "accent": hex(d.accent), "gradient": d.gradient == 0 ? "" : hex(d.gradient)],
            "keyShape": d.shape, "popupShape": 0, "keyEffect": d.effect, "rim": 0, "rgbLabels": false, "backlight": 0, "radius": d.radius, "borders": d.borders]
        if let b = d.base { m["base"] = b }
        if let j = d.jpeg { m["image"] = ["jpeg": j.base64EncodedString(), "dim": d.dim, "focus": 0, "blur": false] }
        let j = try! JSONSerialization.data(withJSONObject: m, options: [.sortedKeys])
        return String(data: j, encoding: .utf8)!
    }
    public struct Bad: Error { public let bn: String; public let en: String }
    static func int(_ v: Any?, _ def: Int) -> Int { (v as? Int) ?? (v as? Double).map { Int($0) } ?? def }
    public static func parse(_ text: String) throws -> Data {
        if text.utf8.count > 6 * 1024 * 1024 { throw Bad(bn: "ফাইলটা অনেক বড়", en: "The file is too big") }
        guard let raw = text.trimmingCharacters(in: CharacterSet(charactersIn: "\u{FEFF}")).data(using: .utf8),
              let m = (try? JSONSerialization.jsonObject(with: raw)) as? [String: Any] else { throw Bad(bn: "ফাইলটা পড়া গেল না (JSON নয়)", en: "Couldn't read the file (not JSON)") }
        guard (m["app"] as? String) == APP else { throw Bad(bn: "এটা মাত্রা-কী থিম ফাইল নয়", en: "Not a MatraKi theme file") }
        let ver = int(m["version"], 0)
        if ver < 1 || ver > 1 { throw Bad(bn: "থিম ফাইলটা নতুন সংস্করণের, আগে মাত্রা-কী আপডেট করুন", en: "The theme is from a newer version") }
        guard let c = m["colors"] as? [String: Any] else { throw Bad(bn: "থিমে রং নেই", en: "The theme has no colours") }
        guard let bg = color(c["bg"]) else { throw Bad(bn: "পটভূমির রং ঠিক নেই", en: "Bad background colour") }
        guard let key = color(c["key"]) else { throw Bad(bn: "কী-এর রং ঠিক নেই", en: "Bad key colour") }
        guard let tx = color(c["text"]) else { throw Bad(bn: "লেখার রং ঠিক নেই", en: "Bad text colour") }
        guard let acc = color(c["accent"]) else { throw Bad(bn: "অ্যাকসেন্ট রং ঠিক নেই", en: "Bad accent colour") }
        let base = (m["base"] as? String).flatMap { b in Themes.all.contains { $0.id == b } ? b : nil }
        var d = Data(name: String((m["name"] as? String ?? "").prefix(60)), base: base, bg: bg, key: key, text: tx, accent: acc)
        d.gradient = color(c["gradient"]) ?? 0
        d.shape = KeyShape(rawValue: int(m["keyShape"], 0))?.rawValue ?? 0
        d.effect = KeyEffect(rawValue: int(m["keyEffect"], 1))?.rawValue ?? 1
        d.radius = min(max(int(m["radius"], 12), 0), 22); d.borders = (m["borders"] as? Bool) != false
        if let img = m["image"] as? [String: Any], let s = img["jpeg"] as? String {
            guard let b = B64.decode(s), b.count > 3, b[b.startIndex] == 0xFF, b[b.startIndex + 1] == 0xD8 else { throw Bad(bn: "থিমের ছবিটা পড়া গেল না", en: "Couldn't read the theme's photo") }
            d.jpeg = b; d.dim = min(max(int(img["dim"], 35), 0), 80)
        }
        return d
    }
    public static func fileName(_ name: String) -> String {
        let n = name.lowercased().replacingOccurrences(of: "[^a-z0-9\u{0980}-\u{09FF}]+", with: "-", options: .regularExpression).trimmingCharacters(in: CharacterSet(charactersIn: "-"))
        return (n.isEmpty ? "matraki-theme" : String(n.prefix(40))) + "." + EXT
    }
}
