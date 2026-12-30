import Foundation
import Security
import MatraKiCore

/// Shared storage of the container app and the keyboard: the App Group (settings, learned words, «আমার তথ্য»,
/// clipboard history, the voice hand-off). Without the App Group (unsigned simulator builds, or a sideload tool
/// that did not register the group) everything falls back to this process' own storage.
enum Store {
    static let defaultGroup = "group.com.sojib.matraki"
    /// The App Group this build is really signed with. Sideload tools (AltStore, SideStore, Sideloadly) re-sign with
    /// the user's free Apple ID and often rename the group (group.com.sojib.matraki.<TEAMID>); the real name is in the
    /// embedded provisioning profile of the app and of the keyboard. Unsigned / simulator builds use the default.
    static let group: String = resolveGroup()
    private static func resolveGroup() -> String {
        guard let u = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"),
              let d = try? Data(contentsOf: u), let s = String(data: d, encoding: .isoLatin1),
              let a = s.range(of: "<?xml"), let b = s.range(of: "</plist>", range: a.lowerBound..<s.endIndex),
              let pd = String(s[a.lowerBound..<b.upperBound]).data(using: .isoLatin1),
              let pl = (try? PropertyListSerialization.propertyList(from: pd, options: [], format: nil)) as? [String: Any],
              let ent = pl["Entitlements"] as? [String: Any],
              let groups = ent["com.apple.security.application-groups"] as? [String], !groups.isEmpty else { return defaultGroup }
        return groups.first { $0.hasPrefix(defaultGroup) } ?? groups[0]
    }
    static let defaults: UserDefaults = UserDefaults(suiteName: group) ?? .standard
    static let settings = Settings(defaults)

    /// The shared folder, or this process' Application Support folder.
    static let groupDir: URL? = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)
    static var localDir: URL {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("MatraKi", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
    /// The keyboard can write to the App Group only with «Allow Full Access»; it then learns into the shared files.
    static func dir(writable: Bool = true) -> URL {
        if let g = groupDir, writable || FileManager.default.fileExists(atPath: g.path) {
            try? FileManager.default.createDirectory(at: g, withIntermediateDirectories: true)
            return g
        }
        return localDir
    }
    static var isShared: Bool { groupDir != nil }

    static func resource(_ name: String) -> URL? {
        let n = name as NSString
        return Bundle.main.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension)
    }

    // ------------------------------------------------------------------ dictionaries (one copy per process)
    private static var _bn: WordDict?, _en: WordDict?, _mem: PhoneticMemory?, _emoji: EmojiData?
    static func dicts(learnDir: URL) -> (WordDict?, WordDict?, PhoneticMemory) {
        if _bn == nil, let w = resource("bn_index.bin") {
            _bn = WordDict(words: w, bigrams: resource("bn_bigrams.bin"), phonetic: true, userURL: learnDir.appendingPathComponent("user_bn.txt"))
        }
        if _en == nil, let w = resource("en_words.bin") {
            _en = WordDict(words: w, bigrams: resource("en_bigrams.bin"), phonetic: false, userURL: learnDir.appendingPathComponent("user_en.txt"))
        }
        if _mem == nil { _mem = PhoneticMemory(url: learnDir.appendingPathComponent("phonetic_memory.txt")) }
        return (_bn, _en, _mem!)
    }
    static var emoji: EmojiData {
        if _emoji == nil { _emoji = EmojiData(kw: resource("emoji_kw.txt"), words: resource("emoji_words.txt")) }
        return _emoji!
    }
}

