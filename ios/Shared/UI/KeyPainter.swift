import UIKit
import MatraKiCore

/// Draws the keyboard background (solid, gradient, photo, procedural art) and key faces in all 17 shapes.
/// The Android ThemeArt has 34 hand-drawn scenes; here each art id maps to one of a smaller set of procedural
/// motifs in the theme's own ink colours (blobs, waves, grid, rain, snow, hearts, crescent & stars, star pattern,
/// lanterns, skyline, dunes, flag band).
enum KeyPainter {
    // ---------------------------------------------------------------- background
    static func background(_ ctx: CGContext, _ r: CGRect, _ look: Look) {
        let t = look.theme
        if let p = look.photo {
            p.draw(in: aspectFill(p.size, r))
            ctx.setFillColor(UIColor(white: t.dark ? 0 : 1, alpha: CGFloat(Store.settings.photoDim) / 100).cgColor); ctx.fill(r)
            return
        }
        if let p2 = look.page2 {
            let cs = CGColorSpaceCreateDeviceRGB()
            if let g = CGGradient(colorsSpace: cs, colors: [look.page.cgColor, p2.cgColor] as CFArray, locations: [0, 1]) {
                ctx.drawLinearGradient(g, start: CGPoint(x: r.midX, y: r.minY), end: CGPoint(x: r.midX, y: r.maxY), options: [])
            }
        } else { ctx.setFillColor(look.page.cgColor); ctx.fill(r) }
        if !t.art.isEmpty { art(ctx, r, t.art, UIColor(argb: t.ink1), UIColor(argb: t.ink2)) }
    }

    static func aspectFill(_ s: CGSize, _ r: CGRect) -> CGRect {
        let k = max(r.width / max(s.width, 1), r.height / max(s.height, 1))
        let w = s.width * k, h = s.height * k
        return CGRect(x: r.midX - w / 2, y: r.midY - h / 2, width: w, height: h)
    }

    struct Rng { var s: UInt64; mutating func next() -> CGFloat { s = s &* 6364136223846793005 &+ 1442695040888963407; return CGFloat((s >> 33) % 10_000) / 10_000 } }

    static func motif(_ id: String) -> String {
        switch id {
        case "waves", "pearl_sea", "barsha": return "waves"
        case "neon_grid": return "grid"
        case "rain": return "rain"
        case "snowfall", "winter_fog", "pine_night": return "snow"
        case "hearts", "roses", "love_line": return "hearts"
        case "crescent", "moon_phases", "night_domes", "milad", "hijri": return "crescent"
        case "geometric", "alpona", "marigold", "pitha": return "stars8"
        case "lanterns": return "lanterns"
        case "shaheed_minar", "smriti_soudho", "victory", "rayer_bazar", "bd_map", "mukti_sun", "shikha", "doha_skyline", "qatar_day": return "skyline"
        case "dunes", "paddy", "khejur", "kites": return "dunes"
        case "qatar_flag": return "flag"
        default: return "blobs"
        }
    }

