import UIKit
import MatraKiCore

/// What the keyboard needs from where it runs: the real extension (UIInputViewController) or the container
/// app's preview host (screenshots, the in-app test keyboard).
protocol KeyboardHost: AnyObject {
    var target: TextTarget & UndoEditor { get }
    var needsGlobe: Bool { get }
    var hasFullAccess: Bool { get }
    var fieldInfo: (keyboardType: Int, contentType: String?, secure: Bool, autocorrectOff: Bool, returnTitle: String?) { get }
    func nextKeyboard(from view: UIView, with event: UIEvent?)
    func adjustCursor(_ by: Int)
    func textAfterCursor() -> String
    func open(_ url: URL)
    func clickSound()
    func pasteboardString() -> String?
    func setPasteboard(_ s: String)
}

/// The keyboard: Typer (engine) + bar + keys + panels. Shared by the extension and the app's preview host.
final class KeyboardController: NSObject, KeysViewDelegate, CandidateBarDelegate {
    unowned let host: KeyboardHost
    let root = UIView()
    let settings = Store.settings
    private(set) var typer: Typer
    private(set) var look: Look
    let bar: CandidateBar
    let keys: KeysView
    private var panel: PanelView?
    private var query: QueryBar?
    private var queryKind = ""
    private var queryRaw: [String] = []
    enum Layer { case alpha, sym, sym2 }
    private var layer = Layer.alpha
    var systemDark = false
    var onHeightChange: ((CGFloat) -> Void)?
    private var clips: [ClipItem] = []
    private var lastChangeCount = -1
    private var pickedClips: [String] = []

    init(host: KeyboardHost, systemDark: Bool) {
        self.host = host
        self.systemDark = systemDark
        Fonts.register()
        let st = Store.settings
        let learnDir = Store.dir(writable: host.hasFullAccess)
        let (bn, en, mem) = Store.dicts(learnDir: learnDir)
        typer = Typer(mode: st.mode, bn: bn, en: en, memory: mem)
        let lk = KeyboardController.makeLook(st, systemDark: systemDark)
        look = lk
        bar = CandidateBar(look: lk)
        keys = KeysView(look: lk)
        super.init()
        typer.target = host.target
        bar.delegate = self; keys.delegate = self
        root.addSubview(bar); root.addSubview(keys)
        typer.onChange = { [weak self] in self?.refreshBar() }
        reloadSettings()
    }

    static func makeLook(_ st: Settings, systemDark: Bool) -> Look {
        let t = st.resolvedTheme(systemDark: systemDark)
        var photo: UIImage? = nil
        if let p = t.photo { photo = UIImage(contentsOfFile: Store.dir(writable: false).appendingPathComponent(p).path) }
        return Look(theme: t, shape: st.effectiveShape, radius: st.keyRadius, borders: st.keyBorders, photo: photo)
    }

    // ================================================================ settings & layout
    func reloadSettings() {
        let st = settings
        look = KeyboardController.makeLook(st, systemDark: systemDark)
        bar.look = look; keys.look = look
        keys.showHints = st.showHints; keys.popupPreview = st.popup; keys.spaceCursor = st.spaceCursor
        keys.effect = st.keyEffect; Haptics.on = st.vibrate && host.hasFullAccess
        var c = TyperConfig()
        c.banglaDigits = st.banglaDigits; c.phoneticDict = st.phoneticDict; c.autoCorrect = st.autoCorrect; c.autoCap = st.autoCap
        c.doubleSpace = st.doubleSpace; c.nextWord = st.nextWord; c.mixEnglish = st.mixEnglish; c.spellFix = st.spellFix
        c.smartTools = st.smartTools; c.emojiSuggest = st.emojiSuggest; c.infoChips = st.infoChips; c.suggestions = st.suggestions
        let f = host.fieldInfo
        let field = InfoMatch.field(keyboardType: f.keyboardType, contentType: f.contentType, secure: f.secure, privateOn: st.incognito)
        c.field = field
        c.privateOn = st.incognito || field == .blocked
        c.autoPick = !f.autocorrectOff
        typer.config = c
        if typer.mode != st.mode { typer.mode = st.mode }
        typer.info = field == .blocked ? [] : InfoStore.load()
        typer.userSnippets = st.snippets
        applyLayout()
        refreshBar()
        root.backgroundColor = .clear
    }

