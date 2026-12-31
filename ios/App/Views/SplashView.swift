import SwiftUI
import UIKit

/// 1.1: the launch splash — the shapla logo animation once per cold start: the petals bloom, the red disc pops, the gold
/// ring draws, the «ম» headstroke swipes in and its body grows, a gloss sweep with sparkles, then «মাত্রা-কী» and
/// "MatraKi Keyboard". Same layers, easing and timings as the desktop (MatraKiSplash.cpp) and Android (SplashView.kt)
/// apps and the logo video, painted live from one sprite atlas (matraki_splash.png, table in SplashAtlas.swift).
/// A tap skips it; it fades out by itself; with Reduce Motion it shows the finished logo for 0.8 s.
struct SplashOverlay: View {
    /// CI screenshots: draw this moment and stay (-MKShot splash -MKSplashT 2.6)
    var freezeAt: Double? = nil
    var onDone: () -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start = Date()
    @State private var fadeFrom: Double? = nil
    @State private var finished = false

    static let playEnd = 3.9, fade = 0.32
    static let bg = Color(red: 0xF6 / 255, green: 0xF7 / 255, blue: 0xF4 / 255)

    private var playEnd: Double { reduceMotion ? 0.8 : Self.playEnd }

    var body: some View {
        TimelineView(.animation(paused: freezeAt != nil)) { tl in
            let e = tl.date.timeIntervalSince(start)
            let t = freezeAt ?? (reduceMotion ? 4.5 : min(e, 4.5))
            let from = fadeFrom ?? playEnd
            let a = freezeAt != nil ? 1.0 : 1 - SplashPainter.eIo3(SplashPainter.cl((e - from) / Self.fade))
            Canvas { ctx, size in
                SplashPainter.paint(ctx, size: size, t: t, alpha: a)
            }
        }
        .ignoresSafeArea()
        .contentShape(Rectangle())
        .onTapGesture { skip() }
        .accessibilityHidden(true)
        .onAppear {
            start = Date()
            guard freezeAt == nil else { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + playEnd + Self.fade) { end() }
        }
    }

    private func skip() {
        guard freezeAt == nil, fadeFrom == nil else { return }
        let e = Date().timeIntervalSince(start)
        if e >= playEnd { return }
        fadeFrom = e
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.fade) { end() }
    }

    private func end() {
        if finished { return }
        finished = true
        onDone()
    }
}

/// Paints the 1080-unit scene (icon 600 at 540,425; text below) fitted into the view.
enum SplashPainter {
    // ---------- easing (anim.py) ----------
    static func cl(_ x: Double) -> Double { min(1, max(0, x)) }
    static func prog(_ t: Double, _ a: Double, _ b: Double) -> Double { cl((t - a) / (b - a)) }
    static func eOut3(_ u: Double) -> Double { 1 - pow(1 - u, 3) }
    static func eIo3(_ u: Double) -> Double { u < 0.5 ? 4 * u * u * u : 1 - pow(-2 * u + 2, 3) / 2 }
    static func eBack(_ u: Double, _ c: Double = 1.70158) -> Double { let c3 = c + 1; return 1 + c3 * pow(u - 1, 3) + c * pow(u - 1, 2) }

    // sprite indices (same order as make_assets.py / MatraKiSplash.cpp / SplashView.kt)
    static let tile = 0, tileSh = 1, back0 = 2, backSh0 = 10, front0 = 18, frontSh0 = 26, disc = 34, discSh = 35, ring = 36
    static let maMatra = 37, maBody = 38, maSh = 39, gloss = 40, textBn = 41, textEn = 42
    static let icon: CGFloat = 600, icx: CGFloat = 540, icy: CGFloat = 425
    static let C = SplashAtlas.canvas

    /// one CGImage per sprite, cut from the atlas once
    static let sprites: [CGImage] = {
        guard let u = Bundle.main.url(forResource: "matraki_splash", withExtension: "png"),
              let img = UIImage(contentsOfFile: u.path)?.cgImage else { return [] }
        let r = SplashAtlas.rows
        return (0..<r.count / 6).compactMap { i in
            img.cropping(to: CGRect(x: r[i * 6], y: r[i * 6 + 1], width: r[i * 6 + 2], height: r[i * 6 + 3]))
        }
    }()
    static var available: Bool { sprites.count == SplashAtlas.rows.count / 6 }

