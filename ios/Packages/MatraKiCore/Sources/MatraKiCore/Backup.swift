import Foundation

/// «ব্যাকআপ ও রিস্টোর»: one .matraki file (JSON), same format as Android Backup.kt v2 — settings, learned words and
/// pairs, remembered spellings, shortcuts, and «আমার তথ্য» only when the user ticks it. Never: clipboard, codes, keys.
public enum Backup {
    public static let APP = "MatraKi"
    public static let VERSION = 2
    public static let MAX_BYTES = 20 * 1024 * 1024
    public static let FILES = ["user_bn.txt", "user_en.txt", "phonetic_memory.txt", "user_bn_bg.txt", "user_en_bg.txt", "user_bn_seen.txt", "user_en_seen.txt"]
    static let SKIP: Set<String> = ["clips", "clip_ts", "otp_seen", "otp_used", "groq_key", "dict_load_log", "cur_rates", "cur_rates_at", "dict_stamp", "ai_stamp", "voice_pending", "custom_photo"]
    public static func skip(_ k: String) -> Bool { SKIP.contains(k) || k.hasPrefix("bg_stamp") || k.hasPrefix("perf_") || k.hasPrefix("upd_") }
    static let keyOk = Rx("^[A-Za-z0-9_.\\-]{1,64}$")
    public struct Bad: Error, Equatable { public let bn: String; public let en: String }

    public struct Data {
        public var prefs: [String: Any]
        public var files: [String: String]
        public var made: Int64
        public var appVersion: String
        public var info: [InfoEntry]
    }

    public static func export(prefs: [String: Any], files: [String: String], appVersion: String, now: Date = Date(), info: [InfoEntry]? = nil) -> String {
        var p: [String: Any] = [:]
        for (k, v) in prefs where !skip(k) && keyOk.matches(k) {
            switch v {
            case let a as [String]: p[k] = ["set": a.sorted()]
            case let x as Bool: p[k] = x
            case let x as Int: p[k] = x
            case let x as Double: p[k] = ["float": x]
            case let x as String: p[k] = x
            default: continue
            }
        }
        var f: [String: String] = [:]
        for n in FILES { if let c = files[n] { f[n] = c } }
        var root: [String: Any] = ["app": APP, "version": VERSION, "made": Int64(now.timeIntervalSince1970 * 1000), "appVersion": appVersion, "prefs": p, "files": f]
        if let i = info, !i.isEmpty { root["info"] = InfoCodec.encode(i) }
        let d = try! JSONSerialization.data(withJSONObject: root, options: [.sortedKeys])
        return String(data: d, encoding: .utf8)!
    }

    public static func parse(_ text: String) throws -> Data {
        if text.utf8.count > MAX_BYTES { throw Bad(bn: "ফাইলটা অনেক বড়, এটা মাত্রাকির ব্যাকআপ নয়", en: "The file is too big to be a MatraKi backup") }
        let t = text.hasPrefix("\u{FEFF}") ? String(text.dropFirst()) : text
        guard let raw = t.data(using: .utf8), let root = (try? JSONSerialization.jsonObject(with: raw)) as? [String: Any] else {
            throw Bad(bn: "ফাইলটা পড়া গেল না (JSON নয়)", en: "Couldn't read the file (not JSON)")
        }
        guard (root["app"] as? String) == APP else { throw Bad(bn: "এটা মাত্রাকির ব্যাকআপ ফাইল নয়", en: "Not a MatraKi backup file") }
        guard let ver = root["version"] as? Int else { throw Bad(bn: "ব্যাকআপের সংস্করণ নেই", en: "The backup has no version") }
        if ver < 1 || ver > VERSION { throw Bad(bn: "এই ব্যাকআপ নতুন সংস্করণের, আগে মাত্রাকি আপডেট করুন", en: "This backup is from a newer version; update MatraKi first") }
        guard let pin = root["prefs"] as? [String: Any] else { throw Bad(bn: "ব্যাকআপে সেটিংস নেই", en: "The backup has no settings") }
        var prefs: [String: Any] = [:]
        for (k, v) in pin where keyOk.matches(k) && !skip(k) {
            if let m = v as? [String: Any] {
                if let s = m["set"] as? [String] { prefs[k] = s }
                else if let l = m["long"] as? Int { prefs[k] = l }
                else if let f = m["float"] as? Double { prefs[k] = f }
            } else if isJSONBool(v) { prefs[k] = (v as? Bool) ?? ((v as? NSNumber)?.boolValue ?? false)
            } else if let x = v as? NSNumber {
                if x.doubleValue == Double(x.intValue) { prefs[k] = x.intValue } else { prefs[k] = x.doubleValue }
            } else if let s = v as? String { prefs[k] = s }
        }
        var files: [String: String] = [:]
        if let fm = root["files"] as? [String: Any] { for (n, c) in fm { if FILES.contains(n), let s = c as? String, s.utf8.count < MAX_BYTES { files[n] = s } } }
        return Data(prefs: prefs, files: files, made: (root["made"] as? Int).map { Int64($0) } ?? 0, appVersion: root["appVersion"] as? String ?? "",
                    info: InfoCodec.decode(root["info"] as? String))
    }

    /// Lines "key…\tnumber": the bigger number wins (a negative «forgotten» mark here stays); else this phone's line wins.
    public static func mergeLines(_ cur: String?, _ add: String?) -> String {
        guard let add = add, !add.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return cur ?? "" }
        guard let cur = cur, !cur.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return add }
        var order: [String] = []; var out: [String: String] = [:]; var heads: [String] = []
        func key(_ l: String) -> (String, Double?) {
            guard let i = l.lastIndex(of: "\t"), i != l.startIndex else { return (l, nil) }
            if let n = Double(l[l.index(after: i)...]) { return (String(l[..<i]), n) }
            return (String(l[..<l.firstIndex(of: "\t")!]), nil)
        }
        for l in cur.components(separatedBy: "\n") where !l.trimmingCharacters(in: .whitespaces).isEmpty {
            if l.hasPrefix("#") { if !heads.contains(l) { heads.append(l) }; continue }
            let k = key(l).0; if out[k] == nil { order.append(k) }; out[k] = l
        }
        for l in add.components(separatedBy: "\n") where !l.trimmingCharacters(in: .whitespaces).isEmpty {
            if l.hasPrefix("#") { if heads.isEmpty { heads.append(l) }; continue }
            let (k, n) = key(l)
            guard let old = out[k] else { order.append(k); out[k] = l; continue }
            if let n = n, let on = key(old).1, on >= 0, n > on { out[k] = l }
        }
        return (heads + order.map { out[$0]! }).joined(separator: "\n")
    }

    public static func mergeInfo(_ cur: [InfoEntry], _ add: [InfoEntry], replace: Bool) -> [InfoEntry] {
        if add.isEmpty { return cur }
        if replace { return Array(add.prefix(InfoCodec.MAX)) }
        return Array((cur + add.filter { a in !cur.contains { $0.type == a.type && $0.value == a.value } }).prefix(InfoCodec.MAX))
    }

    /// JSONSerialization returns NSNumber for both true and 1 on Apple platforms; tell them apart by the type encoding.
    static func isJSONBool(_ v: Any) -> Bool {
        if let n = v as? NSNumber { let t = String(cString: n.objCType); return t == "c" || t == "B" }
        return v is Bool
    }

    public static func fileName(_ now: Date = Date()) -> String {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"
        return "matraki-backup-\(f.string(from: now)).matraki"
    }
}