    var keysHeight: CGFloat {
        let rowsN = CGFloat(keys.rows.count)
        return (rowsN * 50 + KeysView.padTop + KeysView.padBottom) * CGFloat(settings.heightPct) / 100
    }
    var totalHeight: CGFloat { CandidateBar.height + (query != nil ? QueryBar.height : 0) + max(keysHeight, 220) }

    func layout(in b: CGRect) {
        root.frame = b
        var y: CGFloat = 0
        bar.frame = CGRect(x: 0, y: y, width: b.width, height: CandidateBar.height); y += CandidateBar.height
        if let q = query { q.frame = CGRect(x: 0, y: y, width: b.width, height: QueryBar.height); y += QueryBar.height }
        let rest = CGRect(x: 0, y: y, width: b.width, height: b.height - y)
        keys.frame = rest
        panel?.frame = CGRect(x: 0, y: CandidateBar.height, width: b.width, height: b.height - CandidateBar.height)
    }

    func applyLayout() {
        let st = settings
        var rows: [[Key]]
        switch layer {
        case .sym: rows = Layouts.symbols(typer.mode)
        case .sym2: rows = Layouts.symbols2(typer.mode)
        case .alpha:
            rows = Layouts.rows(typer.mode)
            if st.numberRow { rows.insert(Layouts.numberRow(typer.mode.isBangla && st.banglaDigits), at: 0) }
        }
        // iOS: the 🌐 key to the next system keyboard takes the place of «,» when iOS asks for it
        if host.needsGlobe, var last = rows.last, let i = last.firstIndex(where: { $0.label == "," && $0.type == .char }) {
            last[i] = Key("🌐", .lang, weight: 1); rows[rows.count - 1] = last
        }
        keys.globeKey = host.needsGlobe
        keys.rows = rows
        keys.spaceTitle = layer == .alpha ? (typer.mode == .english ? "English" : "বাংলা · " + typer.mode.short) : ""
        let ret = host.fieldInfo.returnTitle
        keys.enterTitle = ret; keys.enterIsAccent = ret != nil
        updateShift()
        onHeightChange?(totalHeight)
        keys.setNeedsDisplay()
    }

    func updateShift() {
        if typer.mode == .english && layer == .alpha && keys.shift != 2 { keys.shift = typer.wantsCaps ? 1 : (keys.shift == 1 && typer.composing ? 0 : keys.shift) }
    }

    // ================================================================ lifecycle hooks from the host
    func willAppear() {
        reloadSettings()
        if let v = VoiceHandoff.take(), !v.isEmpty { typer.insert(v) }
        captureClipboard()
    }
    func textDidChange() { typer.cursorMoved(); reloadSettingsLight() }
    private func reloadSettingsLight() { let ret = host.fieldInfo.returnTitle; if keys.enterTitle != ret { keys.enterTitle = ret; keys.enterIsAccent = ret != nil; keys.setNeedsDisplay() } }
    func saveLearning() { typer.bn?.save(); typer.en?.save(); typer.memory?.save() }

    // ================================================================ bar
    func refreshBar() {
        if query != nil { return }
        let s = typer.suggestions
        if s.isEmpty || !settings.suggestions && !typer.composing { bar.show(tools: settings.toolbar) }
        else { bar.show(suggestions: s, defaultIndex: typer.defaultIndex) }
        updateShift()
    }
    func chipTapped(_ i: Int) {
        let s = typer.suggestions
        if i < s.count, s[i].kind == .otp { settings.d.set(s[i].insert, forKey: "otp_used") }
        typer.pick(i); host.clickSound()
    }

