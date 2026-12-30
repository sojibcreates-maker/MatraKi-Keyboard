import Foundation

public struct Candidate: Equatable {
    public let word: String
    public let score: Float
    public let dist: Float
    public init(_ word: String, _ score: Float, _ dist: Float = 0) { self.word = word; self.score = score; self.dist = dist }
}

/// Reader for the Android app's compact binary dictionaries (android/.../DictBin.kt, "MKD1"/"MKB1" v2), memory-mapped
/// so the keyboard extension stays well under its memory limit. Strings are one byte per character
/// (ASCII, or U+0980–U+09FF as 0x80–0xFF).
final class Mapped {
    let data: NSData
    let p: UnsafeRawPointer
    init(url: URL) throws {
        data = try NSData(contentsOf: url, options: .alwaysMapped)
        p = data.bytes
    }
    @inline(__always) func i32(_ off: Int) -> Int32 { p.loadUnaligned(fromByteOffset: off, as: Int32.self) }
    @inline(__always) func int(_ off: Int) -> Int { Int(i32(off)) }
    @inline(__always) func f32(_ off: Int) -> Float { p.loadUnaligned(fromByteOffset: off, as: Float.self) }
    @inline(__always) func u8(_ off: Int) -> UInt8 { p.load(fromByteOffset: off, as: UInt8.self) }
}

@inline(__always) func dec(_ b: UInt8) -> UInt32 { b < 0x80 ? UInt32(b) : 0x0980 + UInt32(b) - 0x80 }

/// One-byte-per-character strings in a mapped pool.
struct StrPool {
    let m: Mapped
    let off: [Int32]   // n + 1 prefix offsets (relative to base)
    let base: Int
    var count: Int { off.count - 1 }
    init(_ m: Mapped, lensAt: Int, n: Int, poolAt: Int) {
        self.m = m; base = poolAt
        var o = [Int32](repeating: 0, count: n + 1)
        for i in 0..<n { o[i + 1] = o[i] + Int32(m.u8(lensAt + i)) }
        off = o
    }
    func len(_ i: Int) -> Int { Int(off[i + 1] - off[i]) }
    func get(_ i: Int) -> String {
        let s = base + Int(off[i]), n = len(i)
        var u = String.UnicodeScalarView()
        for k in 0..<n { u.append(Unicode.Scalar(dec(m.u8(s + k)))!) }
        return String(u)
    }
    func cmp(_ i: Int, _ key: [UInt32]) -> Int {
        let s = base + Int(off[i]), n = len(i), mm = key.count, lim = min(n, mm)
        for k in 0..<lim { let a = dec(m.u8(s + k)), c = key[k]; if a != c { return a < c ? -1 : 1 } }
        return n - mm
    }
    func startsWith(_ i: Int, _ p: [UInt32]) -> Bool {
        let s = base + Int(off[i]), n = len(i)
        if n < p.count { return false }
        for k in 0..<p.count where dec(m.u8(s + k)) != p[k] { return false }
        return true
    }
}

@inline(__always) func u32(_ s: String) -> [UInt32] { s.unicodeScalars.map { $0.value } }
func cmpU(_ a: [UInt32], _ b: [UInt32]) -> Int {
    let lim = min(a.count, b.count)
    for k in 0..<lim where a[k] != b[k] { return a[k] < b[k] ? -1 : 1 }
    return a.count - b.count
}

