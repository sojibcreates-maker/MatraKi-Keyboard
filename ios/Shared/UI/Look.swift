import UIKit
import CoreText
import MatraKiCore

extension UIColor {
    convenience init(argb c: ARGB) { self.init(red: CGFloat(c.r), green: CGFloat(c.g), blue: CGFloat(c.b), alpha: CGFloat(c.a)) }
    var argb: ARGB {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        getRed(&r, green: &g, blue: &b, alpha: &a)
        func c(_ x: CGFloat) -> ARGB { ARGB(max(0, min(255, (x * 255).rounded()))) }
        return c(a) << 24 | c(r) << 16 | c(g) << 8 | c(b)
    }
}

/// Fonts: every Bangla text in Tiro Bangla Regular (bundled; no synthetic bold), Latin in the system font.
enum Fonts {
    static let tiroName = "TiroBangla-Regular"
    private static var registered = false
    static func register() {
        if registered { return }
        registered = true
        if UIFont(name: tiroName, size: 12) != nil { return }
        if let u = Bundle.main.url(forResource: "TiroBangla", withExtension: "ttf") { CTFontManagerRegisterFontsForURL(u as CFURL, .process, nil) }
    }
    static func bn(_ size: CGFloat) -> UIFont { register(); return UIFont(name: tiroName, size: size) ?? .systemFont(ofSize: size) }
    static func latin(_ size: CGFloat, _ w: UIFont.Weight = .regular) -> UIFont { .systemFont(ofSize: size, weight: w) }
    /// The right font for a label: Tiro for anything with Bangla in it.
    static func label(_ s: String, _ size: CGFloat) -> UIFont { s.unicodeScalars.contains { $0.value >= 0x0980 && $0.value <= 0x09FF } ? bn(size) : latin(size) }
}

/// Colours the keyboard draws with, worked out once per theme (contrast checked like Android's ClipPal).
struct Look {
    let theme: Theme
    let shape: KeyShape
    let radius: CGFloat
    let borders: Bool
    let page: UIColor, page2: UIColor?
    let key: UIColor, keyPressed: UIColor, special: UIColor
    let text: UIColor, hint: UIColor, accent: UIColor, accentText: UIColor
    let strip: UIColor, border: UIColor, shadow: UIColor
    /// Opaque surface for panels (emoji, clipboard …) and its ink.
    let panel: UIColor, panelInk: UIColor, panelMuted: UIColor, card: UIColor
    let photo: UIImage?

    init(theme t: Theme, shape: KeyShape, radius: Int, borders: Bool, photo: UIImage? = nil) {
        theme = t; self.shape = shape; self.radius = CGFloat(radius); self.borders = borders; self.photo = photo
        let see = !t.art.isEmpty || t.bg2 != 0 || photo != nil
        page = UIColor(argb: t.bg); page2 = t.bg2 != 0 ? UIColor(argb: t.bg2) : nil
        let keyFill = shape.fill(key: t.key, bg: t.bg, dark: t.dark)
        // art, gradient and photo themes: see-through keys (high alpha keeps the text readable)
        func g(_ c: ARGB, _ al: ARGB) -> ARGB { see ? (c & 0x00FFFFFF) | (al << 24) : c }
        key = UIColor(argb: g(keyFill, keyFill == 0 ? 0 : 0xE2)); keyPressed = UIColor(argb: g(t.keyPressed, 0xF2)); special = UIColor(argb: g(t.special, 0xDA))
        let keyOpaque = Themes.mix(t.key, t.key, 0) // opaque copy
        text = UIColor(argb: Themes.ensure(t.text | 0xFF000000, on: [keyOpaque], 4.5))
        hint = UIColor(argb: Themes.ensure(t.hint | 0xFF000000, on: [keyOpaque], 3.0))
        accent = UIColor(argb: t.accent | 0xFF000000)
        accentText = UIColor(argb: Themes.ensure(t.accentText | 0xFF000000, on: [t.accent | 0xFF000000], 4.5))
        strip = UIColor(argb: see ? (t.strip & 0x00FFFFFF) | 0x70000000 : t.strip)
        border = UIColor(argb: t.border == 0 ? Themes.mix(t.key, t.text, 0.12) : t.border)
        shadow = UIColor(argb: t.shadow == 0 ? 0x22000000 : t.shadow)
        let solid: ARGB = t.bg2 != 0 ? Themes.mix(t.bg, t.bg2, 0.5) : (t.bg | 0xFF000000)
        let surf = Themes.lum(solid) < 0.35 ? Themes.mix(solid, 0xFFFFFFFF, 0.06) : Themes.mix(solid, 0xFFFFFFFF, 0.35)
        panel = UIColor(argb: surf)
        let cardC: ARGB = t.dark ? Themes.mix(surf, 0xFFFFFFFF, 0.08) : Themes.mix(surf, 0xFFFFFFFF, 0.7)
        card = UIColor(argb: cardC)
        panelInk = UIColor(argb: Themes.ensure(t.text | 0xFF000000, on: [surf, cardC], 7))
        panelMuted = UIColor(argb: Themes.ensure(t.hint | 0xFF000000, on: [surf, cardC], 4.5))
    }
    var dark: Bool { theme.dark }
}
