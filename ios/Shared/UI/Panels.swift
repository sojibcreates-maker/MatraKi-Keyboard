import UIKit
import MatraKiCore

/// Base for the panels that take the place of the keys (emoji, clipboard, my details, layouts, all tools, cursor).
class PanelView: UIView {
    let look: Look
    let header = UIView()
    let titleLabel = UILabel()
    let close = UIButton(type: .system)
    let body = UIView()
    var onClose: (() -> Void)?
    init(title: String, look: Look) {
        self.look = look
        super.init(frame: .zero)
        backgroundColor = look.panel
        titleLabel.text = title; titleLabel.font = Fonts.bn(16); titleLabel.textColor = look.panelInk
        close.setImage(UIImage(systemName: "keyboard.chevron.compact.down"), for: .normal); close.tintColor = look.panelInk
        close.accessibilityLabel = "কীবোর্ডে ফিরুন"
        close.addTarget(self, action: #selector(doClose), for: .touchUpInside)
        header.addSubview(titleLabel); header.addSubview(close)
        addSubview(header); addSubview(body)
    }
    required init?(coder: NSCoder) { fatalError() }
    @objc func doClose() { onClose?() }
    override func layoutSubviews() {
        super.layoutSubviews()
        header.frame = CGRect(x: 0, y: 0, width: bounds.width, height: 40)
        titleLabel.frame = CGRect(x: 14, y: 0, width: bounds.width - 70, height: 40)
        close.frame = CGRect(x: bounds.width - 50, y: 0, width: 44, height: 40)
        body.frame = CGRect(x: 0, y: 40, width: bounds.width, height: bounds.height - 40)
        layoutBody()
    }
    func layoutBody() {}
    func makeButton(_ t: String, filled: Bool = false) -> UIButton {
        let b = UIButton(type: .system)
        b.setTitle(t, for: .normal); b.titleLabel?.font = Fonts.label(t, 15)
        b.setTitleColor(filled ? look.accentText : look.panelInk, for: .normal)
        b.backgroundColor = filled ? look.accent : look.card
        b.layer.cornerRadius = 10; b.contentEdgeInsets = UIEdgeInsets(top: 6, left: 12, bottom: 6, right: 12)
        return b
    }
}

// =================================================================== emoji
final class EmojiPanel: PanelView, UICollectionViewDataSource, UICollectionViewDelegate {
    var onPick: ((String) -> Void)?
    var onDelete: (() -> Void)?
    private var cv: UICollectionView!
    private let tabs = UIStackView()
    private var groups: [(String, String, [String])] = []
    private var current = 0

