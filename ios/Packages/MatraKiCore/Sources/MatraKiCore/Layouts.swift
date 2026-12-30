import Foundation

public enum KType: String, Codable { case char, shift, delete, enter, space, lang, symbols, symbols2, alpha, emoji, punct }

/// One key. Geometry lives in the view; this is the model (same as android Layouts.kt `Key`).
public struct Key: Equatable {
    public let label: String
    public let type: KType
    public let shiftLabel: String
    public let popup: [String]
    public let weight: Float
    public let shiftPopup: [String]
    public init(_ label: String, _ type: KType = .char, shift: String? = nil, popup: [String] = [], weight: Float = 1, shiftPopup: [String]? = nil) {
        self.label = label; self.type = type; self.shiftLabel = shift ?? label.uppercased(); self.popup = popup
        self.weight = weight; self.shiftPopup = shiftPopup ?? popup
    }
    public func hint(_ shift: Bool) -> String? { (shift ? shiftPopup : popup).first }
    public func text(_ shift: Bool) -> String { shift ? shiftLabel : label }
}

public enum Mode: String, CaseIterable, Codable {
    case english = "ENGLISH", phonetic = "PHONETIC", probhat = "PROBHAT", unijoy = "UNIJOY", borno = "BORNO",
         jatiya = "JATIYA", bijoy = "BIJOY", inscript = "INSCRIPT", avroEasy = "AVRO_EASY"

    public var short: String {
        switch self {
        case .english: return "EN"; case .phonetic: return "ফনেটিক"; case .probhat: return "প্রভাত"; case .unijoy: return "ইউনিজয়"
        case .borno: return "বর্ণমালা"; case .jatiya: return "জাতীয়"; case .bijoy: return "বিজয়"; case .inscript: return "ইনস্ক্রিপ্ট"; case .avroEasy: return "অভ্র"
        }
    }
    public var title: String {
        switch self {
        case .english: return "English"; case .avroEasy: return "অভ্র ইজি"; default: return short
        }
    }
    public var subtitle: String {
        switch self {
        case .english: return "QWERTY"; case .phonetic: return "Avro-style: ami → আমি"; case .probhat: return "Probhat (xkb)"
        case .unijoy: return "Unijoy"; case .borno: return "বর্ণমালার ক্রমে"; case .jatiya: return "National (BDS 1520)"
        case .bijoy: return "Bijoy classic order"; case .inscript: return "InScript Bengali"; case .avroEasy: return "Avro Easy"
        }
    }
    public var fixedBangla: Bool { ![.english, .phonetic].contains(self) }
    public var isBangla: Bool { self != .english }
}

/// Which layouts the 🌐 key cycles through.
public enum LangCycle {
    public static func enabled(_ saved: [String]) -> [Mode] {
        let l = Mode.allCases.filter { saved.contains($0.rawValue) }
        return l.isEmpty ? Mode.allCases : l
    }
    public static func next(_ saved: [String], _ current: Mode) -> Mode {
        let l = enabled(saved)
        guard let i = l.firstIndex(of: current) else { return l[0] }
        return l[(i + 1) % l.count]
    }
}

public enum Layouts {
    static func sp(_ s: String) -> [String] { splitScalars(s) }
    static func c(_ l: String, _ s: String? = nil, pop: String = "", spop: String? = nil) -> Key {
        Key(l, .char, shift: s ?? l.uppercased(), popup: sp(pop), weight: 1, shiftPopup: sp(spop ?? pop))
    }
    static func pc(_ l: String, _ s: String, _ pop: String = "", _ spop: String? = nil) -> Key {
        c(l, s, pop: pop.isEmpty ? s : pop, spop: spop ?? "")
    }
    static func pw(_ l: String, _ s: String, _ pop: String = "", _ spop: String? = nil) -> Key {
        let k = pc(l, s, pop, spop); return Key(k.label, k.type, shift: k.shiftLabel, popup: k.popup, weight: 1.2, shiftPopup: k.shiftPopup)
    }
    static let bnDigits = S("১২৩৪৫৬৭৮৯০"), enDigits = S("1234567890")
    static let shiftKey = Key("⇧", .shift, weight: 1.45), delKey = Key("⌫", .delete, weight: 1.45)

