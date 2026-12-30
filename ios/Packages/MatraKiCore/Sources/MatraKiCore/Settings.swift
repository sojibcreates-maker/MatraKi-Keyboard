import Foundation

/// Settings shared by the app and the keyboard (App Group UserDefaults on iOS). Keys and defaults are the Android
/// Prefs keys, so a .matraki backup made on Android restores on iPhone and the other way round.
public final class Settings {
    public let d: UserDefaults
    public init(_ d: UserDefaults) { self.d = d }

    func b(_ k: String, _ def: Bool) -> Bool { d.object(forKey: k) == nil ? def : d.bool(forKey: k) }
    func i(_ k: String, _ def: Int) -> Int { d.object(forKey: k) == nil ? def : d.integer(forKey: k) }
    func s(_ k: String, _ def: String) -> String { d.string(forKey: k) ?? def }

    public var theme: String { get { s("theme", "auto") } set { d.set(newValue, forKey: "theme") } }
    public var mode: Mode { get { Mode(rawValue: s("mode", "PHONETIC")) ?? .phonetic } set { d.set(newValue.rawValue, forKey: "mode") } }
    /// Layouts in the 🌐 cycle (Android "modes" string set).
    public var modes: [String] {
        get { (d.array(forKey: "modes") as? [String]) ?? ["ENGLISH", "PHONETIC", "PROBHAT"] }
        set { d.set(Mode.allCases.map { $0.rawValue }.filter { newValue.contains($0) }, forKey: "modes") }
    }
    public var vibrate: Bool { get { b("vibrate", true) } set { d.set(newValue, forKey: "vibrate") } }
    public var sound: Bool { get { b("sound", false) } set { d.set(newValue, forKey: "sound") } }
    public var popup: Bool { get { b("popup", true) } set { d.set(newValue, forKey: "popup") } }
    public var numberRow: Bool { get { b("number_row", true) } set { d.set(newValue, forKey: "number_row") } }
    public var heightPct: Int { get { min(max(i("height", 100), 80), 130) } set { d.set(min(max(newValue, 80), 130), forKey: "height") } }
    public var autoCorrect: Bool { get { b("autocorrect", true) } set { d.set(newValue, forKey: "autocorrect") } }
    public var autoCap: Bool { get { b("autocap", true) } set { d.set(newValue, forKey: "autocap") } }
    public var doubleSpace: Bool { get { b("double_space", true) } set { d.set(newValue, forKey: "double_space") } }
    public var phoneticDict: Bool { get { b("phonetic_dict", true) } set { d.set(newValue, forKey: "phonetic_dict") } }
    public var banglaDigits: Bool { get { b("bangla_digits", true) } set { d.set(newValue, forKey: "bangla_digits") } }
    public var nextWord: Bool { get { b("next_word", true) } set { d.set(newValue, forKey: "next_word") } }
    public var suggestions: Bool { get { b("suggestions", true) } set { d.set(newValue, forKey: "suggestions") } }
    public var mixEnglish: Bool { get { b("mix_en", true) } set { d.set(newValue, forKey: "mix_en") } }
    public var spellFix: Bool { get { b("spell_fix", true) } set { d.set(newValue, forKey: "spell_fix") } }
    public var smartTools: Bool { get { b("smart_tools", true) } set { d.set(newValue, forKey: "smart_tools") } }
    public var emojiSuggest: Bool { get { b("emoji_suggest", true) } set { d.set(newValue, forKey: "emoji_suggest") } }
    public var infoChips: Bool { get { b("info_chips", true) } set { d.set(newValue, forKey: "info_chips") } }
    public var incognito: Bool { get { b("incognito", false) } set { d.set(newValue, forKey: "incognito") } }
    public var spaceCursor: Bool { get { b("space_cursor", true) } set { d.set(newValue, forKey: "space_cursor") } }
    public var showHints: Bool { get { b("show_hints", true) } set { d.set(newValue, forKey: "show_hints") } }
    public var keyBorders: Bool { get { b("key_borders", true) } set { d.set(newValue, forKey: "key_borders") } }
    public var keyRadius: Int { get { min(max(i("key_radius", 12), 0), 22) } set { d.set(newValue, forKey: "key_radius") } }
    public var keyShape: KeyShape { get { KeyShape(rawValue: i("key_shape", 0)) ?? .normal } set { d.set(newValue.rawValue, forKey: "key_shape") } }
    public var keyEffect: KeyEffect { get { KeyEffect(rawValue: i("key_anim", 1)) ?? .ripple } set { d.set(newValue.rawValue, forKey: "key_anim") } }
    public var rgbLabels: Bool { get { b("rgb_labels", false) } set { d.set(newValue, forKey: "rgb_labels") } }
    public var toolbar: [String] { get { ToolbarTools.parse(d.string(forKey: "toolbar_tools")) } set { d.set(ToolbarTools.encode(newValue), forKey: "toolbar_tools") } }
    public var clipHistory: Bool { get { b("clip_history", true) } set { d.set(newValue, forKey: "clip_history") } }
    public var clipHideSensitive: Bool { get { b("clip_hide_sensitive", true) } set { d.set(newValue, forKey: "clip_hide_sensitive") } }
    public var clipCodeMin: Int { get { i("clip_code_min", 10) } set { d.set(newValue, forKey: "clip_code_min") } }
    public var clipExpireH: Int { get { i("clip_expire_h", 0) } set { d.set(newValue, forKey: "clip_expire_h") } }
    public var otpCards: Bool { get { b("otp_cards", true) } set { d.set(newValue, forKey: "otp_cards") } }
    public var voiceGuide: Bool { get { b("voice_guide", true) } set { d.set(newValue, forKey: "voice_guide") } }
    public var introSeen: Bool { get { b("intro_seen", false) } set { d.set(newValue, forKey: "intro_seen") } }
    /// «অ্যাপের চেহারা»: light (default), dark, auto.
    public var appLook: String { get { s("app_look", "light") } set { d.set(newValue, forKey: "app_look") } }
    public var uiEnglish: Bool { get { b("ui_en", false) } set { d.set(newValue, forKey: "ui_en") } }
    public var themeFavs: [String] { get { s("theme_favs", "").components(separatedBy: ",").filter { !$0.isEmpty } } set { d.set(newValue.joined(separator: ","), forKey: "theme_favs") } }
    public var themeRecent: [String] { get { s("theme_recent", "").components(separatedBy: ",").filter { !$0.isEmpty } } set { d.set(newValue.prefix(6).joined(separator: ","), forKey: "theme_recent") } }
    public var recentEmoji: [String] { get { splitScalars(s("recent_emoji", "")) } set { d.set(newValue.prefix(32).joined(separator: " "), forKey: "recent_emoji") } }
    /// User shortcuts «key\tvalue» joined by \u{1} (Android "snippets").
    public var snippets: [(String, String)] {
        get { s("snippets", "").components(separatedBy: "\u{1}").compactMap { l in guard let t = l.firstIndex(of: "\t") else { return nil }; return (String(l[..<t]), String(l[l.index(after: t)...])) } }
        set { d.set(newValue.map { "\($0.0)\t\($0.1)" }.joined(separator: "\u{1}"), forKey: "snippets") }
    }
    /// Custom colour theme (id "custom") and photo theme (id "photo").
    public var customColors: [ARGB] {
        get { s("custom_colors", "").components(separatedBy: ",").compactMap { UInt32($0, radix: 16) } }
        set { d.set(newValue.map { String($0, radix: 16) }.joined(separator: ","), forKey: "custom_colors") }
    }
    public var photoDim: Int { get { i("bg_dim", 35) } set { d.set(newValue, forKey: "bg_dim") } }

    /// The current theme with the user's custom / photo palette resolved.
    public func resolvedTheme(systemDark: Bool) -> Theme {
        let id = theme
        if id == "custom" || id == "photo" {
            let c = customColors
            var t = c.count == 4 ? Themes.custom(bg: c[0], key: c[1], text: c[2], accent: c[3]) : (systemDark ? Theme.m4Dark : Theme.m4Light)
            if id == "photo" { t.photo = "theme_photo.jpg" }
            return t
        }
        return Themes.theme(id, systemDark: systemDark)
    }
    /// Shape the user picked, or the one a classic theme brings.
    public var effectiveShape: KeyShape { Themes.classicLook[theme]?.0 ?? keyShape }

    /// Everything as a plain dictionary (for backups).
    public func export() -> [String: Any] { d.dictionaryRepresentation().filter { !$0.key.hasPrefix("NS") && !$0.key.hasPrefix("Apple") && !$0.key.hasPrefix("AK") && !$0.key.hasPrefix("com.apple") } }
}