    static func art(_ ctx: CGContext, _ r: CGRect, _ id: String, _ i1: UIColor, _ i2: UIColor) {
        var rng = Rng(s: UInt64(truncatingIfNeeded: id.hashValueStable) | 1)
        ctx.saveGState(); defer { ctx.restoreGState() }
        ctx.clip(to: r)
        switch motif(id) {
        case "waves":
            for k in 0..<5 {
                let p = UIBezierPath(); let y0 = r.minY + r.height * (0.25 + 0.16 * CGFloat(k))
                p.move(to: CGPoint(x: r.minX, y: y0))
                for x in stride(from: 0, through: r.width, by: 6) { p.addLine(to: CGPoint(x: r.minX + x, y: y0 + sin(x / r.width * .pi * 3 + CGFloat(k)) * 10)) }
                (k % 2 == 0 ? i1 : i2).withAlphaComponent(0.28).setStroke(); p.lineWidth = 2; p.stroke()
            }
        case "grid":
            let hz = r.minY + r.height * 0.35
            i1.withAlphaComponent(0.35).setStroke()
            for k in 0..<12 { let y = hz + pow(CGFloat(k) / 11, 1.8) * (r.maxY - hz); let p = UIBezierPath(); p.move(to: CGPoint(x: r.minX, y: y)); p.addLine(to: CGPoint(x: r.maxX, y: y)); p.lineWidth = 1; p.stroke() }
            i2.withAlphaComponent(0.35).setStroke()
            for k in -8...8 { let p = UIBezierPath(); p.move(to: CGPoint(x: r.midX, y: hz)); p.addLine(to: CGPoint(x: r.midX + CGFloat(k) * r.width / 6, y: r.maxY)); p.lineWidth = 1; p.stroke() }
        case "rain":
            for _ in 0..<70 { let x = r.minX + rng.next() * r.width, y = r.minY + rng.next() * r.height
                let p = UIBezierPath(); p.move(to: CGPoint(x: x, y: y)); p.addLine(to: CGPoint(x: x - 4, y: y + 12)); (rng.next() > 0.5 ? i1 : i2).withAlphaComponent(0.35).setStroke(); p.lineWidth = 1.2; p.stroke() }
        case "snow":
            for _ in 0..<60 { let d = 2 + rng.next() * 4; let c = CGRect(x: r.minX + rng.next() * r.width, y: r.minY + rng.next() * r.height, width: d, height: d)
                (rng.next() > 0.4 ? i2 : i1).withAlphaComponent(0.5).setFill(); UIBezierPath(ovalIn: c).fill() }
        case "hearts":
            for _ in 0..<14 { let s = 10 + rng.next() * 18; let c = CGPoint(x: r.minX + rng.next() * r.width, y: r.minY + rng.next() * r.height)
                (rng.next() > 0.5 ? i1 : i2).withAlphaComponent(0.25).setFill(); heart(c, s).fill() }
        case "crescent":
            let c = CGPoint(x: r.maxX - r.width * 0.16, y: r.minY + r.height * 0.22), rad = min(r.width, r.height) * 0.11
            i1.withAlphaComponent(0.55).setFill(); let m = UIBezierPath(arcCenter: c, radius: rad, startAngle: 0, endAngle: .pi * 2, clockwise: true)
            m.append(UIBezierPath(arcCenter: CGPoint(x: c.x + rad * 0.45, y: c.y - rad * 0.2), radius: rad * 0.9, startAngle: 0, endAngle: .pi * 2, clockwise: false)); m.usesEvenOddFillRule = true; m.fill()
            for _ in 0..<26 { let s = 1.5 + rng.next() * 3; i2.withAlphaComponent(0.6).setFill(); star(CGPoint(x: r.minX + rng.next() * r.width, y: r.minY + rng.next() * r.height * 0.8), s * 2, 4).fill() }
        case "stars8":
            let step: CGFloat = 46
            for row in 0...Int(r.height / step) + 1 { for col in 0...Int(r.width / step) + 1 {
                let c = CGPoint(x: r.minX + CGFloat(col) * step + (row % 2 == 0 ? 0 : step / 2), y: r.minY + CGFloat(row) * step)
                ((row + col) % 2 == 0 ? i1 : i2).withAlphaComponent(0.18).setFill(); star(c, 14, 8).fill() } }
        case "lanterns":
            for k in 0..<6 { let x = r.minX + r.width * (0.08 + 0.17 * CGFloat(k)); let len = r.height * (0.12 + rng.next() * 0.25)
                let l = UIBezierPath(); l.move(to: CGPoint(x: x, y: r.minY)); l.addLine(to: CGPoint(x: x, y: r.minY + len)); i2.withAlphaComponent(0.5).setStroke(); l.lineWidth = 1; l.stroke()
                i1.withAlphaComponent(0.45).setFill(); UIBezierPath(roundedRect: CGRect(x: x - 7, y: r.minY + len, width: 14, height: 22), cornerRadius: 6).fill() }
        case "skyline":
            i2.withAlphaComponent(0.35).setFill(); UIBezierPath(ovalIn: CGRect(x: r.midX - 34, y: r.minY + r.height * 0.18, width: 68, height: 68)).fill()
            var x = r.minX
            while x < r.maxX { let w = 14 + rng.next() * 26, h = r.height * (0.12 + rng.next() * 0.28)
                i1.withAlphaComponent(0.30).setFill(); UIBezierPath(rect: CGRect(x: x, y: r.maxY - h, width: w, height: h)).fill(); x += w + 3 }
        case "dunes":
            for k in 0..<3 { let p = UIBezierPath(); let y0 = r.maxY - r.height * (0.18 + 0.14 * CGFloat(k))
                p.move(to: CGPoint(x: r.minX, y: r.maxY)); p.addLine(to: CGPoint(x: r.minX, y: y0))
                p.addCurve(to: CGPoint(x: r.maxX, y: y0 - 10), controlPoint1: CGPoint(x: r.minX + r.width * 0.3, y: y0 - 40), controlPoint2: CGPoint(x: r.minX + r.width * 0.6, y: y0 + 30))
                p.addLine(to: CGPoint(x: r.maxX, y: r.maxY)); p.close(); (k % 2 == 0 ? i1 : i2).withAlphaComponent(0.22).setFill(); p.fill() }
        case "flag":
            let w = r.width * 0.22; i1.withAlphaComponent(0.85).setFill()
            let p = UIBezierPath(); p.move(to: CGPoint(x: r.minX, y: r.minY)); p.addLine(to: CGPoint(x: r.minX + w, y: r.minY))
            let n = 9; let h = r.height / CGFloat(n)
            for k in 0..<n { p.addLine(to: CGPoint(x: r.minX + w + 14, y: r.minY + h * (CGFloat(k) + 0.5))); p.addLine(to: CGPoint(x: r.minX + w, y: r.minY + h * CGFloat(k + 1))) }
            p.addLine(to: CGPoint(x: r.minX, y: r.maxY)); p.close(); p.fill()
        default:
            for k in 0..<4 { let d = r.height * (0.6 + rng.next() * 0.6); let c = CGRect(x: r.minX + rng.next() * r.width - d / 2, y: r.minY + rng.next() * r.height - d / 2, width: d, height: d)
                (k % 2 == 0 ? i1 : i2).withAlphaComponent(0.22).setFill(); UIBezierPath(ovalIn: c).fill() }
        }
    }