    public static func numberRow(_ bangla: Bool) -> [Key] {
        (0..<10).map { i in
            let d = String(bangla ? bnDigits[i] : enDigits[i]), alt = String(bangla ? enDigits[i] : bnDigits[i])
            return Key(d, .char, shift: d, popup: [alt])
        }
    }

    static func bottom(_ mode: Mode, _ punct: String, _ punctPop: String) -> [Key] {
        [Key("?123", .symbols, weight: 1.5),
         Key(",", .char, shift: ",", popup: ["😊", "?", "!", ";", ":", "'", "\""]),
         Key(mode.short, .lang, weight: 1.1),
         Key(mode == .english ? "English" : "বাংলা", .space, weight: 4.4),
         Key(punct, .punct, shift: punct, popup: splitScalars(punctPop)),
         Key("⏎", .enter, weight: 1.5)]
    }

    static func qwertyRows() -> [[Key]] {
        [[c("q", pop: "1"), c("w", pop: "2"), c("e", pop: "3 é è ê ë"), c("r", pop: "4"), c("t", pop: "5"),
          c("y", pop: "6 ý"), c("u", pop: "7 ú ü û"), c("i", pop: "8 í ï î"), c("o", pop: "9 ó ö ô"), c("p", pop: "0")],
         [c("a", pop: "@ á à â ä"), c("s", pop: "# ß"), c("d", pop: "$ ৳"), c("f", pop: "%"), c("g", pop: "&"),
          c("h", pop: "-"), c("j", pop: "+"), c("k", pop: "("), c("l", pop: ")")],
         [Key("⇧", .shift, weight: 1.5), c("z", pop: "*"), c("x", pop: "\""), c("c", pop: "' ç"), c("v", pop: ":"),
          c("b", pop: ";"), c("n", pop: "! ñ"), c("m", pop: "?"), Key("⌫", .delete, weight: 1.5)]]
    }

    public static func english() -> [[Key]] { qwertyRows() + [bottom(.english, ".", ". ? ! , ' \" - @ / :")] }

    /// Phonetic: QWERTY with Bangla hints so the user sees what each key gives.
    public static func phonetic() -> [[Key]] {
        let hints = ["q": "ক", "w": "ও", "e": "এ", "r": "র", "t": "ত", "y": "য়", "u": "উ", "i": "ই", "o": "অ", "p": "প",
                     "a": "আ", "s": "স", "d": "দ", "f": "ফ", "g": "গ", "h": "হ", "j": "জ", "k": "ক", "l": "ল",
                     "z": "য", "x": "ক্স", "c": "চ", "v": "ভ", "b": "ব", "n": "ন", "m": "ম"]
        let shiftHints = ["T": "ট", "D": "ড", "N": "ণ", "S": "শ", "R": "ড়", "O": "ও", "I": "ঈ", "U": "ঊ", "Z": "্য"]
        let rows = qwertyRows().map { row in
            row.map { k -> Key in
                guard k.type == .char else { return k }
                return Key(k.label, .char, shift: k.shiftLabel, popup: [hints[k.label]].compactMap { $0 } + k.popup.prefix(1), weight: 1,
                           shiftPopup: [shiftHints[k.shiftLabel] ?? hints[k.label]].compactMap { $0 } + k.popup.prefix(1))
            }
        }
        return rows + [bottom(.phonetic, "।", "। ? ! , ৳ - ঃ ঁ ্")]
    }