/// Word list with prefix search, typo matches, phonetic lookup, next-word bigrams and a learning user dictionary
/// (port of android WordDict, binary path only).
public final class WordDict {
    public private(set) var ready = false
    public private(set) var bigramsReady = false
    let phoneticOn: Bool
    let userURL: URL?
    // shipped words
    private var wp: StrPool?
    private var n = 0
    private var freq: [Float] = []
    private var masks: [Int32] = []
    private var byWord: [Int32] = []
    private var kp: StrPool?
    private var byKey: [Int32] = []
    private var exc: [Int: String] = [:]
    // learned words appended in memory (index >= n)
    private var extra: [String] = []
    private var extraKeys: [String] = []
    private var memo: [Int: String] = [:]
    private var sigMemo: [Int: String] = [:]
    // bigrams
    private var bp: StrPool?
    private var bgFirst: [Int32] = []
    private var bgStart: [Int32] = [0]
    private var bgNext: [Int32] = []
    private var bgCount: [Int32] = []
    // learning
    public private(set) var user: [String: Int] = [:]
    private var userBg: [String: Int] = [:]
    private var seen: [String: Int] = [:]
    public private(set) var dirty = false
    public var today: () -> Int = { Int(Date().timeIntervalSince1970 / 86_400) }
    private var cache: [String: [Candidate]] = [:]
    private var cacheOrder: [String] = []

    public static let USER_BASE: Float = 5

    /// [userURL]: user_bn.txt / user_en.txt in the App Group container (nil = no learning on disk).
    public init(words: URL, bigrams: URL?, phonetic: Bool, userURL: URL?) {
        phoneticOn = phonetic; self.userURL = userURL
        do { try loadWords(words); ready = true } catch { ready = false }
        if let b = bigrams { do { try loadBigrams(b); bigramsReady = true } catch {} }
    }

    public var size: Int { n + extra.count }

    private func loadWords(_ url: URL) throws {
        let m = try Mapped(url: url)
        guard m.i32(0) == 0x314B444D, m.i32(4) == 2 else { throw NSError(domain: "dict", code: 1) }
        n = m.int(8); let ph = m.int(12) & 1 != 0
        let wb = m.int(16), kb = m.int(20), ne = m.int(24), _ = m.int(28)
        var p = 32
        freq = (0..<n).map { m.f32(p + 4 * $0) }; p += 4 * n
        masks = (0..<n).map { m.i32(p + 4 * $0) }; p += 4 * n
        byWord = (0..<n).map { m.i32(p + 4 * $0) }; p += 4 * n
        var excIdx: [Int] = []
        if ph { byKey = (0..<n).map { m.i32(p + 4 * $0) }; p += 4 * n; excIdx = (0..<ne).map { m.int(p + 4 * $0) }; p += 4 * ne }
        let wLens = p; p += n
        var kLens = 0, eLens = 0
        if ph { kLens = p; p += n; eLens = p; p += ne }
        wp = StrPool(m, lensAt: wLens, n: n, poolAt: p); p += wb
        if ph {
            kp = StrPool(m, lensAt: kLens, n: n, poolAt: p); p += kb
            let ep = StrPool(m, lensAt: eLens, n: ne, poolAt: p)
            for (i, wi) in excIdx.enumerated() { exc[wi] = ep.get(i) }
        }
        if !phoneticOn { byKey = [] }
        loadUser()
        for (w, u) in user where u > 0 && findWord(w) < 0 { addExtra(w) }
    }

    private func addExtra(_ w: String) {
        extra.append(w); extraKeys.append(Phonetic.keyOf(Phonetic.signature(w)))
        freq.append(WordDict.USER_BASE); masks.append(Qwerty.mask(w))
        // keep byWord / byKey sorted: insert at the right place
        let idx = Int32(n + extra.count - 1)
        let wk = u32(w)
        var lo = 0, hi = byWord.count
        while lo < hi { let mid = (lo + hi) / 2; if wcmp(Int(byWord[mid]), wk) < 0 { lo = mid + 1 } else { hi = mid } }
        byWord.insert(idx, at: lo)
        if phoneticOn && kp != nil {
            let kk = u32(extraKeys.last!)
            lo = 0; hi = byKey.count
            while lo < hi { let mid = (lo + hi) / 2; if kcmp(Int(byKey[mid]), kk) < 0 { lo = mid + 1 } else { hi = mid } }
            byKey.insert(idx, at: lo)
        }
    }