    // ================================================================ keys
    func keyTapped(_ key: Key, text: String) {
        host.clickSound()
        if let q = query { queryType(text, q); return }
        var t = text
        if typer.mode == .english && keys.shift > 0 && layer == .alpha && t.count == 1 { t = t.uppercased() }
        typer.key(t)
        if keys.shift == 1 { keys.shift = 0 }
        if layer != .alpha && (t == " " || t == "'") { layer = .alpha; applyLayout() }
    }

    func specialTapped(_ type: KType, key: Key) {
        host.clickSound()
        switch type {
        case .delete: if let q = query { q.backspace(); syncQueryRaw(q, delete: true) } else { typer.backspace() }
        case .space: if let q = query { queryType(" ", q) } else { typer.space() }
        case .enter: if query != nil { runQueryDefault() } else { typer.enter() }
        case .shift: break
        case .symbols: layer = .sym; applyLayout()
        case .symbols2: layer = .sym2; applyLayout()
        case .alpha: layer = .alpha; applyLayout()
        case .emoji: openEmoji()
        case .lang:
            let next = LangCycle.next(settings.modes, typer.mode)
            typer.commitComposing(useDefault: true)
            settings.mode = next; typer.mode = next; layer = .alpha; applyLayout(); refreshBar()
        default: break
        }
    }
    func deleteRepeat() { if let q = query { q.backspace(); syncQueryRaw(q, delete: true) } else { typer.backspace() } }
    func moveCursor(_ by: Int) { typer.commitComposing(useDefault: false); host.adjustCursor(by); typer.cursorMoved() }
    func langLongPress() { openLayouts() }
    func globeTapped(_ view: UIView, _ event: UIEvent?) { typer.commitComposing(useDefault: true); host.nextKeyboard(from: view, with: event) }

    // ================================================================ tools
    func toolLongPressed(_ id: String) { if id == "undo" { _ = typer.undo.redo(host.target) } }
    func toolTapped(_ id: String) {
        host.clickSound()
        switch id {
        case "emoji": openEmoji()
        case "clip": openClipboard()
        case "mic": typer.commitComposing(useDefault: true); host.open(URL(string: "matraki://voice")!)
        case "settings": host.open(URL(string: "matraki://settings")!)
        case "theme": host.open(URL(string: "matraki://themes")!)
        case "layouts": openLayouts()
        case "qr":
            typer.commitComposing(useDefault: true)
            let t = host.target.selected.isEmpty ? lastLine() : host.target.selected
            var c = URLComponents(string: "matraki://qr")!; c.queryItems = [URLQueryItem(name: "text", value: t)]
            host.open(c.url!)
        case "find": openQuery("find")
        case "secret": openQuery("secret")
        case "incognito":
            settings.incognito.toggle(); reloadSettings()
            flash(settings.incognito ? "প্রাইভেট চালু: কিছু শেখা বা সংরক্ষণ হবে না" : "প্রাইভেট বন্ধ")
        case "cursor": openCursor()
        case "calc": typer.commitComposing(useDefault: true); typer.key("=")
        case "convert": convertSelection { [weak self] in self?.typer.banglishToBangla($0) ?? $0 }
        case "bijoy": convertSelection { Bijoy.looksBijoy($0) ? Bijoy.toUnicode($0) : Bijoy.toBijoy($0) }
        case "myinfo": openMyInfo()
        case "undo": if !typer.undo.undo(host.target) { flash("আনডু করার মতো কিছু নেই") }
        case "redo": if !typer.undo.redo(host.target) { flash("রিডু করার মতো কিছু নেই") }
        case "all": openAllTools()
        default: break
        }
    }

    func lastLine() -> String { host.target.contextBefore.components(separatedBy: "\n").last ?? "" }

