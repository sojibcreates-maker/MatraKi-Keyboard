import UIKit
import MatraKiCore

protocol KeysViewDelegate: AnyObject {
    func keyTapped(_ key: Key, text: String)
    func specialTapped(_ type: KType, key: Key)
    func deleteRepeat()
    func moveCursor(_ by: Int)
    func langLongPress()
    func globeTapped(_ view: UIView, _ event: UIEvent?)
}

/// The key grid: laid out from MatraKiCore layouts, drawn in one pass with CoreGraphics (no view per key), touches
/// resolved to the nearest key, preview balloon, long-press alternates, delete repeat, space-drag cursor, shift
/// lock and the key-press effects.
final class KeysView: UIView {
    weak var delegate: KeysViewDelegate?
    var look: Look { didSet { setNeedsDisplay() } }
    var rows: [[Key]] = [] { didSet { setNeedsLayout(); setNeedsDisplay() } }
    /// 0 off, 1 once, 2 caps lock.
    var shift = 0 { didSet { if shift != oldValue { setNeedsDisplay() } } }
    var showHints = true
    var popupPreview = true
    var spaceCursor = true
    var effect: KeyEffect = .ripple
    var enterTitle: String? = nil
    var enterIsAccent = false
    var spaceTitle = ""
    var globeKey: Bool = false

    private var frames: [[CGRect]] = []
    private var pressed: (Int, Int)? = nil
    private let preview = PreviewBalloon()
    private var altPopup: AltPopup? = nil
    private var longTimer: Timer?, repeatTimer: Timer?
    private var lastShiftTap: TimeInterval = 0
    private var touchStart: CGPoint = .zero
    private var cursorMode = false
    private var cursorAcc: CGFloat = 0

    init(look: Look) {
        self.look = look
        super.init(frame: .zero)
        isMultipleTouchEnabled = false
        isOpaque = false
        contentMode = .redraw
        addSubview(preview); preview.isHidden = true
    }
    required init?(coder: NSCoder) { fatalError() }

    static let gapH: CGFloat = 5, gapV: CGFloat = 8, padX: CGFloat = 3, padTop: CGFloat = 4, padBottom: CGFloat = 4

    override func layoutSubviews() {
        super.layoutSubviews()
        let n = max(rows.count, 1)
        let rowH = (bounds.height - KeysView.padTop - KeysView.padBottom) / CGFloat(n)
        var fs: [[CGRect]] = []
        for (ri, row) in rows.enumerated() {
            let units = row.reduce(Float(0)) { $0 + $1.weight }
            let unitW = (bounds.width - 2 * KeysView.padX) / CGFloat(max(units, 10))
            let rowW = CGFloat(units) * unitW
            var x = (bounds.width - rowW) / 2
            let y = KeysView.padTop + CGFloat(ri) * rowH
            var rf: [CGRect] = []
            for k in row {
                let w = CGFloat(k.weight) * unitW
                rf.append(CGRect(x: x + KeysView.gapH / 2, y: y + KeysView.gapV / 2, width: w - KeysView.gapH, height: rowH - KeysView.gapV))
                x += w
            }
            fs.append(rf)
        }
        frames = fs
        updateAccessibility()
    }

    // ---------------------------------------------------------------- drawing
    func label(_ k: Key) -> String {
        switch k.type {
        case .space: return spaceTitle.isEmpty ? k.label : spaceTitle
        case .shift, .delete, .enter, .emoji: return ""
        case .char, .punct: return shift > 0 ? k.shiftLabel : k.label
        default: return k.label
        }
    }
    func isSpecial(_ k: Key) -> Bool { ![.char, .punct, .space].contains(k.type) }