    public static func probhat() -> [[Key]] {
        [[pc("দ", "ধ", "ধ দ্ধ দ্দ দ্ব", "দ দ্ধ দ্দ দ্ব"), pc("ূ", "ঊ", "ঊ উ ু", "ূ উ ু"), pc("ী", "ঈ", "ঈ ই ি", "ী ই ি"),
          pc("র", "ড়", "ড় র্ ্র র্য ৰ ৱ", "র র্ ্র র্য ৰ ৱ"), pc("ট", "ঠ", "ঠ ট্ট ট্র", "ট ট্ট ট্র"), pc("এ", "ঐ", "ঐ ে ৈ", "এ ে ৈ"),
          pc("ু", "উ", "উ ঊ ূ", "ু ঊ ূ"), pc("ি", "ই", "ই ঈ ী", "ি ঈ ী"), pc("ও", "ঔ", "ঔ ো ৌ", "ও ো ৌ"), pc("প", "ফ", "ফ প্র প্ত প্প", "প প্র প্ত প্প"),
          pc("ে", "ৈ", "ৈ এ ঐ", "ে এ ঐ"), pc("ো", "ৌ", "ৌ ও ঔ ৗ", "ো ও ঔ ৗ")],
         [pw("া", "অ", "অ আ ঌ ৠ", "া আ ঌ ৠ"), pw("স", "ষ", "ষ স্ত স্থ স্ক", "স স্ত স্থ ষ্ট"), pw("ড", "ঢ", "ঢ ড্ড ৄ", "ড ড্ড ৄ"),
          pw("ত", "থ", "থ ৎ ত্ত ত্র", "ত ৎ ত্ত ত্র"), pw("গ", "ঘ", "ঘ গ্র গ্ন", "গ গ্র গ্ন"), pw("হ", "ঃ", "ঃ ঽ হ্ম", "হ ঽ হ্ম"),
          pw("জ", "ঝ", "ঝ ঞ জ্ঞ জ্জ", "জ ঞ জ্ঞ জ্জ"), pw("ক", "খ", "খ ক্ষ ক্ত ক্র", "ক ক্ষ ক্ত ক্র"), pw("ল", "ং", "ং ঁ ল্ল", "ল ঁ ল্ল")],
         [shiftKey, pc("য়", "য", "য ্য", "য় ্য"), pc("শ", "ঢ়", "ঢ় শ্র শ্চ", "শ শ্র শ্চ"), pc("চ", "ছ", "ছ চ্চ চ্ছ", "চ চ্চ চ্ছ"),
          pc("আ", "ঋ", "ঋ অ া", "আ অ া"), pc("ব", "ভ", "ভ ব্দ ব্ব ৰ", "ব ব্দ ব্ব ৰ"), pc("ন", "ণ", "ণ ঞ ন্ত ন্দ ন্ন", "ন ঞ ন্ত ন্দ ন্ন"),
          pc("ম", "ঙ", "ঙ ম্প ম্ব ঙ্গ", "ম ম্প ম্ব ঙ্গ"), pc("ৃ", "ঋ", "ঋ ৄ ঁ", "ৃ ৄ ঁ"), pc("্", "ঁ", "ঁ ৎ ঃ", "্ ৎ ঃ"), delKey],
         bottom(.probhat, "।", ". । ? ! ৳ - ঃ ঁ ৎ")]
    }

    static func unijoyRows(_ m: Mode) -> [[Key]] {
        [[pc("ঙ", "ং", "ং ঁ"), pc("য", "য়"), pc("ড", "ঢ"), pc("প", "ফ"), pc("ট", "ঠ"), pc("চ", "ছ"), pc("জ", "ঝ"), pc("হ", "ঞ", "ঞ ঃ"), pc("গ", "ঘ"), pc("ড়", "ঢ়")],
         [pc("ৃ", "র্", "র্ ঋ"), pc("ু", "ূ", "ূ উ ঊ"), pc("ি", "ী", "ী ই ঈ"), pc("া", "অ", "অ আ"), pc("্", "।"), pc("ব", "ভ"), pc("ক", "খ", "খ ক্ষ"), pc("ত", "থ", "থ ৎ"), pc("দ", "ধ")],
         [shiftKey, pc("্র", "্য"), pc("ও", "ৗ", "ৗ ঔ ো ৌ"), pc("ে", "ৈ", "ৈ এ ঐ"), pc("র", "ল"), pc("ন", "ণ"), pc("স", "ষ"), pc("ম", "শ"), delKey],
         bottom(m, "।", ". । ? ! ৳ - ঃ ঁ ৎ")]
    }
    /// Unijoy: Bijoy key positions, Unicode order. g = হসন্ত; হসন্ত + কার = স্বরবর্ণ.
    public static func unijoy() -> [[Key]] { unijoyRows(.unijoy) }
    /// বিজয় classic: same positions as Unijoy, typed in Bijoy's visual order (ি ে ৈ before the consonant).
    public static func bijoy() -> [[Key]] { unijoyRows(.bijoy) }