    /// 2x2 matrix, column-vector convention (out = M * in), like numpy in anim.py
    struct M2 {
        var a: CGFloat, b: CGFloat, c: CGFloat, d: CGFloat
        static func * (l: M2, o: M2) -> M2 { M2(a: l.a * o.a + l.b * o.c, b: l.a * o.b + l.b * o.d, c: l.c * o.a + l.d * o.c, d: l.c * o.b + l.d * o.d) }
        var t: M2 { M2(a: a, b: c, c: b, d: d) }
    }
    static func rot(_ deg: Double) -> M2 { let r = deg * .pi / 180; return M2(a: CGFloat(cos(r)), b: CGFloat(-sin(r)), c: CGFloat(sin(r)), d: CGFloat(cos(r))) }
    static func diag(_ x: CGFloat, _ y: CGFloat) -> M2 { M2(a: x, b: 0, c: 0, d: y) }
    /// affine about a pivot: out = piv + M (in - piv)
    static func about(_ m: M2, _ p: CGPoint) -> CGAffineTransform {
        CGAffineTransform(a: m.a, b: m.c, c: m.b, d: m.d, tx: p.x - (m.a * p.x + m.b * p.y), ty: p.y - (m.c * p.x + m.d * p.y))
    }
    static func petalM(_ ang: Double, _ u: Double, w0: Double = 0.35, spin: Double = -38) -> M2 {
        let s = max(0, eBack(u, 1.5)), w = w0 + (1 - w0) * eOut3(u), A = rot(ang)
        return rot(spin * (1 - eOut3(u))) * A * diag(CGFloat(w * s), CGFloat(s)) * A.t
    }

    static func sprite(_ ctx: GraphicsContext, _ i: Int, _ opacity: Double, _ alpha: Double, _ tf: CGAffineTransform = .identity) {
        let o = opacity * alpha
        guard o > 0.002, i < sprites.count else { return }
        let r = SplashAtlas.rows
        var g = ctx
        g.concatenate(tf)
        g.opacity = min(1, o)
        g.draw(Image(decorative: sprites[i], scale: 1), in: CGRect(x: r[i * 6 + 4], y: r[i * 6 + 5], width: r[i * 6 + 2], height: r[i * 6 + 3]))
    }
    static func text(_ ctx: GraphicsContext, _ i: Int, _ cx: CGFloat, _ cy: CGFloat, _ opacity: Double, _ alpha: Double) {
        let o = opacity * alpha
        guard o > 0.002, i < sprites.count else { return }
        let r = SplashAtlas.rows, f = icon / C
        var g = ctx
        g.opacity = min(1, o)
        g.draw(Image(decorative: sprites[i], scale: 1),
               in: CGRect(x: cx + CGFloat(r[i * 6 + 4]) * f, y: cy + CGFloat(r[i * 6 + 5]) * f, width: CGFloat(r[i * 6 + 2]) * f, height: CGFloat(r[i * 6 + 3]) * f))
    }
    static func white(_ a: Double, _ r: Double = 1, _ g: Double = 1, _ b: Double = 1) -> Color { Color(red: r, green: g, blue: b, opacity: cl(a)) }

    static func paint(_ ctx: GraphicsContext, size: CGSize, t: Double, alpha: Double) {
        var base = ctx
        base.fill(Path(CGRect(origin: .zero, size: size)), with: .color(SplashOverlay.bg.opacity(alpha)))
        let side = min(size.width, size.height)
        base.translateBy(x: (size.width - side) / 2, y: (size.height - side) / 2)
        base.scaleBy(x: side / 1080, y: side / 1080)
        base.fill(Path(CGRect(x: 0, y: 0, width: 1080, height: 1080)), with: .radialGradient(
            Gradient(stops: [.init(color: white(0.43 * alpha), location: 0), .init(color: white(0.16 * alpha), location: 0.4),
                             .init(color: white(0.008 * alpha), location: 0.8), .init(color: white(0), location: 1)]),
            center: CGPoint(x: icx, y: icy), startRadius: 0, endRadius: 1300))
        guard available else { return }
        let s = 0.85 + 0.15 * eBack(prog(t, 0, 0.6), 2.2)
        let op = eOut3(prog(t, 0, 0.3))
        var ic = base
        ic.translateBy(x: icx, y: icy); ic.scaleBy(x: CGFloat(s), y: CGFloat(s)); ic.translateBy(x: -icon / 2, y: -icon / 2)
        ic.scaleBy(x: icon / C, y: icon / C)
        drawIcon(ic, t: t, op: op, alpha: alpha)
        sparkles(base, t: t, s: CGFloat(s), alpha: alpha)
        let u1 = eOut3(prog(t, 3.0, 3.6)), u2 = eOut3(prog(t, 3.12, 3.6))
        text(base, textBn, icx, 818 + 34 * CGFloat(1 - u1), u1, alpha)
        text(base, textEn, icx, 918 + 26 * CGFloat(1 - u2), u2, alpha)
    }

