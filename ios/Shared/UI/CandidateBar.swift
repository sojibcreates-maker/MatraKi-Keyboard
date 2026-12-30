import UIKit
import MatraKiCore

protocol CandidateBarDelegate: AnyObject {
    func chipTapped(_ i: Int)
    func toolTapped(_ id: String)
    func toolLongPressed(_ id: String)
}

/// The strip above the keys: suggestions while typing (the auto pick in the accent colour), otherwise the user's
/// toolbar (up to 6 tools, Settings › টুলবার) and ▦ for all tools.
final class CandidateBar: UIView {
    weak var delegate: CandidateBarDelegate?
    var look: Look { didSet { apply() } }
    private let scroll = UIScrollView()
    private let stack = UIStackView()
    private let tools = UIStackView()
    static let height: CGFloat = 44

    init(look: Look) {
        self.look = look
        super.init(frame: .zero)
        scroll.showsHorizontalScrollIndicator = false
        scroll.alwaysBounceHorizontal = true
        stack.axis = .horizontal; stack.spacing = 2; stack.alignment = .fill
        scroll.addSubview(stack); addSubview(scroll)
        tools.axis = .horizontal; tools.distribution = .fillEqually; tools.alignment = .fill
        addSubview(tools)
        apply()
    }
    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        scroll.frame = bounds; tools.frame = bounds.insetBy(dx: 6, dy: 2)
        let w = stack.systemLayoutSizeFitting(CGSize(width: 10_000, height: bounds.height)).width
        stack.frame = CGRect(x: 4, y: 3, width: max(w, 1), height: bounds.height - 6)
        scroll.contentSize = CGSize(width: w + 8, height: bounds.height)
    }

    func apply() { backgroundColor = look.strip }

    func show(suggestions: [Sugg], defaultIndex: Int) {
        tools.isHidden = true; scroll.isHidden = false
        stack.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for (i, s) in suggestions.enumerated() {
            let b = UIButton(type: .system)
            b.tag = i
            b.setTitle(s.text, for: .normal)
            b.titleLabel?.font = Fonts.label(s.text, 18)
            let isDef = i == defaultIndex
            b.setTitleColor(isDef ? look.accent : look.text, for: .normal)
            b.contentEdgeInsets = UIEdgeInsets(top: 0, left: 12, bottom: 0, right: 12)
            b.layer.cornerRadius = 10
            switch s.kind {
            case .info, .calc, .domain, .otp, .secret: b.backgroundColor = look.accent.withAlphaComponent(look.dark ? 0.22 : 0.12)
            default: b.backgroundColor = isDef ? look.key.withAlphaComponent(0.55) : .clear
            }
            b.addTarget(self, action: #selector(tap(_:)), for: .touchUpInside)
            b.accessibilityLabel = s.text
            stack.addArrangedSubview(b)
            if i < suggestions.count - 1 {
                let sep = UIView(); sep.backgroundColor = look.hint.withAlphaComponent(0.25)
                sep.widthAnchor.constraint(equalToConstant: 1).isActive = true
                stack.addArrangedSubview(sep)
            }
        }
        scroll.contentOffset = .zero
        setNeedsLayout()
    }

    func show(tools ids: [String]) {
        scroll.isHidden = true; tools.isHidden = false
        tools.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for id in ids + ["all"] {
            let b = UIButton(type: .system)
            let icon = id == "all" ? "square.grid.2x2" : (ToolbarTools.tool(id)?.icon ?? "questionmark")
            b.setImage(UIImage(systemName: icon, withConfiguration: UIImage.SymbolConfiguration(pointSize: 18, weight: .regular)), for: .normal)
            b.tintColor = look.text
            b.accessibilityLabel = ToolbarTools.tool(id)?.bn ?? "সব টুল"
            b.accessibilityIdentifier = id
            b.addTarget(self, action: #selector(toolTap(_:)), for: .touchUpInside)
            b.addGestureRecognizer(UILongPressGestureRecognizer(target: self, action: #selector(toolLong(_:))))
            tools.addArrangedSubview(b)
        }
    }

    @objc func tap(_ b: UIButton) { delegate?.chipTapped(b.tag) }
    @objc func toolTap(_ b: UIButton) { delegate?.toolTapped(b.accessibilityIdentifier ?? "") }
    @objc func toolLong(_ g: UILongPressGestureRecognizer) { if g.state == .began, let id = g.view?.accessibilityIdentifier { delegate?.toolLongPressed(id) } }
}