    /// বর্ণমালা: alphabet order. ⇧ = স্বরবর্ণ ও কার.
    public static func borno() -> [[Key]] {
        func z(_ a: String, _ b: String) -> [Key] { zip(sp(a), sp(b)).map { pc($0.0, $0.1) } }
        return [z("ক খ গ ঘ ঙ চ ছ জ ঝ ঞ", "অ আ ই ঈ উ ঊ ঋ এ ঐ ও"),
                z("ট ঠ ড ঢ ণ ত থ দ ধ ন", "ঔ া ি ী ু ূ ৃ ে ৈ ো"),
                z("প ফ ব ভ ম য র ল শ ষ", "ৌ ্ ্য ্র র্ ক্ষ জ্ঞ শ্র ত্র ঙ্গ"),
                [shiftKey] + z("স হ ড় ঢ় য় ৎ ং ঃ", "া ি ী ু ূ ে ো ঁ") + [delKey],
                bottom(.borno, "।", ". । ? ! ৳ - ঃ ঁ ৎ")]
    }

    /// জাতীয় (National, BDS 1520). Key map from OpenBangla Keyboard data/National_Jatiya.json.
    public static func jatiya() -> [[Key]] {
        [[pc("ঙ", "ং", "ং ৢ"), pc("য", "য়"), pc("ড", "ঢ", "ঢ ৄ"), pc("প", "ফ"), pc("ট", "ঠ"), pc("চ", "ছ"), pc("জ", "ঝ"), pc("হ", "ঞ", "ঞ ঽ"), pc("গ", "ঘ"), pc("ড়", "ঢ়")],
         [pc("ৃ", "ৗ", "ৗ ঋ ৠ"), pc("ু", "ূ", "ূ উ ঊ"), pc("ি", "ী", "ী ই ঈ"), pc("ব", "ভ", "ভ ৰ ৱ"), pc("্", "।", "। ॥"), pc("া", "অ", "অ আ"),
          pc("ক", "খ", "খ ক্ষ"), pc("ত", "থ", "থ ৎ"), pc("দ", "ধ", "ধ ঌ")],
         [shiftKey, pc("ঁ", "ঃ", "ঃ ৺"), pc("ো", "ৌ", "ৌ ও ঔ"), pc("ে", "ৈ", "ৈ এ ঐ"), pc("র", "ল"), pc("ন", "ণ"), pc("স", "ষ"), pc("ম", "শ"), delKey],
         bottom(.jatiya, "।", ". । ? ! ৳ - ঃ ঁ ৎ")]
    }

    /// ইনস্ক্রিপ্ট (InScript Bengali). Key map: xkeyboard-config symbols/in, ben_inscript.
    public static func inscript() -> [[Key]] {
        [[pc("ৌ", "ঔ"), pc("ৈ", "ঐ"), pc("া", "আ"), pc("ী", "ঈ"), pc("ূ", "ঊ"), pc("ব", "ভ"), pc("হ", "ঙ"), pc("গ", "ঘ"), pc("দ", "ধ"), pc("জ", "ঝ"), pc("ড", "ঢ"), pc("়", "ঞ")],
         [pc("ো", "ও"), pc("ে", "এ"), pc("্", "অ"), pc("ি", "ই"), pc("ু", "উ"), pc("প", "ফ"), pc("র", "ড়", "ড় ঢ়"), pc("ক", "খ", "খ ক্ষ"), pc("ত", "থ"), pc("চ", "ছ"), pc("ট", "ঠ")],
         [shiftKey, pc("ৎ", "ৎ", "ঃ"), pc("ং", "ঁ"), pc("ম", "ণ"), pc("ন", "ন"), pc("ল", "ল"), pc("স", "শ"), pc("ষ", "ষ"), pc("য়", "য"), pc("ৃ", "ঋ"), delKey],
         bottom(.inscript, "।", ". । ? ! ৳ - ঃ ঁ ৎ")]
    }