    static func drawIcon(_ ctx: GraphicsContext, t: Double, op: Double, alpha: Double) {
        let c = CGPoint(x: C / 2, y: C / 2)
        sprite(ctx, tileSh, op, alpha); sprite(ctx, tile, op, alpha)
        var g = ctx
        g.clip(to: Path(roundedRect: CGRect(x: 0, y: 0, width: C, height: C), cornerRadius: C * 0.225))
        // petals: back ring then front ring, staggered spiral
        let rings: [(Int, Int, Double, Double, Double, Double)] = [(back0, backSh0, 0.40, 22.5, 0.055, 0.55), (front0, frontSh0, 0.80, 0, 0.05, 0.50)]
        for (spr, sh, n0, baseAng, st, dur) in rings {
            for i in 0..<8 {
                let u = prog(t, n0 + Double(i) * st, n0 + Double(i) * st + dur)
                if u <= 0 { continue }
                let tf = about(petalM(baseAng + Double(i) * 45, u), c)
                let o = cl(u * 4)
                sprite(g, sh + i, op * o * cl(u * 1.5), alpha, tf)
                sprite(g, spr + i, op * o, alpha, tf)
            }
        }
        // red disc pop 0 -> 1.08 -> 1, gold ring sweep with a travelling glint
        let ud = prog(t, 1.2, 1.8)
        if ud > 0 {
            let ds = ud < 0.6 ? 1.08 * eOut3(ud / 0.6) : 1.08 - 0.08 * eIo3((ud - 0.6) / 0.4)
            let dsc = CGFloat(max(ds, 1e-3))
            let tf = about(diag(dsc, dsc), c)
            sprite(g, discSh, op * cl(ud * 4), alpha, tf)
            sprite(g, disc, op * cl(ud * 6), alpha, tf)
            let v = prog(t, 1.35, 1.85)
            if v > 0 {
                let sw = eIo3(v) * 2 * .pi
                if v < 1 {
                    var rg = g
                    var pie = Path(); pie.move(to: c)
                    let n = max(2, Int(sw / 0.05))
                    for k in 0...n {   // polygon arc from the top, clockwise on screen
                        let th = sw * Double(k) / Double(n)
                        pie.addLine(to: CGPoint(x: c.x + C * CGFloat(sin(th)), y: c.y - C * CGFloat(cos(th))))
                    }
                    pie.closeSubpath()
                    rg.clip(to: pie)
                    sprite(rg, ring, op, alpha, tf)
                    let r2 = 0.215 * C * CGFloat(ds)
                    let hp = CGPoint(x: c.x + r2 * CGFloat(sin(sw)), y: c.y - r2 * CGFloat(cos(sw)))
                    let sig = 0.012 * C, ga = 0.9 * sin(.pi * v) * op * alpha
                    let gc = (1.0, 242.0 / 255, 204.0 / 255)
                    g.fill(Path(ellipseIn: CGRect(x: hp.x - 3 * sig, y: hp.y - 3 * sig, width: 6 * sig, height: 6 * sig)), with: .radialGradient(
                        Gradient(stops: [.init(color: white(ga, gc.0, gc.1, gc.2), location: 0), .init(color: white(ga * 0.37, gc.0, gc.1, gc.2), location: 0.33),
                                         .init(color: white(ga * 0.02, gc.0, gc.1, gc.2), location: 0.66), .init(color: white(0, gc.0, gc.1, gc.2), location: 1)]),
                        center: hp, startRadius: 0, endRadius: 3 * sig))
                } else {
                    sprite(g, ring, op, alpha, tf)
                }
            }
        }
        // «ম»: the headstroke wipes in left to right, then the body grows from under it
        let mp = prog(t, 1.7, 2.02), bp = prog(t, 1.88, 2.4)
        if mp > 0 || bp > 0 {
            let piv = CGPoint(x: C / 2, y: SplashAtlas.maCut)
            let bs = CGFloat(bp > 0 ? 0.55 + 0.45 * eBack(bp, 1.6) : 0.55)
            let tb = about(diag(bs, bs), piv)
            sprite(g, maSh, op * min(1, 0.3 * cl(mp * 2) + 0.7 * eOut3(bp)), alpha, tb)
            if mp > 0 {
                let x0 = SplashAtlas.maX0, x1 = SplashAtlas.maX1, soft = 0.03 * C
                let xw = x0 - soft + (x1 - x0 + 2 * soft) * CGFloat(eIo3(mp))
                var mg = g
                mg.clip(to: Path(CGRect(x: 0, y: 0, width: max(0, xw), height: C)))
                sprite(mg, maMatra, op, alpha)
            }
            if bp > 0 { sprite(g, maBody, op * eOut3(cl(bp * 1.6)), alpha, tb) }
        }
        sprite(g, gloss, op * eOut3(prog(t, 2.0, 2.45)), alpha)
        // glossy light sweep across the tile: q = (x + 0.55 y) / size
        let us = prog(t, 2.4, 3.0)
        if us > 0 && us < 1 {
            let pos = -0.35 + 2.2 * eIo3(us)
            let k = C / (1 + 0.55 * 0.55)
            let qa = pos - 0.4, qb = pos + 0.4
            var stops: [Gradient.Stop] = []
            for i in 0...32 {
                let f = Double(i) / 32, q = qa + (qb - qa) * f
                let band = 0.42 * exp(-pow((q - pos) / 0.10, 2)) + 0.35 * exp(-pow((q - pos - 0.05) / 0.022, 2))
                stops.append(.init(color: white(band * op * alpha), location: f))
            }
            g.fill(Path(CGRect(x: 0, y: 0, width: C, height: C)), with: .linearGradient(Gradient(stops: stops),
                startPoint: CGPoint(x: CGFloat(qa) * k, y: CGFloat(qa) * k * 0.55), endPoint: CGPoint(x: CGFloat(qb) * k, y: CGFloat(qb) * k * 0.55)))
        }
    }