    /// Converts the selected text (iOS 16+) or the text before the cursor in this line.
    func convertSelection(_ f: (String) -> String) {
        typer.commitComposing(useDefault: true)
        let sel = host.target.selected
        if !sel.isEmpty { host.target.insertText(f(sel)); return }
        let line = lastLine()
        if line.isEmpty { flash("লেখা বেছে নিন বা আগে কিছু লিখুন"); return }
        host.target.replaceBefore(line.count, f(line))
    }

    func flash(_ s: String) {
        bar.show(suggestions: [Sugg(s, kind: .secret)], defaultIndex: -1)
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in self?.refreshBar() }
    }

    // ================================================================ panels
    func showPanel(_ p: PanelView) {
        closeQuery()
        panel?.removeFromSuperview()
        p.onClose = { [weak self] in self?.closePanel() }
        panel = p; root.addSubview(p)
        layout(in: root.bounds)
        typer.commitComposing(useDefault: true)
    }
    func closePanel() { panel?.removeFromSuperview(); panel = nil; layout(in: root.bounds); refreshBar() }

    func openEmoji() {
        let p = EmojiPanel(look: look, recent: settings.recentEmoji)
        p.onPick = { [weak self] e in
            guard let self = self else { return }
            self.typer.insert(e); self.settings.recentEmoji = [e] + self.settings.recentEmoji.filter { $0 != e }
        }
        p.onDelete = { [weak self] in self?.typer.backspace() }
        showPanel(p)
    }

    func openLayouts() {
        let p = ListPanel(title: "লেআউট", look: look, emptyText: "")
        p.rows = Mode.allCases.map { m in
            ListPanel.Row(title: m.title, subtitle: m.subtitle, icon: "keyboard", checked: m == typer.mode, action: { [weak self] in
                guard let self = self else { return }
                self.settings.mode = m; self.typer.mode = m; self.layer = .alpha; self.closePanel(); self.applyLayout()
            })
        }
        showPanel(p)
    }

    func openAllTools() {
        let p = ListPanel(title: "সব টুল", look: look, emptyText: "")
        p.rows = ToolbarTools.all.map { t in ListPanel.Row(title: t.bn, subtitle: t.en, icon: t.icon, action: { [weak self] in self?.closePanel(); self?.toolTapped(t.id) }) }
        showPanel(p)
    }

    func openMyInfo() {
        let info = InfoStore.load()
        let p = ListPanel(title: "আমার তথ্য", look: look, emptyText: "কিছু সাজানো নেই। মাত্রা-কী অ্যাপ › আমার তথ্য-এ নাম, ফোন, ইমেইল, ঠিকানা যোগ করুন।")
        if typer.config.field == .blocked { p.empty.text = "এই ঘরে (পাসওয়ার্ড / প্রাইভেট) আমার তথ্য দেখানো হয় না।"; p.rows = []; showPanel(p); return }
        var rows = info.map { e in ListPanel.Row(title: e.value, subtitle: (e.label.isEmpty ? e.type.bn : e.label + " · " + e.type.bn), icon: icon(e.type), action: { [weak self] in
            guard let self = self else { return }; self.typer.insert(InfoMatch.insertText(e, self.typer.config.field)); self.closePanel() }) }
        rows.append(ListPanel.Row(title: SmartTools.banglaDate(), subtitle: "আজকের তারিখ", icon: "calendar", action: { [weak self] in self?.typer.insert(SmartTools.banglaDate()); self?.closePanel() }))
        rows.append(ListPanel.Row(title: SmartTools.bongabdo(), subtitle: "বঙ্গাব্দ", icon: "calendar", action: { [weak self] in self?.typer.insert(SmartTools.bongabdo()); self?.closePanel() }))
        rows.append(ListPanel.Row(title: "সাজান…", subtitle: "অ্যাপে আমার তথ্য খুলুন", icon: "pencil", action: { [weak self] in self?.host.open(URL(string: "matraki://myinfo")!) }))
        p.rows = rows
        showPanel(p)
    }
    func icon(_ t: InfoType) -> String { switch t { case .name: return "person"; case .phone: return "phone"; case .email: return "envelope"; case .addr: return "house" } }

    func openCursor() {
        let p = ListPanel(title: "কার্সর ও এডিট", look: look, emptyText: "")
        p.rows = [
            ListPanel.Row(title: "◀ এক অক্ষর বাঁয়ে", icon: "arrow.left", action: { [weak self] in self?.moveCursor(-1) }),
            ListPanel.Row(title: "এক অক্ষর ডানে ▶", icon: "arrow.right", action: { [weak self] in self?.moveCursor(1) }),
            ListPanel.Row(title: "আগের শব্দে", icon: "arrow.left.to.line", action: { [weak self] in
                guard let self = self else { return }; let b = self.host.target.contextBefore
                let t = b.reversed().drop(while: { $0 == " " }).prefix(while: { $0 != " " && $0 != "\n" }).count + b.reversed().prefix(while: { $0 == " " }).count
                self.moveCursor(-max(t, 1)) }),
            ListPanel.Row(title: "পরের শব্দে", icon: "arrow.right.to.line", action: { [weak self] in
                guard let self = self else { return }; let a = self.host.textAfterCursor()
                let t = a.drop(while: { $0 == " " }).prefix(while: { $0 != " " && $0 != "\n" }).count + a.prefix(while: { $0 == " " }).count
                self.moveCursor(max(t, 1)) }),
            ListPanel.Row(title: "কপি (বাছাই করা লেখা)", icon: "doc.on.doc", action: { [weak self] in
                guard let self = self else { return }; let s = self.host.target.selected
                if s.isEmpty { self.flash("আগে লেখা বেছে নিন") } else if self.host.hasFullAccess { self.host.setPasteboard(s); self.flash("কপি হয়েছে") } else { self.flash("কপির জন্য «Allow Full Access» চালু করুন") } }),
            ListPanel.Row(title: "পেস্ট", icon: "doc.on.clipboard", action: { [weak self] in
                guard let self = self else { return }
                if let s = self.host.pasteboardString() { self.typer.insert(s) } else { self.flash(self.host.hasFullAccess ? "ক্লিপবোর্ড খালি" : "পেস্টের জন্য «Allow Full Access» চালু করুন") } }),
        ]
        showPanel(p)
    }

    // ---------------------------------------------------------------- clipboard
    /// Reads the system pasteboard when the keyboard opens (Full Access only) and stores new text in the history.
    func captureClipboard() {
        guard host.hasFullAccess, settings.clipHistory, !settings.incognito else { return }
        let cc = UIPasteboard.general.changeCount
        if cc == lastChangeCount { return }
        lastChangeCount = cc
        // a password manager marks secrets as concealed: never stored
        let types = UIPasteboard.general.types
        if types.contains("org.nspasteboard.ConcealedType") || types.contains("org.nspasteboard.TransientType") { return }
        guard let s = host.pasteboardString(), !s.isEmpty, s.count < 20_000 else { return }
        var l = ClipStore.load()
        if l.first?.text == s { return }
        l = ClipSafety.add(l, s, now: Date().timeIntervalSince1970)
        ClipStore.save(l)
        // one-time code chip for 2 minutes
        if settings.otpCards, ClipKind.of(s) == .code, let code = ClipKind.code(s), settings.d.string(forKey: "otp_used") != code {
            typer.extraChips = [Sugg("📋 " + code, insert: code, kind: .otp)]
            DispatchQueue.main.asyncAfter(deadline: .now() + Smart42.OTP_WINDOW) { [weak self] in self?.typer.extraChips = []; self?.typer.computeSuggestions(); self?.refreshBar() }
        }
        typer.computeSuggestions(); refreshBar()
    }

    func openClipboard() {
        let p = ListPanel(title: "ক্লিপবোর্ড", look: look, emptyText: host.hasFullAccess ? "এখনো কিছু কপি করা হয়নি। কপি করা লেখা এখানে জমা হবে (পাসওয়ার্ড, কার্ড নম্বর ও লুকানো লেখা কখনো না)।"
                                                                        : "ক্লিপবোর্ড ইতিহাসের জন্য সেটিংস › মাত্রা-কী › Allow Full Access চালু করুন।")
        pickedClips = []
        func reload() {
            clips = host.hasFullAccess ? ClipStore.load() : []
            let hide = settings.clipHideSensitive
            p.rows = clips.map { c in
                ListPanel.Row(title: ClipSafety.shown(c, hide: hide), subtitle: kindLabel(c.kind) + (c.pinned ? " · পিন করা" : ""), icon: c.pinned ? "pin.fill" : "doc.text",
                              pinned: c.pinned, checked: pickedClips.contains(c.text), action: { [weak self] in
                    guard let self = self else { return }
                    if !self.pickedClips.isEmpty { if let i = self.pickedClips.firstIndex(of: c.text) { self.pickedClips.remove(at: i) } else { self.pickedClips.append(c.text) }; reload(); return }
                    self.typer.insert(c.kind == .code ? (ClipKind.code(c.text) ?? c.text) : c.text); self.closePanel()
                }, trailing: { [weak self] in
                    guard let self = self else { return }
                    var l = self.clips; if let i = l.firstIndex(where: { $0.text == c.text }) { l[i].pinned.toggle() }; ClipStore.save(l); reload()
                }, trailingIcon: c.pinned ? "pin.slash" : "pin")
            }
        }
        reload()
        let pick = p.makeButton("কয়েকটা বাছুন"); pick.addAction(UIAction { [weak self] _ in
            guard let self = self else { return }
            if self.pickedClips.isEmpty { self.pickedClips = self.clips.first.map { [$0.text] } ?? []; reload() }
            else { self.typer.insert(ClipSafety.join(self.pickedClips)); self.pickedClips = []; self.closePanel() }
        }, for: .touchUpInside)
        let clear = p.makeButton("পিন ছাড়া মুছুন"); clear.addAction(UIAction { _ in ClipStore.save(ClipStore.load().filter { $0.pinned }); reload() }, for: .touchUpInside)
        p.footer.addArrangedSubview(pick); p.footer.addArrangedSubview(clear)
        showPanel(p)
    }
    func kindLabel(_ k: ClipKind) -> String { switch k { case .code: return "কোড"; case .link: return "লিংক"; case .phone: return "ফোন"; case .email: return "ইমেইল"; case .text: return "লেখা" } }

    // ---------------------------------------------------------------- find & replace, secret message
    func openQuery(_ kind: String) {
        closePanel()
        typer.commitComposing(useDefault: true)
        let q = QueryBar(look: look)
        q.onClose = { [weak self] in self?.closeQuery() }
        queryKind = kind
        if kind == "find" {
            q.fields = [("খুঁজুন…", ""), ("বদলে লিখুন…", "")]
            q.buttons = [("সব বদলান", true, { [weak self] in self?.replaceAll() }), ("কতগুলো?", false, { [weak self] in self?.countMatches() })]
        } else {
            q.fields = [("পাসফ্রেজ (দুজনেই জানেন)…", "")]
            q.secure = [0]
            q.buttons = [("লক করুন", true, { [weak self] in self?.sealField() }), ("খুলুন", false, { [weak self] in self?.openSecret() })]
            q.status = "AES-256 · মাত্রা-কী Android-এও খোলে"
        }
        queryRaw = Array(repeating: "", count: q.fields.count)
        query = q; root.addSubview(q)
        bar.show(suggestions: [Sugg(kind == "find" ? "খুঁজে বদলান" : "গোপন বার্তা", kind: .secret)], defaultIndex: -1)
        onHeightChange?(totalHeight)
        layout(in: root.bounds)
    }
    func closeQuery() { query?.removeFromSuperview(); query = nil; onHeightChange?(totalHeight); layout(in: root.bounds); refreshBar() }

    /// Typing into the query field: in phonetic mode each word is shown converted (ami → আমি), like the main field.
    func queryType(_ s: String, _ q: QueryBar) {
        guard q.focus < queryRaw.count else { return }
        var t = s
        if typer.mode == .english && keys.shift > 0 && t.count == 1 { t = t.uppercased(); if keys.shift == 1 { keys.shift = 0 } }
        queryRaw[q.focus] += t
        q.fields[q.focus].1 = queryValue(q.focus)
    }
    func syncQueryRaw(_ q: QueryBar, delete: Bool) {
        guard q.focus < queryRaw.count else { return }
        if delete && !queryRaw[q.focus].isEmpty { queryRaw[q.focus].removeLast() }
        q.fields[q.focus].1 = queryValue(q.focus)
    }
    func queryValue(_ i: Int) -> String {
        let raw = queryRaw[i]
        if typer.mode != .phonetic || (queryKind == "secret") { return raw }
        return Rx_words(raw)
    }
    private func Rx_words(_ raw: String) -> String {
        raw.split(separator: " ", omittingEmptySubsequences: false).map { w -> String in
            let s = String(w); if s.isEmpty || !s.unicodeScalars.contains(where: { $0.properties.isAlphabetic && $0.isASCII }) { return s }
            return Phonetic.convert(s, banglaDigits: settings.banglaDigits)
        }.joined(separator: " ")
    }
    func runQueryDefault() { if queryKind == "find" { replaceAll() } else { sealField() } }

    /// The whole field as far as iOS lets a keyboard see it (the text around the cursor).
    func fieldText() -> (before: String, after: String) { (host.target.contextBefore, host.textAfterCursor()) }
    /// Replaces the visible field text: cursor to the end, delete it all, insert the new text.
    func replaceField(_ new: String) {
        let (b, a) = fieldText()
        if !a.isEmpty { host.adjustCursor(a.count) }
        for _ in 0..<(b.count + a.count) { host.target.deleteBackward() }
        host.target.insertText(new)
    }
    func countMatches() {
        guard let q = query else { return }
        let (b, a) = fieldText()
        let n = FindReplace.count(b + a, q.value(0))
        q.status = "মিলেছে: " + Digits.bangla(String(n)) + "টি"
    }
    func replaceAll() {
        guard let q = query else { return }
        let find = q.value(0); if find.isEmpty { q.status = "কী খুঁজবেন লিখুন"; return }
        let (b, a) = fieldText()
        let (out, n) = FindReplace.replaceAll(b + a, find, q.value(1))
        if n == 0 { q.status = "কিছু মেলেনি"; return }
        typer.undo.before(.insert, host.target, now: Date().timeIntervalSince1970)
        replaceField(out)
        typer.undo.after(host.target)
        q.status = Digits.bangla(String(n)) + "টি বদলানো হয়েছে"
    }
    func sealField() {
        guard let q = query else { return }
        let (b, a) = fieldText()
        do {
            let s = try SecretBox.seal(b + a, pass: q.value(0))
            replaceField(s); q.status = "লক হয়েছে — এখন পাঠান"
        } catch let e as SecretBox.Bad { q.status = e.bn } catch { q.status = "হলো না" }
    }
    func openSecret() {
        guard let q = query else { return }
        let (b, a) = fieldText()
        let src = SecretBox.find(b + a) ?? host.pasteboardString().flatMap { SecretBox.find($0) }
        guard let s = src else { q.status = "গোপন বার্তা পাওয়া যায়নি (কপি করে আবার চেষ্টা করুন)"; return }
        do { let plain = try SecretBox.open(s, pass: q.value(0)); q.status = "🔓 " + plain }
        catch let e as SecretBox.Bad { q.status = e.bn } catch { q.status = "হলো না" }
    }
}