    private func loadBigrams(_ url: URL) throws {
        let m = try Mapped(url: url)
        guard m.i32(0) == 0x31424B4D, m.i32(4) == 2 else { throw NSError(domain: "dict", code: 2) }
        let ns = m.int(8), nf = m.int(12), np = m.int(16)
        var p = 32
        bgFirst = (0..<nf).map { m.i32(p + 4 * $0) }; p += 4 * nf
        bgStart = (0...nf).map { m.i32(p + 4 * $0) }; p += 4 * (nf + 1)
        bgNext = (0..<np).map { m.i32(p + 4 * $0) }; p += 4 * np
        bgCount = (0..<np).map { m.i32(p + 4 * $0) }; p += 4 * np
        bp = StrPool(m, lensAt: p, n: ns, poolAt: p + ns)
    }

    // ---------------------------------------------------------------- string access
    func word(_ i: Int) -> String {
        if i >= n { return extra[i - n] }
        if let s = memo[i] { return s }
        let s = wp!.get(i); memo[i] = s; return s
    }
    func wcmp(_ i: Int, _ k: [UInt32]) -> Int { i >= n ? cmpU(u32(extra[i - n]), k) : wp!.cmp(i, k) }
    func wstarts(_ i: Int, _ p: [UInt32]) -> Bool { i >= n ? extra[i - n].unicodeScalars.map { $0.value }.starts(with: p) : wp!.startsWith(i, p) }
    func wlen(_ i: Int) -> Int { i >= n ? extra[i - n].scalarCount : wp!.len(i) }
    func kcmp(_ i: Int, _ k: [UInt32]) -> Int { i >= n ? cmpU(u32(extraKeys[i - n]), k) : kp!.cmp(i, k) }
    func kstarts(_ i: Int, _ p: [UInt32]) -> Bool { i >= n ? u32(extraKeys[i - n]).starts(with: p) : kp!.startsWith(i, p) }
    func sig(_ i: Int) -> String {
        if let s = sigMemo[i] { return s }
        let s = exc[i] ?? Phonetic.signature(word(i)); sigMemo[i] = s; return s
    }

    private func cached(_ k: String, _ f: () -> [Candidate]) -> [Candidate] {
        if let v = cache[k] { return v }
        let v = f()
        cache[k] = v; cacheOrder.append(k)
        if cacheOrder.count > 160 { cache.removeValue(forKey: cacheOrder.removeFirst()) }
        return v
    }
    private func dropCache() { cache.removeAll(); cacheOrder.removeAll() }
    public func trimMemory() { dropCache(); memo.removeAll(); sigMemo.removeAll() }

    func findWord(_ w: String) -> Int {
        let k = u32(w)
        var lo = 0, hi = byWord.count - 1
        while lo <= hi {
            let mid = (lo + hi) / 2; let c = wcmp(Int(byWord[mid]), k)
            if c < 0 { lo = mid + 1 } else if c > 0 { hi = mid - 1 } else { return Int(byWord[mid]) }
        }
        return -1
    }
    public func contains(_ w: String) -> Bool { findWord(w) >= 0 || (user[w] ?? 0) > 0 }
    func f(_ i: Int) -> Float { user.isEmpty ? freq[i] : freq[i] + userBoost(word(i)) }
    func userBoost(_ w: String) -> Float {
        guard let u = user[w] else { return 0 }
        if u < 0 { return -60 }; if u == 0 { return 0 }
        let d = seen[w]
        return (2.5 + log(Float(u)) * 1.5) * (d == nil ? 1 : UserDecay.factor(today() - d!))
    }
    public func freqOf(_ w: String) -> Float {
        let i = findWord(w)
        if i < 0 { guard let u = user[w] else { return -1 }; return u > 0 ? WordDict.USER_BASE + userBoost(w) : -1 }
        return f(i)
    }
    public func isLearned(_ w: String) -> Bool { (user[w] ?? 0) > 0 }

    private func lowerBound(_ arr: [Int32], _ cmp: (Int) -> Int) -> Int {
        var lo = 0, hi = arr.count
        while lo < hi { let mid = (lo + hi) / 2; if cmp(Int(arr[mid])) < 0 { lo = mid + 1 } else { hi = mid } }
        return lo
    }

