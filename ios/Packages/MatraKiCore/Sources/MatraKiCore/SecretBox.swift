import Foundation
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif
#if canImport(CommonCrypto)
import CommonCrypto
#endif

/// URL-safe Base64 without padding (accepts both alphabets on decode), same as Android B64.
public enum B64 {
    public static func encode(_ d: Data, url: Bool = true) -> String {
        var s = d.base64EncodedString()
        if url { s = s.replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "") }
        return s
    }
    public static func decode(_ s0: String) -> Data? {
        var s = s0.filter { !$0.isWhitespace && $0 != "=" }.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        if s.contains(where: { !($0.isASCII && ($0.isLetter || $0.isNumber || $0 == "+" || $0 == "/")) }) { return nil }
        while s.count % 4 != 0 { s += "=" }
        return Data(base64Encoded: s)
    }
}

enum KDF {
    /// PBKDF2 (32-byte key). v1 = HMAC-SHA256, v2 = HMAC-SHA1 (Android's older phones).
    static func pbkdf2(_ pass: String, salt: Data, iterations: Int, sha1: Bool) -> Data {
        let pw = Data(pass.utf8)
        #if canImport(CommonCrypto)
        var out = [UInt8](repeating: 0, count: 32)
        _ = pw.withUnsafeBytes { p in salt.withUnsafeBytes { s in
            CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), p.baseAddress?.assumingMemoryBound(to: Int8.self), pw.count,
                                 s.baseAddress?.assumingMemoryBound(to: UInt8.self), salt.count,
                                 CCPseudoRandomAlgorithm(sha1 ? kCCPRFHmacAlgSHA1 : kCCPRFHmacAlgSHA256), UInt32(iterations), &out, 32)
        } }
        return Data(out)
        #else
        let key = SymmetricKey(data: pw)
        func mac(_ d: Data) -> [UInt8] { sha1 ? Array(HMAC<Insecure.SHA1>.authenticationCode(for: d, using: key)) : Array(HMAC<SHA256>.authenticationCode(for: d, using: key)) }
        var result: [UInt8] = []
        var block: UInt32 = 1
        while result.count < 32 {
            var u = mac(salt + Data([UInt8(block >> 24), UInt8((block >> 16) & 255), UInt8((block >> 8) & 255), UInt8(block & 255)]))
            var t = u
            if iterations > 1 { for _ in 1..<iterations { u = mac(Data(u)); for k in 0..<t.count { t[k] ^= u[k] } } }
            result += t; block += 1
        }
        return Data(result.prefix(32))
        #endif
    }
}

/// «গোপন বার্তা»: text locked with a passphrase both people know (AES-256-GCM, key from PBKDF2 with a random salt).
/// Format (same as Android, so messages open on either phone): «🔒MK1.» + Base64url(salt16 | iv12 | ciphertext+tag).
public enum SecretBox {
    public static let PREFIX = "🔒MK"
    public static let ITER = 60_000
    public static let MAX_CHARS = 4000
    public struct Bad: Error, Equatable { public let bn: String; public let en: String }

    public static func isSecret(_ t: String?) -> Bool { t.flatMap(find) != nil }
    /// The first sealed message inside [t].
    public static func find(_ t: String) -> String? { Rx("🔒MK[12]\\.[A-Za-z0-9_\\-]{40,}").groups(t)?.first }

    static func aad(_ v: Int) -> Data { Data([UInt8(ascii: "M"), UInt8(ascii: "K"), UInt8(v)]) }

    public static func seal(_ plain: String, pass: String, salt: Data? = nil, iv: Data? = nil) throws -> String {
        if pass.count < 4 { throw Bad(bn: "পাসফ্রেজ কমপক্ষে ৪ অক্ষরের দিন", en: "Use a passphrase of at least 4 characters") }
        if plain.isEmpty { throw Bad(bn: "লুকানোর মতো কোনো লেখা নেই", en: "There's no text to lock") }
        if plain.utf16.count > MAX_CHARS { throw Bad(bn: "লেখাটা অনেক বড় (সর্বোচ্চ ৪০০০ অক্ষর)", en: "The text is too long (4000 characters at most)") }
        let s = salt ?? Data((0..<16).map { _ in UInt8.random(in: 0...255) })
        let n = iv ?? Data((0..<12).map { _ in UInt8.random(in: 0...255) })
        let key = SymmetricKey(data: KDF.pbkdf2(pass, salt: s, iterations: ITER, sha1: false))
        let box = try AES.GCM.seal(Data(plain.utf8), using: key, nonce: try AES.GCM.Nonce(data: n), authenticating: aad(1))
        return PREFIX + "1." + B64.encode(s + n + box.ciphertext + box.tag)
    }

    public static func open(_ sealed0: String, pass: String) throws -> String {
        guard let sealed = find(sealed0) else { throw Bad(bn: "এটা মাত্রা-কী-র গোপন বার্তা নয়", en: "This isn't a MatraKi secret message") }
        let sc = Array(sealed.unicodeScalars)
        let v = Int(sc[PREFIX.unicodeScalars.count].value) - 48
        let body = str(sc[(PREFIX.unicodeScalars.count + 2)...])
        guard let raw = B64.decode(body), raw.count >= 16 + 12 + 16 else { throw Bad(bn: "বার্তাটা ভাঙা", en: "The message is damaged") }
        let b = [UInt8](raw)
        let key = SymmetricKey(data: KDF.pbkdf2(pass, salt: Data(b[0..<16]), iterations: ITER, sha1: v == 2))
        do {
            let box = try AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: Data(b[16..<28])), ciphertext: Data(b[28..<(b.count - 16)]), tag: Data(b[(b.count - 16)...]))
            let d = try AES.GCM.open(box, using: key, authenticating: aad(v))
            return String(decoding: d, as: UTF8.self)
        } catch { throw Bad(bn: "পাসফ্রেজ মেলেনি (বা বার্তা বদলে গেছে)", en: "Wrong passphrase (or the message was changed)") }
    }
}

/// AES-256-GCM sealing of the «আমার তথ্য» list and the clipboard history: "v1:" + b64(iv) + ":" + b64(ciphertext+tag).
/// The key is a random 256-bit key kept in the Keychain (shared through the App Group access group).
public enum AesGcm {
    public static func newKey() -> Data { SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) } }
    public static func seal(_ key: Data, _ plain: String) -> String? {
        guard let box = try? AES.GCM.seal(Data(plain.utf8), using: SymmetricKey(data: key)) else { return nil }
        return "v1:" + B64.encode(Data(box.nonce)) + ":" + B64.encode(box.ciphertext + box.tag)
    }
    public static func open(_ key: Data, _ sealed: String) -> String? {
        let p = sealed.components(separatedBy: ":")
        guard p.count == 3, p[0] == "v1", let iv = B64.decode(p[1]), let ct = B64.decode(p[2]), ct.count >= 16 else { return nil }
        guard let box = try? AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: iv), ciphertext: ct.prefix(ct.count - 16), tag: ct.suffix(16)),
              let d = try? AES.GCM.open(box, using: SymmetricKey(data: key)) else { return nil }
        return String(decoding: d, as: UTF8.self)
    }
}