    override func draw(_ rect: CGRect) {
        guard let ctx = UIGraphicsGetCurrentContext() else { return }
        KeyPainter.background(ctx, bounds, look)
        for (ri, row) in rows.enumerated() where ri < frames.count {
            for (ki, k) in row.enumerated() where ki < frames[ri].count {
                let r = frames[ri][ki]
                let isPressed = pressed.map { $0 == (ri, ki) } ?? false
                let accentKey = (k.type == .enter && enterIsAccent) || (k.type == .shift && shift == 2)
                let fill = accentKey ? look.accent : (isSpecial(k) ? look.special : look.key)
                KeyPainter.key(ctx, r, fill: fill, look: look, letter: k.type == .char, pressed: isPressed)
                drawLabel(k, r, ink: accentKey ? look.accentText : look.text)
            }
        }
    }

    func drawLabel(_ k: Key, _ r: CGRect, ink: UIColor) {
        let face = CGRect(x: r.minX, y: r.minY, width: r.width, height: r.height - CGFloat(look.shape.depth))
        if let sym = symbol(k) {
            let cfg = UIImage.SymbolConfiguration(pointSize: 18, weight: .regular)
            if let img = UIImage(systemName: sym, withConfiguration: cfg)?.withTintColor(ink, renderingMode: .alwaysOriginal) {
                img.draw(at: CGPoint(x: face.midX - img.size.width / 2, y: face.midY - img.size.height / 2))
            }
            return
        }
        let s = label(k)
        let bangla = s.unicodeScalars.contains { $0.value >= 0x0980 && $0.value <= 0x09FF }
        var size: CGFloat = k.type == .space ? 15 : (bangla ? 22 : (s.count > 1 ? 15 : 22))
        if k.type == .lang || k.type == .symbols || k.type == .alpha || k.type == .symbols2 { size = bangla ? 15 : 14 }
        // long labels (the layout key «ফনেটিক», «অভ্র ইজি») shrink to fit inside their key instead of spilling over
        let avail = max(face.width - 4, 8)
        let natural = (s as NSString).size(withAttributes: [.font: Fonts.label(s, size)]).width
        if natural > avail { size = max(10, (size * avail / natural).rounded(.down)) }
        let font = Fonts.label(s, size)
        let p = NSMutableParagraphStyle(); p.alignment = .center; p.lineBreakMode = .byClipping
        let attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: k.type == .space ? look.hint : ink, .paragraphStyle: p]
        let ts = (s as NSString).boundingRect(with: CGSize(width: face.width + 20, height: 200), options: [.usesLineFragmentOrigin, .usesFontLeading], attributes: attrs, context: nil)
        // centred on the glyph box; Tiro's tall ascenders/descenders (ি ু ৃ ঁ) stay inside the key
        (s as NSString).draw(with: CGRect(x: face.minX - 10, y: face.midY - ts.height / 2, width: face.width + 20, height: ts.height + 4),
                             options: [.usesLineFragmentOrigin, .usesFontLeading], attributes: attrs, context: nil)
        if showHints && k.type == .char, let h = k.hint(shift > 0), h != s, face.width > 22 {
            let ha: [NSAttributedString.Key: Any] = [.font: Fonts.label(h, 10), .foregroundColor: look.hint]
            let hs = (h as NSString).size(withAttributes: ha)
            (h as NSString).draw(at: CGPoint(x: face.maxX - hs.width - 3, y: face.minY + 2), withAttributes: ha)
        }
    }

    func symbol(_ k: Key) -> String? {
        switch k.type {
        case .shift: return shift == 2 ? "capslock.fill" : (shift == 1 ? "shift.fill" : "shift")
        case .delete: return "delete.left"
        case .enter: return enterTitle == nil ? "return" : nil
        case .emoji: return "face.smiling"
        default: return k.label == "🌐" ? "globe" : nil
        }
    }

    // ---------------------------------------------------------------- touches
    func keyAt(_ p: CGPoint) -> (Int, Int)? {
        var best: (Int, Int)? = nil; var bd = CGFloat.greatestFiniteMagnitude
        for (ri, rf) in frames.enumerated() { for (ki, r) in rf.enumerated() {
            if r.insetBy(dx: -KeysView.gapH / 2, dy: -KeysView.gapV / 2).contains(p) { return (ri, ki) }
            let dx = r.midX - p.x, dy = r.midY - p.y; let d = dx * dx + dy * dy; if d < bd { bd = d; best = (ri, ki) }
        } }
        return best
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let t = touches.first, let at = keyAt(t.location(in: self)) else { return }
        // a second finger finishes the first key (fast two-thumb typing)
        if pressed != nil { finishTouch(commit: true) }
        pressed = at; touchStart = t.location(in: self); cursorMode = false; cursorAcc = 0
        let k = rows[at.0][at.1]
        Haptics.tap()
        setNeedsDisplay(frames[at.0][at.1].insetBy(dx: -8, dy: -8))
        playEffect(frames[at.0][at.1])
        if k.type == .char || k.type == .punct { if popupPreview { preview.show(label(k), over: frames[at.0][at.1], look: look, in: self) } }
        if k.type == .delete {
            delegate?.specialTapped(.delete, key: k)
            repeatTimer = Timer.scheduledTimer(withTimeInterval: 0.42, repeats: false) { [weak self] _ in
                self?.repeatTimer = Timer.scheduledTimer(withTimeInterval: 0.06, repeats: true) { [weak self] _ in self?.delegate?.deleteRepeat() }
            }
        }
        if k.type == .lang || !k.popup.isEmpty || (k.type == .punct) {
            longTimer = Timer.scheduledTimer(withTimeInterval: 0.33, repeats: false) { [weak self] _ in self?.longPress() }
        }
        if k.type == .lang && globeKey == false { /* long-press opens the layout picker */ }
    }

    func longPress() {
        guard let at = pressed else { return }
        let k = rows[at.0][at.1]
        if k.type == .lang { pressed = nil; setNeedsDisplay(); delegate?.langLongPress(); return }
        let alts = ([label(k)] + (shift > 0 ? k.shiftPopup : k.popup)).reduce(into: [String]()) { if !$1.isEmpty && !$0.contains($1) { $0.append($1) } }
        if alts.count < 2 { return }
        preview.isHidden = true
        let pop = AltPopup(alts: alts, look: look)
        pop.place(over: frames[at.0][at.1], in: self)
        addSubview(pop); altPopup = pop
        Haptics.tap()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let t = touches.first, let at = pressed else { return }
        let p = t.location(in: self)
        if let pop = altPopup { pop.select(at: convert(p, to: pop)); return }
        let k = rows[at.0][at.1]
        if k.type == .space && spaceCursor {
            let dx = p.x - touchStart.x
            if !cursorMode && abs(dx) > 14 { cursorMode = true; longTimer?.invalidate() }
            if cursorMode { let step: CGFloat = 9; let total = dx - cursorAcc; let n = Int(total / step); if n != 0 { delegate?.moveCursor(n); cursorAcc += CGFloat(n) * step } }
            return
        }
        // slide to a neighbouring key before lifting
        if k.type == .char, let now = keyAt(p), now != at, rows[now.0][now.1].type == .char {
            longTimer?.invalidate(); pressed = now; setNeedsDisplay()
            if popupPreview { preview.show(label(rows[now.0][now.1]), over: frames[now.0][now.1], look: look, in: self) }
            if !rows[now.0][now.1].popup.isEmpty { longTimer = Timer.scheduledTimer(withTimeInterval: 0.33, repeats: false) { [weak self] _ in self?.longPress() } }
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) { lastEvent = event; finishTouch(commit: true) }
    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) { finishTouch(commit: false) }
    private var lastEvent: UIEvent?

    func finishTouch(commit: Bool) {
        longTimer?.invalidate(); repeatTimer?.invalidate(); longTimer = nil; repeatTimer = nil
        preview.isHidden = true
        defer { pressed = nil; altPopup?.removeFromSuperview(); altPopup = nil; setNeedsDisplay() }
        guard commit, let at = pressed else { return }
        let k = rows[at.0][at.1]
        if let pop = altPopup { if let s = pop.selected { delegate?.keyTapped(k, text: s) }; return }
        if cursorMode { return }
        switch k.type {
        case .char, .punct: delegate?.keyTapped(k, text: label(k))
        case .delete: break
        case .shift:
            let now = Date().timeIntervalSince1970
            if now - lastShiftTap < 0.32 { shift = 2 } else { shift = shift == 0 ? 1 : 0 }
            lastShiftTap = now
            delegate?.specialTapped(.shift, key: k)
        default:
            if k.label == "🌐" { delegate?.globeTapped(self, lastEvent); return }
            delegate?.specialTapped(k.type, key: k)
        }
    }

    // ---------------------------------------------------------------- effects
    func playEffect(_ r: CGRect) {
        guard effect != .none else { return }
        let l = CAShapeLayer()
        let c = CGPoint(x: r.midX, y: r.midY)
        switch effect {
        case .pop:
            l.path = KeyPainter.facePath(look.shape, r, radius: look.radius, letter: true).cgPath
            l.fillColor = look.accent.withAlphaComponent(0.25).cgColor
        case .glow, .circuit, .wave:
            l.path = KeyPainter.facePath(look.shape, r.insetBy(dx: -2, dy: -2), radius: look.radius, letter: true).cgPath
            l.fillColor = look.accent.withAlphaComponent(0.18).cgColor; l.strokeColor = look.accent.withAlphaComponent(0.8).cgColor; l.lineWidth = 1.5
            l.shadowColor = look.accent.cgColor; l.shadowRadius = 6; l.shadowOpacity = 0.9; l.shadowOffset = .zero
        case .sparkle, .particle, .flame, .web:
            let p = UIBezierPath()
            for k in 0..<6 { let a = CGFloat(k) / 6 * .pi * 2; p.append(UIBezierPath(ovalIn: CGRect(x: c.x + cos(a) * r.width * 0.45 - 2, y: c.y + sin(a) * r.height * 0.45 - 2, width: 4, height: 4))) }
            l.path = p.cgPath; l.fillColor = (effect == .flame ? UIColor.orange : look.accent).cgColor
        default:
            let d = max(r.width, r.height)
            l.path = UIBezierPath(ovalIn: CGRect(x: c.x - d / 2, y: c.y - d / 2, width: d, height: d)).cgPath
            l.fillColor = look.accent.withAlphaComponent(0.3).cgColor
        }
        l.frame = bounds
        layer.addSublayer(l)
        let dur = 0.22
        let fade = CABasicAnimation(keyPath: "opacity"); fade.fromValue = 1; fade.toValue = 0
        let grp = CAAnimationGroup(); grp.duration = dur
        if effect == .ripple || effect == .sparkle || effect == .particle || effect == .flame || effect == .web || effect == .pop {
            let sc = CABasicAnimation(keyPath: "transform.scale"); sc.fromValue = effect == .pop ? 1.0 : 0.3; sc.toValue = effect == .pop ? 1.12 : 1.0
            l.anchorPoint = CGPoint(x: c.x / max(bounds.width, 1), y: c.y / max(bounds.height, 1)); l.frame = bounds
            grp.animations = [fade, sc]
        } else { grp.animations = [fade] }
        l.opacity = 0
        CATransaction.begin(); CATransaction.setCompletionBlock { l.removeFromSuperlayer() }
        l.add(grp, forKey: "fx"); CATransaction.commit()
    }

    // ---------------------------------------------------------------- accessibility (VoiceOver reads Bangla key names)
    func updateAccessibility() {
        var els: [UIAccessibilityElement] = []
        for (ri, row) in rows.enumerated() where ri < frames.count {
            for (ki, k) in row.enumerated() where ki < frames[ri].count {
                let e = UIAccessibilityElement(accessibilityContainer: self)
                e.accessibilityFrameInContainerSpace = frames[ri][ki]
                e.accessibilityTraits = .keyboardKey
                switch k.type {
                case .shift: e.accessibilityLabel = "শিফট"
                case .delete: e.accessibilityLabel = "মুছুন"
                case .enter: e.accessibilityLabel = "এন্টার"
                case .space: e.accessibilityLabel = "স্পেস"
                case .lang: e.accessibilityLabel = "লেআউট বদলান"
                default: e.accessibilityLabel = label(k)
                }
                els.append(e)
            }
        }
        accessibilityElements = els
    }
}