    /// Completions of a typed prefix (English / fixed Bangla layouts).
    public func complete(_ prefix: String, limit: Int = 6, caseFold: Bool = false) -> [Candidate] {
        if !ready || prefix.isEmpty { return [] }
        let p = caseFold ? prefix.lowercased() : prefix
        let pk = u32(p), pl = pk.count
        let all = cached("c\u{0}" + p) {
            var top = TopK(16)
            var i = lowerBound(byWord) { wcmp($0, pk) }
            var scanned = 0
            while i < byWord.count && scanned < 4000 {
                let idx = Int(byWord[i])
                if !wstarts(idx, pk) { break }
                let wl = wlen(idx)
                let bonus: Float = wl == pl ? 3 : -0.15 * Float(min(wl - pl, 8))
                top.offer(idx, f(idx) + bonus, 0); i += 1; scanned += 1
            }
            return top.result(self)
        }
        return Array(all.prefix(limit))
    }

    /// Spelling corrections for a word not in the list.
    public func corrections(_ typed: String, limit: Int = 4, scan: Int = 40000) -> [Candidate] {
        if !ready || typed.scalarCount < 2 { return [] }
        let t = typed.lowercased(); let ts = S(t); let tl = ts.count
        return cached("x\u{0}\(t)\u{0}\(limit)") {
            let maxC = Qwerty.maxSuggestCost(tl)
            let maxLen = tl <= 4 ? 1 : 2
            let tm = Qwerty.mask(t)
            let maxBits = tl <= 4 ? 3 : 5
            var top = TopK(limit)
            let end = min(size, scan)
            for i in 0..<end {
                if (masks[i] ^ tm).nonzeroBitCount > maxBits { continue }
                let dl = wlen(i) - tl
                if dl > maxLen || dl < -maxLen { continue }
                let w = word(i)
                let d = Qwerty.distance(ts, S(w), cap: maxC)
                if d > maxC || (d == 0 && w == t) { continue }
                top.offer(i, f(i) - d * 3, d)
            }
            return top.result(self)
        }
    }

    /// Phonetic candidates for a transliterated Bangla string.
    public func phonetic(_ translit: String, limit: Int = 6) -> [Candidate] {
        if !ready || !phoneticOn || kp == nil || translit.isEmpty { return [] }
        let all = cached("p\u{0}" + translit) { phoneticRaw(translit) }
        return Array(all.prefix(limit))
    }

    private func phoneticRaw(_ translit: String) -> [Candidate] {
        let sg = Phonetic.signature(translit), key = Phonetic.keyOf(sg)
        if key.isEmpty { return [] }
        let kk = u32(key)
        var out: [Candidate] = []
        var i = lowerBound(byKey) { kcmp($0, kk) }
        var c = 0
        while i < byKey.count && c < 400 {
            let idx = Int(byKey[i]); if kcmp(idx, kk) != 0 { break }
            let d = Phonetic.distance(sg, sig(idx))
            if d <= 2.2 { out.append(Candidate(word(idx), f(idx) - d * 3.2, d)) }
            i += 1; c += 1
        }
        if kk.count >= 2 {
            var scanned = 0; var comp = TopK(5)
            let sl = sg.scalarCount
            while i < byKey.count && scanned < 3000 {
                let idx = Int(byKey[i]); if !kstarts(idx, kk) { break }
                let s2 = sig(idx)
                let d = max(Phonetic.distance(sg, s2, bLen: sl + 1), 0)
                if d <= 1.0 { comp.offer(idx, f(idx) - d * 3.2 - 2.5 - 0.2 * Float(s2.scalarCount - sl), 1.5 + d) }
                i += 1; scanned += 1
            }
            out += comp.result(self)
        }
        // stable sort by score desc
        out = out.enumerated().sorted { $0.element.score != $1.element.score ? $0.element.score > $1.element.score : $0.offset < $1.offset }.map { $0.element }
        var seenW = Set<String>(); var res: [Candidate] = []
        for x in out where seenW.insert(x.word).inserted { res.append(x); if res.count >= 12 { break } }
        return res
    }