/// The AES-256 key that seals «আমার তথ্য» and the clipboard history, kept in the Keychain. The App Group name is
/// used as the keychain access group so the keyboard can read it; without it the key is per process.
enum KeyVault {
    static let service = "com.sojib.matraki.vault"
    static func key(_ account: String = "info_v1") -> Data? {
        if let k = read(account, group: Store.group) ?? read(account, group: nil) { return k }
        let k = AesGcm.newKey()
        if write(account, k, group: Store.group) || write(account, k, group: nil) { return k }
        return nil
    }
    private static func base(_ account: String, _ group: String?) -> [String: Any] {
        var q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: account]
        if let g = group { q[kSecAttrAccessGroup as String] = g }
        return q
    }
    private static func read(_ account: String, group: String?) -> Data? {
        var q = base(account, group); q[kSecReturnData as String] = true; q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: CFTypeRef?
        return SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess ? out as? Data : nil
    }
    private static func write(_ account: String, _ data: Data, group: String?) -> Bool {
        var q = base(account, group); q[kSecValueData as String] = data
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
        return SecItemAdd(q as CFDictionary, nil) == errSecSuccess
    }
    /// A user secret (the optional Groq API key for voice), app only.
    static func secret(_ account: String) -> String? { read(account, group: nil).flatMap { String(data: $0, encoding: .utf8) } }
    static func setSecret(_ account: String, _ value: String?) {
        SecItemDelete(base(account, nil) as CFDictionary)
        if let v = value, !v.isEmpty { _ = write(account, Data(v.utf8), group: nil) }
    }
}

/// «আমার তথ্য»: the entries sealed with AES-GCM in the shared folder (never in UserDefaults, never in a backup unless
/// the user ticks it).
enum InfoStore {
    static var file: URL { Store.dir(writable: false).appendingPathComponent("info.sealed") }
    static func load() -> [InfoEntry] {
        guard let k = KeyVault.key(), let s = try? String(contentsOf: file, encoding: .utf8), let plain = AesGcm.open(k, s) else { return [] }
        return InfoCodec.decode(plain)
    }
    static func save(_ l: [InfoEntry]) {
        guard let k = KeyVault.key(), let s = AesGcm.seal(k, InfoCodec.encode(l)) else { return }
        writeAtomic(Store.dir().appendingPathComponent("info.sealed"), s)
    }
}

/// Clipboard history (sealed JSON), written by the keyboard (needs Full Access), shown and cleared in both.
enum ClipStore {
    static func url(_ writable: Bool) -> URL { Store.dir(writable: writable).appendingPathComponent("clips.sealed") }
    static func load() -> [ClipItem] {
        guard let k = KeyVault.key("clip_v1"), let s = try? String(contentsOf: url(false), encoding: .utf8), let p = AesGcm.open(k, s),
              let d = p.data(using: .utf8), let l = try? JSONDecoder().decode([ClipItem].self, from: d) else { return [] }
        let st = Store.settings
        return ClipSafety.prune(l, now: Date().timeIntervalSince1970, expireH: st.clipExpireH, codeMin: st.clipHideSensitive ? st.clipCodeMin : 0)
    }
    static func save(_ l: [ClipItem]) {
        guard let k = KeyVault.key("clip_v1"), let d = try? JSONEncoder().encode(l), let s = AesGcm.seal(k, String(decoding: d, as: UTF8.self)) else { return }
        writeAtomic(url(true), s)
    }
}

/// Voice typing hand-off: the app (which may use the microphone) leaves the text here, the keyboard types it.
enum VoiceHandoff {
    static var file: URL { Store.dir().appendingPathComponent("voice_pending.json") }
    static func put(_ text: String) {
        let d = try? JSONSerialization.data(withJSONObject: ["text": text, "at": Date().timeIntervalSince1970])
        if let d = d { try? d.write(to: file, options: .atomic) }
    }
    /// Text waiting for the keyboard (at most 10 minutes old); removed once taken.
    static func take() -> String? {
        guard let d = try? Data(contentsOf: Store.dir(writable: false).appendingPathComponent("voice_pending.json")),
              let m = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any], let t = m["text"] as? String, let at = m["at"] as? Double else { return nil }
        try? FileManager.default.removeItem(at: Store.dir(writable: false).appendingPathComponent("voice_pending.json"))
        return Date().timeIntervalSince1970 - at < 600 ? t : nil
    }
}