/// The letter balloon above a pressed key.
final class PreviewBalloon: UIView {
    let lbl = UILabel()
    override init(frame: CGRect) { super.init(frame: frame); addSubview(lbl); lbl.textAlignment = .center; isUserInteractionEnabled = false; layer.cornerRadius = 10 }
    required init?(coder: NSCoder) { fatalError() }
    func show(_ s: String, over r: CGRect, look: Look, in v: UIView) {
        lbl.text = s; lbl.font = Fonts.label(s, 30); lbl.textColor = look.text
        backgroundColor = UIColor(argb: look.theme.key | 0xFF000000)
        layer.shadowColor = UIColor.black.cgColor; layer.shadowOpacity = look.dark ? 0.5 : 0.22; layer.shadowRadius = 6; layer.shadowOffset = CGSize(width: 0, height: 2)
        let w = max(r.width * 1.25, 44), h = r.height * 1.3 + 6
        var f = CGRect(x: r.midX - w / 2, y: r.minY - h - 2, width: w, height: h)
        f.origin.x = max(2, min(v.bounds.width - w - 2, f.origin.x))
        if f.minY < -h * 0.4 { f.origin.y = r.minY - h * 0.6 }
        frame = f; lbl.frame = bounds.insetBy(dx: 2, dy: 2); isHidden = false
        v.bringSubviewToFront(self)
    }
}