    static func heart(_ c: CGPoint, _ s: CGFloat) -> UIBezierPath {
        let p = UIBezierPath(); p.move(to: CGPoint(x: c.x, y: c.y + s * 0.35))
        p.addCurve(to: CGPoint(x: c.x - s * 0.5, y: c.y - s * 0.1), controlPoint1: CGPoint(x: c.x - s * 0.2, y: c.y + s * 0.15), controlPoint2: CGPoint(x: c.x - s * 0.5, y: c.y + s * 0.1))
        p.addArc(withCenter: CGPoint(x: c.x - s * 0.25, y: c.y - s * 0.1), radius: s * 0.25, startAngle: .pi, endAngle: 0, clockwise: true)
        p.addArc(withCenter: CGPoint(x: c.x + s * 0.25, y: c.y - s * 0.1), radius: s * 0.25, startAngle: .pi, endAngle: 0, clockwise: true)
        p.addCurve(to: CGPoint(x: c.x, y: c.y + s * 0.35), controlPoint1: CGPoint(x: c.x + s * 0.5, y: c.y + s * 0.1), controlPoint2: CGPoint(x: c.x + s * 0.2, y: c.y + s * 0.15))
        return p
    }
    static func star(_ c: CGPoint, _ r: CGFloat, _ n: Int) -> UIBezierPath {
        let p = UIBezierPath()
        for k in 0..<(n * 2) { let a = CGFloat(k) * .pi / CGFloat(n) - .pi / 2; let rr = k % 2 == 0 ? r : r * 0.45
            let pt = CGPoint(x: c.x + cos(a) * rr, y: c.y + sin(a) * rr); if k == 0 { p.move(to: pt) } else { p.addLine(to: pt) } }
        p.close(); return p
    }