    init(look: Look, recent: [String]) {
        super.init(title: "ইমোজি", look: look)
        let e = Store.emoji
        groups = [("সাম্প্রতিক", "clock", recent.isEmpty ? ["❤️", "😂", "🥰", "😍", "😊", "👍", "🙏", "🤲", "😭", "🤣", "🥺", "🔥"] : recent)] +
            e.groups.map { ($0.bn, $0.icon, $0.emoji) }
        let lay = UICollectionViewFlowLayout(); lay.itemSize = CGSize(width: 42, height: 42); lay.minimumInteritemSpacing = 2; lay.minimumLineSpacing = 2
        cv = UICollectionView(frame: .zero, collectionViewLayout: lay)
        cv.backgroundColor = .clear; cv.dataSource = self; cv.delegate = self
        cv.register(EmojiCell.self, forCellWithReuseIdentifier: "e")
        body.addSubview(cv)
        tabs.axis = .horizontal; tabs.distribution = .fillEqually
        for (i, g) in groups.enumerated() {
            let b = UIButton(type: .system); b.tag = i
            if g.1.unicodeScalars.first!.value > 0x2000 { b.setTitle(g.1, for: .normal) } else { b.setImage(UIImage(systemName: g.1), for: .normal) }
            b.tintColor = look.panelInk; b.accessibilityLabel = g.0
            b.addTarget(self, action: #selector(tab(_:)), for: .touchUpInside)
            tabs.addArrangedSubview(b)
        }
        let del = UIButton(type: .system); del.setImage(UIImage(systemName: "delete.left"), for: .normal); del.tintColor = look.panelInk
        del.accessibilityLabel = "মুছুন"; del.addTarget(self, action: #selector(delTap), for: .touchUpInside)
        tabs.addArrangedSubview(del)
        body.addSubview(tabs)
    }
    required init?(coder: NSCoder) { fatalError() }
    override func layoutBody() {
        tabs.frame = CGRect(x: 0, y: body.bounds.height - 40, width: body.bounds.width, height: 40)
        cv.frame = CGRect(x: 4, y: 0, width: body.bounds.width - 8, height: body.bounds.height - 42)
    }
    @objc func tab(_ b: UIButton) { current = b.tag; titleLabel.text = "ইমোজি · " + groups[current].0; cv.reloadData(); cv.setContentOffset(.zero, animated: false) }
    @objc func delTap() { onDelete?() }
    func collectionView(_ c: UICollectionView, numberOfItemsInSection s: Int) -> Int { groups[current].2.count }
    func collectionView(_ c: UICollectionView, cellForItemAt i: IndexPath) -> UICollectionViewCell {
        let cell = c.dequeueReusableCell(withReuseIdentifier: "e", for: i) as! EmojiCell
        cell.lbl.text = groups[current].2[i.item]; return cell
    }
    func collectionView(_ c: UICollectionView, didSelectItemAt i: IndexPath) { onPick?(groups[current].2[i.item]) }
}
final class EmojiCell: UICollectionViewCell {
    let lbl = UILabel()
    override init(frame: CGRect) { super.init(frame: frame); lbl.font = .systemFont(ofSize: 30); lbl.textAlignment = .center; contentView.addSubview(lbl) }
    required init?(coder: NSCoder) { fatalError() }
    override func layoutSubviews() { super.layoutSubviews(); lbl.frame = contentView.bounds }
}

// =================================================================== list panel (clipboard, my details, layouts, tools)
final class ListPanel: PanelView, UITableViewDataSource, UITableViewDelegate {
    struct Row { var title: String; var subtitle: String? = nil; var icon: String? = nil; var pinned = false; var checked = false; var action: () -> Void; var trailing: (() -> Void)? = nil; var trailingIcon: String? = nil }
    var rows: [Row] = [] { didSet { table.reloadData(); empty.isHidden = !rows.isEmpty } }
    let table = UITableView(frame: .zero, style: .plain)
    let empty = UILabel()
    let footer = UIStackView()
    init(title: String, look: Look, emptyText: String) {
        super.init(title: title, look: look)
        table.backgroundColor = .clear; table.dataSource = self; table.delegate = self; table.separatorColor = look.panelMuted.withAlphaComponent(0.25)
        table.rowHeight = UITableView.automaticDimension; table.estimatedRowHeight = 52
        body.addSubview(table)
        empty.text = emptyText; empty.numberOfLines = 0; empty.textAlignment = .center; empty.font = Fonts.bn(15); empty.textColor = look.panelMuted
        body.addSubview(empty)
        footer.axis = .horizontal; footer.spacing = 8; footer.distribution = .fillEqually
        body.addSubview(footer)
    }
    required init?(coder: NSCoder) { fatalError() }
    override func layoutBody() {
        let fh: CGFloat = footer.arrangedSubviews.isEmpty ? 0 : 44
        table.frame = CGRect(x: 0, y: 0, width: body.bounds.width, height: body.bounds.height - fh)
        footer.frame = CGRect(x: 10, y: body.bounds.height - fh + 4, width: body.bounds.width - 20, height: max(fh - 8, 0))
        empty.frame = table.frame.insetBy(dx: 24, dy: 10)
    }
    func numberOfSections(in t: UITableView) -> Int { 1 }
    func tableView(_ t: UITableView, numberOfRowsInSection s: Int) -> Int { rows.count }
    func tableView(_ t: UITableView, cellForRowAt i: IndexPath) -> UITableViewCell {
        let r = rows[i.row]
        let c = UITableViewCell(style: .subtitle, reuseIdentifier: nil)
        c.backgroundColor = .clear
        c.textLabel?.text = r.title; c.textLabel?.font = Fonts.label(r.title, 16); c.textLabel?.textColor = look.panelInk; c.textLabel?.numberOfLines = 2
        c.detailTextLabel?.text = r.subtitle; c.detailTextLabel?.font = Fonts.label(r.subtitle ?? "", 12); c.detailTextLabel?.textColor = look.panelMuted
        if let ic = r.icon { c.imageView?.image = UIImage(systemName: ic); c.imageView?.tintColor = r.pinned ? look.accent : look.panelMuted }
        if r.checked { c.accessoryType = .checkmark; c.tintColor = look.accent }
        if let tr = r.trailingIcon {
            let b = UIButton(type: .system); b.setImage(UIImage(systemName: tr), for: .normal); b.tintColor = look.panelMuted; b.frame = CGRect(x: 0, y: 0, width: 40, height: 40)
            b.tag = i.row; b.addTarget(self, action: #selector(trailingTap(_:)), for: .touchUpInside); c.accessoryView = b
        }
        let sel = UIView(); sel.backgroundColor = look.accent.withAlphaComponent(0.15); c.selectedBackgroundView = sel
        return c
    }
    @objc func trailingTap(_ b: UIButton) { if b.tag < rows.count { rows[b.tag].trailing?() } }
    func tableView(_ t: UITableView, didSelectRowAt i: IndexPath) { t.deselectRow(at: i, animated: true); rows[i.row].action() }
}

// =================================================================== query bar (find & replace, secret message)
/// A small panel above the keys whose fields are typed with MatraKi's own keys (iOS keyboards cannot show a
/// second system text field), like Android's bar-driven BarQ.
final class QueryBar: UIView {
    let look: Look
    var fields: [(String, String)] = [] { didSet { render() } }   // (placeholder, value)
    var focus = 0 { didSet { render() } }
    var secure: Set<Int> = []
    var buttons: [(String, Bool, () -> Void)] = [] { didSet { renderButtons() } }
    var status = "" { didSet { statusLabel.text = status } }
    var onClose: (() -> Void)?
    private var fieldViews: [UILabel] = []
    private let btnStack = UIStackView()
    private let statusLabel = UILabel()
    private let close = UIButton(type: .system)
    static let height: CGFloat = 96

    init(look: Look) {
        self.look = look
        super.init(frame: .zero)
        backgroundColor = look.panel
        btnStack.axis = .horizontal; btnStack.spacing = 6; btnStack.distribution = .fillProportionally
        addSubview(btnStack)
        statusLabel.font = Fonts.bn(12); statusLabel.textColor = look.panelMuted; addSubview(statusLabel)
        close.setImage(UIImage(systemName: "xmark.circle.fill"), for: .normal); close.tintColor = look.panelMuted
        close.addTarget(self, action: #selector(doClose), for: .touchUpInside); addSubview(close)
    }
    required init?(coder: NSCoder) { fatalError() }
    @objc func doClose() { onClose?() }

    func render() {
        while fieldViews.count < fields.count {
            let l = UILabel(); l.layer.cornerRadius = 8; l.clipsToBounds = true; l.isUserInteractionEnabled = true
            l.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(fieldTap(_:)))); addSubview(l); fieldViews.append(l)
        }
        for (i, l) in fieldViews.enumerated() {
            l.isHidden = i >= fields.count; guard i < fields.count else { continue }
            l.tag = i
            let (ph, v) = fields[i]
            let shown = secure.contains(i) ? String(repeating: "•", count: v.count) : v
            l.text = v.isEmpty ? "  " + ph : "  " + shown + (i == focus ? "▏" : "")
            l.font = Fonts.label(v.isEmpty ? ph : v, 15)
            l.textColor = v.isEmpty ? look.panelMuted : look.panelInk
            l.backgroundColor = look.card
            l.layer.borderWidth = i == focus ? 1.5 : 0; l.layer.borderColor = look.accent.cgColor
        }
        setNeedsLayout()
    }
    func renderButtons() {
        btnStack.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for (i, b) in buttons.enumerated() {
            let v = UIButton(type: .system); v.tag = i
            v.setTitle(b.0, for: .normal); v.titleLabel?.font = Fonts.label(b.0, 14)
            v.setTitleColor(b.1 ? look.accentText : look.panelInk, for: .normal); v.backgroundColor = b.1 ? look.accent : look.card
            v.layer.cornerRadius = 9; v.contentEdgeInsets = UIEdgeInsets(top: 4, left: 10, bottom: 4, right: 10)
            v.addTarget(self, action: #selector(btn(_:)), for: .touchUpInside)
            btnStack.addArrangedSubview(v)
        }
    }
    @objc func btn(_ b: UIButton) { buttons[b.tag].2() }
    @objc func fieldTap(_ g: UITapGestureRecognizer) { focus = g.view?.tag ?? 0 }
    override func layoutSubviews() {
        super.layoutSubviews()
        let n = max(fields.count, 1)
        let w = (bounds.width - 16 - 36 - CGFloat(n - 1) * 6) / CGFloat(n)
        for (i, l) in fieldViews.enumerated() where i < fields.count { l.frame = CGRect(x: 8 + CGFloat(i) * (w + 6), y: 6, width: w, height: 36) }
        close.frame = CGRect(x: bounds.width - 40, y: 6, width: 36, height: 36)
        btnStack.frame = CGRect(x: 8, y: 50, width: min(bounds.width - 16, CGFloat(buttons.count) * 120), height: 34)
        statusLabel.frame = CGRect(x: btnStack.frame.maxX + 8, y: 50, width: max(bounds.width - btnStack.frame.maxX - 16, 0), height: 34)
    }
    // typing into the focused field
    func type(_ s: String) { guard focus < fields.count else { return }; fields[focus].1 += s }
    func backspace() { guard focus < fields.count, !fields[focus].1.isEmpty else { return }; fields[focus].1.removeLast() }
    func value(_ i: Int) -> String { i < fields.count ? fields[i].1 : "" }
}
