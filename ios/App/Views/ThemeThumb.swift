import UIKit
import MatraKiCore

/// Mini keyboard image drawn with the keyboard's own painter (same colours, art and key shape as the keyboard).
enum ThemeThumb {
    static var cache: [String: UIImage] = [:]
    static func image(_ t: Theme, shape: KeyShape, size: CGSize = CGSize(width: 160, height: 96), key: String) -> UIImage {
        if let c = cache[key] { return c }
        let look = Look(theme: t, shape: shape, radius: 8, borders: true, photo: t.photo.flatMap { UIImage(contentsOfFile: Store.dir(writable: false).appendingPathComponent($0).path) })
        let img = UIGraphicsImageRenderer(size: size).image { ctx in
            let c = ctx.cgContext
            KeyPainter.background(c, CGRect(origin: .zero, size: size), look)
            let rows = [10, 9, 7]; let kh: CGFloat = 22; let gap: CGFloat = 4
            for (ri, n) in rows.enumerated() {
                let kw = (size.width - 12 - gap * 9) / 10
                let total = CGFloat(n) * kw + CGFloat(n - 1) * gap
                var x = (size.width - total) / 2
                let y = 10 + CGFloat(ri) * (kh + gap)
                for _ in 0..<n { KeyPainter.key(c, CGRect(x: x, y: y, width: kw, height: kh), fill: look.key, look: look, letter: true, pressed: false); x += kw + gap }
            }
            let sp = CGRect(x: size.width * 0.25, y: 10 + 3 * (kh + gap), width: size.width * 0.5, height: kh - 4)
            KeyPainter.key(c, sp, fill: look.key, look: look, letter: false, pressed: false)
            look.accent.setFill(); UIBezierPath(roundedRect: CGRect(x: size.width * 0.78, y: sp.minY, width: size.width * 0.16, height: sp.height), cornerRadius: 5).fill()
            let a: [NSAttributedString.Key: Any] = [.font: Fonts.bn(11), .foregroundColor: look.text]
            ("অ আ ক" as NSString).draw(at: CGPoint(x: 10, y: size.height - 2 - 16 - 0), withAttributes: a)
        }
        cache[key] = img
        return img
    }
}