    // ---------------------------------------------------------------- key faces
    static func facePath(_ shape: KeyShape, _ r: CGRect, radius: CGFloat, letter: Bool) -> UIBezierPath {
        if shape.round(letter: letter) { let d = min(r.width, r.height); return UIBezierPath(ovalIn: CGRect(x: r.midX - d / 2, y: r.midY - d / 2, width: d, height: d)) }
        func poly(_ pts: [(Double, Double)]) -> UIBezierPath {
            let p = UIBezierPath()
            for (i, q) in pts.enumerated() { let pt = CGPoint(x: r.minX + CGFloat(q.0) * r.width, y: r.minY + CGFloat(q.1) * r.height); if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) } }
            p.close(); return p
        }
        switch shape {
        case .hexagon: return poly(KeyShape.hexPoints(Double(r.width), Double(r.height)))
        case .octagon: return poly(KeyShape.octPoints(Double(r.width), Double(r.height)))
        case .cyber:
            let c = min(r.width, r.height) * 0.26
            return poly([(Double(c / r.width), 0), (1, 0), (1, Double(1 - c / r.height)), (Double(1 - c / r.width), 1), (0, 1), (0, Double(c / r.height))])
        case .squircle:
            let p = UIBezierPath(); let n = 48
            for i in 0..<n { let t = 2 * Double.pi * Double(i) / Double(n); let co = cos(t), si = sin(t)
                let x = (co < 0 ? -1 : 1) * pow(abs(co), 0.5), y = (si < 0 ? -1 : 1) * pow(abs(si), 0.5)
                let pt = CGPoint(x: r.minX + CGFloat(0.5 + 0.5 * x) * r.width, y: r.minY + CGFloat(0.5 + 0.5 * y) * r.height)
                if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) } }
            p.close(); return p
        default:
            let rad = CGFloat(shape.radius(user: Double(radius), w: Double(r.width), h: Double(r.height)))
            return UIBezierPath(roundedRect: r, cornerRadius: rad)
        }
    }

    /// One key: skirt / shadow, face, border.
    static func key(_ ctx: CGContext, _ r: CGRect, fill: UIColor, look: Look, letter: Bool, pressed: Bool) {
        let s = look.shape
        let depth = CGFloat(s.depth)
        var face = r
        if depth > 0 && !pressed { face.size.height -= depth }
        if depth > 0 {
            let skirt = facePath(s, r.offsetBy(dx: 0, dy: pressed ? 0 : 0), radius: look.radius, letter: letter)
            UIColor(argb: Themes.mix(fill.argb | 0xFF000000, 0xFF000000, look.dark ? 0.45 : 0.25)).withAlphaComponent(fill.cgColor.alpha).setFill(); skirt.fill()
            if pressed { face = face.offsetBy(dx: 0, dy: depth * 0.6) }
        }
        let p = facePath(s, face, radius: look.radius, letter: letter)
        if !s.ownShadow && !pressed {
            ctx.saveGState(); ctx.setShadow(offset: CGSize(width: 0, height: 1), blur: 0, color: look.shadow.cgColor)
            fill.setFill(); p.fill(); ctx.restoreGState()
        } else if s == .neumorph {
            ctx.saveGState(); ctx.setShadow(offset: CGSize(width: 2, height: 2), blur: 4, color: UIColor.black.withAlphaComponent(look.dark ? 0.5 : 0.18).cgColor)
            fill.setFill(); p.fill(); ctx.restoreGState()
            ctx.saveGState(); ctx.setShadow(offset: CGSize(width: -2, height: -2), blur: 4, color: UIColor.white.withAlphaComponent(look.dark ? 0.06 : 0.9).cgColor)
            fill.setFill(); p.fill(); ctx.restoreGState()
        } else { fill.setFill(); p.fill() }
        if pressed { look.keyPressed.setFill(); p.fill() }
        if s == .outline { look.text.withAlphaComponent(0.55).setStroke(); p.lineWidth = 1.2; p.stroke() }
        else if s == .glass { UIColor.white.withAlphaComponent(look.dark ? 0.22 : 0.7).setStroke(); p.lineWidth = 0.8; p.stroke() }
        else if look.borders && (s == .pixel || s == .mech) { look.border.setStroke(); p.lineWidth = s == .pixel ? 1.5 : 0.8; p.stroke() }
        if s == .pixel { // pixel highlight
            let hl = UIBezierPath(); hl.move(to: CGPoint(x: face.minX + 2, y: face.maxY - 3)); hl.addLine(to: CGPoint(x: face.minX + 2, y: face.minY + 2)); hl.addLine(to: CGPoint(x: face.maxX - 3, y: face.minY + 2))
            UIColor.white.withAlphaComponent(look.dark ? 0.15 : 0.6).setStroke(); hl.lineWidth = 2; hl.stroke()
        }
    }
}

extension String {
    /// Stable across launches (String.hashValue is seeded per process).
    var hashValueStable: Int { var h = 5381; for b in utf8 { h = (h &* 33) &+ Int(b) }; return h }
}