    /// অভ্র ইজি (Avro Easy fixed layout). Key map from OpenBangla Keyboard data/Avro_Easy.json.
    public static func avroEasy() -> [[Key]] {
        [[pc("ড়", "ঢ়"), pc("ং", "ঙ", "ঙ ঁ ঃ"), pc("য", "য়"), pc("র", "ল"), pc("ট", "ঠ"), pc("ড", "ঢ"), pc("ত", "থ", "থ ৎ"), pc("দ", "ধ"), pc("চ", "ছ"), pc("প", "ফ")],
         [pc("ো", "ৌ", "ৌ ও ঔ"), pc("ে", "ৈ", "ৈ এ ঐ"), pc("ু", "ূ", "ূ উ ঊ"), pc("ি", "ী", "ী ই ঈ"), pc("া", "অ", "অ আ"), pc("্", "।"), pc("জ", "ঝ"), pc("ক", "খ", "খ ক্ষ"), pc("গ", "ঘ")],
         [shiftKey, pc("ৃ", "র্", "র্ ঋ"), pc("্র", "্য"), pc("শ", "হ"), pc("স", "ষ"), pc("ব", "ভ", "ভ ৱ ৰ"), pc("ন", "ণ"), pc("ম", "ঞ"), delKey],
         bottom(.avroEasy, "।", ". । ? ! ৳ - ঃ ঁ ৎ")]
    }

    public static func rows(_ m: Mode) -> [[Key]] {
        switch m {
        case .english: return english(); case .phonetic: return phonetic(); case .probhat: return probhat(); case .unijoy: return unijoy()
        case .borno: return borno(); case .jatiya: return jatiya(); case .bijoy: return bijoy(); case .inscript: return inscript(); case .avroEasy: return avroEasy()
        }
    }

    public static func symbols(_ mode: Mode) -> [[Key]] {
        let bn = mode != .english
        return [numberRow(bn),
                sp("@ # ৳ & - + ( ) / _").map { Key($0, .char, shift: $0, popup: $0 == "৳" ? ["$", "€", "£", "₹", "¥"] : []) },
                [Key("=\\<", .symbols2, weight: 1.5)] + ["=", "*", "%", "\"", ":", ";"].map { Key($0, .char, shift: $0, popup: $0 == "\"" ? ["'", "“", "”"] : []) } +
                    [Key("!", .char, shift: "!", popup: ["?", "¡", "¿"]), Key("?", .char, shift: "?", popup: ["!", "'"]), Key("⌫", .delete, weight: 1.5)],
                [Key("ABC", .alpha, weight: 1.5), Key(",", .char, shift: ","), Key("😊", .emoji, weight: 1.1),
                 Key(" ", .space, weight: 4.4), Key(bn ? "।" : ".", .char, shift: "."), Key("⏎", .enter, weight: 1.5)]]
    }

    public static func symbols2(_ mode: Mode) -> [[Key]] {
        [sp("~ ` | • √ π ÷ × ¶ ∆").map { Key($0, .char, shift: $0) },
         sp("£ € $ ¢ ^ ° = { } \\").map { Key($0, .char, shift: $0) },
         [Key("?123", .symbols, weight: 1.5)] + sp("% © ® ™ ✓ [ ]").map { Key($0, .char, shift: $0) } + [Key("⌫", .delete, weight: 1.5)],
         [Key("ABC", .alpha, weight: 1.5), Key("<", .char, shift: "<"), Key(">", .char, shift: ">"),
          Key(" ", .space, weight: 4.4), Key("…", .char, shift: "…"), Key("⏎", .enter, weight: 1.5)]]
    }

    /// Number pad for number / phone fields (only used when the host app asks for one — iOS often shows its own).
    public static func numpad(_ phone: Bool) -> [[Key]] {
        func d(_ l: String, _ pop: String = "") -> Key { Key(l, .char, shift: l, popup: sp(pop)) }
        if phone {
            return [[d("1"), d("2"), d("3"), d("+", "( )")], [d("4"), d("5"), d("6"), d("-", "( )")],
                    [d("7"), d("8"), d("9"), Key("⌫", .delete)], [d("*", "#"), d("0", "+"), d("#", "*"), Key("⏎", .enter)]]
        }
        return [[d("1"), d("2"), d("3"), d("-", "/ :")], [d("4"), d("5"), d("6"), d(",", "/")],
                [d("7"), d("8"), d("9"), Key("⌫", .delete)], [Key("ABC", .alpha), d("0"), d(".", ": /"), Key("⏎", .enter)]]
    }
}