/// Long-press alternates: slide to pick, lift to type.
final class AltPopup: UIView {
    let alts: [String]; let look: Look
    var labels: [UILabel] = []
    var selected: String? { sel >= 0 && sel < alts.count ? alts[sel] : nil }
    var sel = 0 { didSet { restyle() } }
    init(alts: [String], look: Look) {
        self.alts = alts; self.look = look
        super.init(frame: .zero)
        backgroundColor = UIColor(argb: look.theme.key | 0xFF000000)
        layer.cornerRadius = 10; layer.shadowColor = UIColor.black.cgColor; layer.shadowOpacity = 0.3; layer.shadowRadius = 8
        for a in alts { let l = UILabel(); l.text = a; l.font = Fonts.label(a, 24); l.textAlignment = .center; l.layer.cornerRadius = 8; l.clipsToBounds = true; addSubview(l); labels.append(l) }
        restyle()
    }
    required init?(coder: NSCoder) { fatalError() }
    func place(over r: CGRect, in v: UIView) {
        let cw: CGFloat = 40, ch: CGFloat = 48
        let perRow = max(1, min(alts.count, Int((v.bounds.width - 8) / cw)))
        let rowsN = (alts.count + perRow - 1) / perRow
        let w = CGFloat(perRow) * cw + 8, h = CGFloat(rowsN) * ch + 8
        var x = r.midX - cw / 2 - 4; x = max(2, min(v.bounds.width - w - 2, x))
        let y = max(-h + r.height, r.minY - h - 2)
        frame = CGRect(x: x, y: y, width: w, height: h)
        for (i, l) in labels.enumerated() { l.frame = CGRect(x: 4 + CGFloat(i % perRow) * cw, y: 4 + CGFloat(i / perRow) * ch, width: cw, height: ch) }
    }
    func select(at p: CGPoint) {
        var best = sel; var bd = CGFloat.greatestFiniteMagnitude
        for (i, l) in labels.enumerated() { let dx = l.frame.midX - p.x, dy = l.frame.midY - p.y; let d = dx * dx + dy * dy; if d < bd { bd = d; best = i } }
        if best != sel { sel = best; Haptics.tap() }
    }
    func restyle() { for (i, l) in labels.enumerated() { l.backgroundColor = i == sel ? look.accent : .clear; l.textColor = i == sel ? look.accentText : look.text } }
}

enum Haptics {
    static var on = true
    static let gen = UIImpactFeedbackGenerator(style: .light)
    static func tap() { if on { gen.impactOccurred(intensity: 0.6) } }
}
