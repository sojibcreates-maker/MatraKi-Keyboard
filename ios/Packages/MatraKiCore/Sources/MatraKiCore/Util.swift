import Foundation

/// Code-point level string helpers. The Android engine works on UTF-16 chars; every Bangla letter, kar and sign is a
/// single BMP code point, so working on Unicode scalars gives the same results (Swift's `Character` would merge a
/// consonant with its kar into one grapheme, which is wrong for these algorithms).
public typealias Scalars = [Unicode.Scalar]

@inline(__always) func S(_ s: String) -> Scalars { Array(s.unicodeScalars) }
@inline(__always) func str(_ a: Scalars) -> String { var u = String.UnicodeScalarView(); u.append(contentsOf: a); return String(u) }
@inline(__always) func str<C: Collection>(_ a: C) -> String where C.Element == Unicode.Scalar { var u = String.UnicodeScalarView(); u.append(contentsOf: a); return String(u) }
@inline(__always) func sc(_ v: UInt32) -> Unicode.Scalar { Unicode.Scalar(v)! }

extension Unicode.Scalar {
    @inline(__always) var v: UInt32 { value }
    var isAsciiDigit: Bool { value >= 48 && value <= 57 }
    var isAsciiLetter: Bool { (value >= 65 && value <= 90) || (value >= 97 && value <= 122) }
    var isBangla: Bool { value >= 0x0980 && value <= 0x09FF }
    var isBanglaDigit: Bool { value >= 0x09E6 && value <= 0x09EF }
    var lowerAscii: Unicode.Scalar { (value >= 65 && value <= 90) ? sc(value + 32) : self }
    var isUpperAscii: Bool { value >= 65 && value <= 90 }
}

extension String {
    var scalarCount: Int { unicodeScalars.count }
    /// Scalars [from, to).
    func sub(_ from: Int, _ to: Int) -> String { str(Array(unicodeScalars)[from..<to]) }
    func hasScalarPrefix(_ p: String) -> Bool { unicodeScalars.starts(with: p.unicodeScalars) }
}

/// Minimal regex helpers over NSRegularExpression (Foundation on Apple and Linux).
struct Rx {
    let re: NSRegularExpression
    init(_ p: String, _ opts: NSRegularExpression.Options = []) { re = try! NSRegularExpression(pattern: p, options: opts) }
    func groups(_ s: String) -> [String]? {
        let ns = s as NSString
        guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return nil }
        return (0..<m.numberOfRanges).map { let r = m.range(at: $0); return r.location == NSNotFound ? "" : ns.substring(with: r) }
    }
    func matches(_ s: String) -> Bool {
        let ns = s as NSString
        guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return false }
        return m.range.location == 0 && m.range.length == ns.length
    }
    func contains(_ s: String) -> Bool { re.firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) != nil }
    func replace(_ s: String, _ f: ([String]) -> String) -> String {
        let ns = s as NSString
        var out = ""; var last = 0
        for m in re.matches(in: s, range: NSRange(location: 0, length: ns.length)) {
            out += ns.substring(with: NSRange(location: last, length: m.range.location - last))
            out += f((0..<m.numberOfRanges).map { let r = m.range(at: $0); return r.location == NSNotFound ? "" : ns.substring(with: r) })
            last = m.range.location + m.range.length
        }
        out += ns.substring(from: last)
        return out
    }
}

public enum Digits {
    static let bn = S("০১২৩৪৫৬৭৮৯")
    public static func bangla(_ s: String) -> String { str(s.unicodeScalars.map { $0.isAsciiDigit ? bn[Int($0.value - 48)] : $0 }) }
    public static func ascii(_ s: String) -> String { str(s.unicodeScalars.map { $0.isBanglaDigit ? sc($0.value - 0x09E6 + 48) : $0 }) }
}

/// Writes text atomically (temp file + rename).
public func writeAtomic(_ url: URL, _ text: String) {
    try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
    try? text.data(using: .utf8)?.write(to: url, options: .atomic)
}

/// Splits on a separator scalar at the code-point level. (String.split / components(separatedBy:) work on Characters,
/// and «space + kar» is a single Character, so " ু" would never split.)
public func splitScalars(_ s: String, _ sep: Unicode.Scalar = " ", omitEmpty: Bool = true) -> [String] {
    var out: [String] = []; var cur = String.UnicodeScalarView()
    for c in s.unicodeScalars { if c == sep { if !(omitEmpty && cur.isEmpty) { out.append(String(cur)) }; cur = String.UnicodeScalarView() } else { cur.append(c) } }
    if !(omitEmpty && cur.isEmpty) { out.append(String(cur)) }
    return out
}