    static let sparks: [(CGFloat, CGFloat, Double, CGFloat)] = [(0.33, -0.33, 2.52, 0.060), (-0.30, 0.33, 2.66, 0.048), (0.07, -0.16, 2.80, 0.040)]
    static func sparkles(_ ctx: GraphicsContext, t: Double, s: CGFloat, alpha: Double) {
        for (dx, dy, t0, r0) in sparks {
            let u = prog(t, t0, t0 + 0.5)
            if u <= 0 || u >= 1 { continue }
            let env = pow(sin(.pi * u), 1.2)
            let r = r0 * icon * s * CGFloat(0.4 + 0.6 * env)
            let a = env * alpha
            var g = ctx
            g.translateBy(x: icx + dx * icon * s, y: icy + dy * icon * s)
            g.rotate(by: .degrees(20 * u))
            let L = r * 0.95, w = r * 0.09
            var star = Path()
            star.move(to: CGPoint(x: L, y: 0))
            star.addQuadCurve(to: CGPoint(x: 0, y: L), control: CGPoint(x: w, y: w))
            star.addQuadCurve(to: CGPoint(x: -L, y: 0), control: CGPoint(x: -w, y: w))
            star.addQuadCurve(to: CGPoint(x: 0, y: -L), control: CGPoint(x: -w, y: -w))
            star.addQuadCurve(to: CGPoint(x: L, y: 0), control: CGPoint(x: w, y: -w))
            star.closeSubpath()
            let sc = (1.0, 1.0, 247.0 / 255)
            g.fill(star, with: .radialGradient(Gradient(stops: [.init(color: white(a, sc.0, sc.1, sc.2), location: 0),
                                                              .init(color: white(a * 0.78, sc.0, sc.1, sc.2), location: 0.55),
                                                              .init(color: white(0, sc.0, sc.1, sc.2), location: 1)]),
                                               center: .zero, startRadius: 0, endRadius: L))
            let cr = r * 0.34
            g.fill(Path(ellipseIn: CGRect(x: -cr, y: -cr, width: 2 * cr, height: 2 * cr)), with: .radialGradient(
                Gradient(stops: [.init(color: white(a, sc.0, sc.1, sc.2), location: 0), .init(color: white(a * 0.59, sc.0, sc.1, sc.2), location: 0.5),
                                 .init(color: white(0, sc.0, sc.1, sc.2), location: 1)]), center: .zero, startRadius: 0, endRadius: cr))
        }
    }
}
