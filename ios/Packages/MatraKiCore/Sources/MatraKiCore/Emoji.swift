import Foundation

/// The emoji list shared with Android (assets/emoji_kw.txt: emoji<TAB>keywords, in Unicode order), split into the
/// standard groups, with keyword search (English keywords + the Bangla words of emoji_words.txt).
public final class EmojiData {
    public struct Group { public let bn: String; public let icon: String; public let emoji: [String] }
    public private(set) var groups: [Group] = []
    private var keywords: [(String, String)] = []
    private var bnWords: [String: String] = [:]

    static let starts: [(String, String, String)] = [("😀", "হাসি", "😀"), ("👋", "মানুষ", "👋"), ("🐵", "প্রকৃতি", "🐵"), ("🍇", "খাবার", "🍔"),
                                                     ("🌍", "ভ্রমণ", "🚗"), ("🎃", "উৎসব", "⚽"), ("👓", "জিনিস", "💡"), ("🏧", "চিহ্ন", "❤️"), ("🏁", "পতাকা", "🏁")]

    public init(kw: URL?, words: URL?) {
        if let u = kw, let t = try? String(contentsOf: u, encoding: .utf8) {
            for l in t.split(separator: "\n") {
                let p = l.split(separator: "\t", maxSplits: 1).map(String.init)
                if p.count == 2 { keywords.append((p[0], p[1].lowercased())) }
            }
        }
        if let u = words, let t = try? String(contentsOf: u, encoding: .utf8) {
            for l in t.split(separator: "\n") where !l.hasPrefix("#") {
                let p = l.split(separator: "\t").map(String.init); if p.count == 2 { bnWords[p[0]] = p[1] }
            }
        }
        var cuts: [Int] = []
        for s in EmojiData.starts {
            let bare = s.0.unicodeScalars.first!
            cuts.append(keywords.firstIndex { $0.0.unicodeScalars.first == bare } ?? (cuts.last ?? 0))
        }
        cuts.append(keywords.count)
        for (i, s) in EmojiData.starts.enumerated() where cuts[i] < cuts[i + 1] {
            groups.append(Group(bn: s.1, icon: s.2, emoji: keywords[cuts[i]..<cuts[i + 1]].map { $0.0 }))
        }
    }
    public var count: Int { keywords.count }
    public func search(_ q: String, limit: Int = 40) -> [String] {
        let s = q.trimmingCharacters(in: .whitespaces).lowercased()
        if s.isEmpty { return [] }
        var out: [String] = []
        if let e = bnWords[s] { out.append(e) }
        for (k, v) in bnWords where k.hasPrefix(s) && !out.contains(v) { out.append(v); if out.count >= 6 { break } }
        for (e, k) in keywords where k.hasPrefix(s) || k.contains(" " + s) { if !out.contains(e) { out.append(e) }; if out.count >= limit { break } }
        return out
    }
    /// Emoji for a typed word (suggestion bar).
    public func forWord(_ w: String) -> String? { bnWords[w] ?? SmartTools.wordEmoji[w.lowercased()] }
}