    private func bgRange(_ prev: String) -> Int {
        guard let bp = bp else { return -1 }
        let k = u32(prev)
        var lo = 0, hi = bgFirst.count - 1
        while lo <= hi {
            let mid = (lo + hi) / 2; let c = bp.cmp(Int(bgFirst[mid]), k)
            if c < 0 { lo = mid + 1 } else if c > 0 { hi = mid - 1 } else { return mid }
        }
        return -1
    }

    /// Next-word predictions: the user's own pairs first, then the corpus bigrams.
    public func next(_ prev: String, limit: Int = 5) -> [String] {
        if !ready || prev.isEmpty { return [] }
        var out: [String] = []
        for w in learnedAfter(prev) { if (user[w] ?? 0) >= 0 && !out.contains(w) { out.append(w) }; if out.count >= limit { return out } }
        if !bigramsReady { return out }
        var r = bgRange(prev); if r < 0 && prev.contains(where: { $0.isUppercase }) { r = bgRange(prev.lowercased()) }
        if r >= 0 {
            for k in Int(bgStart[r])..<Int(bgStart[r + 1]) {
                let w = bp!.get(Int(bgNext[k]))
                if (user[w] ?? 0) >= 0 && !out.contains(w) { out.append(w) }
                if out.count >= limit { break }
            }
        }
        return out
    }

    private func learnedAfter(_ prev: String) -> [String] {
        if userBg.isEmpty { return [] }
        let pre = prev + "\u{1}"
        return userBg.filter { $0.key.hasPrefix(pre) && $0.value >= 2 }.sorted { $0.value > $1.value }.prefix(4).map { String($0.key.dropFirst(pre.count)) }
    }

    public func bigramCount(_ prev: String, _ w: String) -> Int {
        if !bigramsReady || prev.isEmpty { return 0 }
        let r = bgRange(prev); if r < 0 { return 0 }
        let k = u32(w)
        for i in Int(bgStart[r])..<Int(bgStart[r + 1]) where bp!.cmp(Int(bgNext[i]), k) == 0 { return Int(bgCount[i]) }
        return 0
    }
    public func learnedPair(_ prev: String, _ w: String) -> Int { userBg[prev + "\u{1}" + w] ?? 0 }
    public func context(_ prev: String, _ w: String) -> Float { prev.isEmpty ? 0 : Suggest.contextBonus(bigramCount(prev, w), learnedPair(prev, w)) }

    // ---------------------------------------------------------------- learning
    public func learn(_ w: String, prev: String = "") {
        let l = w.scalarCount
        if !ready || l < 2 || l > 30 { return }
        let wasNew = findWord(w) < 0 && (user[w] ?? 0) <= 0
        user[w] = max(user[w] ?? 0, 0) + 1; dirty = true
        seen[w] = today()
        if wasNew && findWord(w) < 0 { addExtra(w) }
        let pl = prev.scalarCount
        if pl >= 1 && pl <= 30 && prev != w {
            let k = prev + "\u{1}" + w
            userBg[k] = (userBg[k] ?? 0) + 1
            if userBg.count > 4000 { for e in userBg.sorted(by: { $0.value < $1.value }).prefix(800) { userBg.removeValue(forKey: e.key) } }
        }
        dropCache()
    }
    public func forget(_ w: String) {
        user[w] = -1; dirty = true
        userBg = userBg.filter { !($0.key.hasSuffix("\u{1}" + w) || $0.key.hasPrefix(w + "\u{1}")) }
        dropCache()
    }
    public func clearUser() { user.removeAll(); userBg.removeAll(); seen.removeAll(); dirty = true; save(); dropCache() }

    private func side(_ suffix: String) -> URL? { userURL.map { $0.deletingLastPathComponent().appendingPathComponent($0.deletingPathExtension().lastPathComponent + suffix) } }
    private var bgURL: URL? { side("_bg.txt") }
    private var seenURL: URL? { side("_seen.txt") }

    private func lines(_ u: URL?) -> [Substring] {
        guard let u = u, let t = try? String(contentsOf: u, encoding: .utf8) else { return [] }
        return t.split(separator: "\n")
    }
    private func loadUser() {
        for l in lines(userURL) { if let t = l.firstIndex(of: "\t") { user[String(l[..<t])] = Int(l[l.index(after: t)...].trimmingCharacters(in: .whitespaces)) ?? 1 } }
        for l in lines(seenURL) { if let t = l.lastIndex(of: "\t"), let d = Int(l[l.index(after: t)...].trimmingCharacters(in: .whitespaces)) { seen[String(l[..<t])] = d } }
        let now = today()
        for (w, u) in user where u > 0 && seen[w] == nil { seen[w] = now }
        for l in lines(bgURL) { if let t = l.lastIndex(of: "\t") { userBg[l[..<t].replacingOccurrences(of: "\t", with: "\u{1}")] = Int(l[l.index(after: t)...].trimmingCharacters(in: .whitespaces)) ?? 1 } }
    }
    /// Same text formats as Android (user_bn.txt, user_bn_bg.txt, user_bn_seen.txt), so backups move between phones.
    public func save() {
        guard dirty, let u = userURL else { return }
        dirty = false
        writeAtomic(u, user.map { "\($0.key)\t\($0.value)" }.joined(separator: "\n"))
        if let b = bgURL { writeAtomic(b, userBg.map { "\($0.key.replacingOccurrences(of: "\u{1}", with: "\t"))\t\($0.value)" }.joined(separator: "\n")) }
        if let s = seenURL { writeAtomic(s, seen.filter { (user[$0.key] ?? 0) > 0 }.map { "\($0.key)\t\($0.value)" }.joined(separator: "\n")) }
    }

    struct TopK {
        let k: Int; var idx: [Int] = []; var sc: [Float] = []; var ds: [Float] = []
        init(_ k: Int) { self.k = k }
        mutating func offer(_ i: Int, _ s: Float, _ d: Float) {
            if idx.count == k && s <= sc[k - 1] { return }
            var p = idx.count
            if p < k { idx.append(i); sc.append(s); ds.append(d) } else { p = k - 1 }
            while p > 0 && sc[p - 1] < s { idx[p] = idx[p - 1]; sc[p] = sc[p - 1]; ds[p] = ds[p - 1]; p -= 1 }
            idx[p] = i; sc[p] = s; ds[p] = d
        }
        func result(_ d: WordDict) -> [Candidate] { (0..<idx.count).map { Candidate(d.word(idx[$0]), sc[$0], ds[$0]) } }
    }
}

/// Learned-word time decay: full for a month, then halving every 90 days, never below 35 %.
public enum UserDecay {
    public static func factor(_ idleDays: Int) -> Float {
        if idleDays <= 30 { return 1 }
        return max(0.35, Float(pow(0.5, Double(idleDays - 30) / 90.0)))
    }
}

/// Remembers which Bangla word the user picked for a Roman spelling (phonetic_memory.txt, same format as Android).
public final class PhoneticMemory {
    private var map: [String: String] = [:]
    private let url: URL?
    private var dirty = false
    public init(url: URL?) {
        self.url = url
        if let u = url, let t = try? String(contentsOf: u, encoding: .utf8) {
            for l in t.split(separator: "\n") { let p = l.split(separator: "\t", omittingEmptySubsequences: false); if p.count == 2 { map[String(p[0])] = String(p[1]) } }
        }
    }
    public func get(_ roman: String) -> String? { map[roman.lowercased()] }
    public func put(_ roman: String, _ word: String) { let l = roman.count; if l >= 1 && l <= 30 { map[roman.lowercased()] = word; dirty = true } }
    public func forgetWord(_ w: String) { let before = map.count; map = map.filter { $0.value != w }; if map.count != before { dirty = true } }
    public func clear() { map.removeAll(); dirty = true; save() }
    public func save() { guard dirty, let u = url else { return }; dirty = false; writeAtomic(u, map.map { "\($0.key)\t\($0.value)" }.joined(separator: "\n")) }
}
