import UIKit
import AudioToolbox
import MatraKiCore

/// The MatraKi keyboard extension. Everything visible is KeyboardController (shared with the app's preview host);
/// this class only connects it to iOS: the document proxy, the 🌐 key, the height, Full Access.
final class KeyboardViewController: UIInputViewController, KeyboardHost {
    private var kb: KeyboardController!
    private var heightC: NSLayoutConstraint?
    private lazy var proxyTarget = ProxyTarget(textDocumentProxy)

    var target: TextTarget & UndoEditor { proxyTarget }
    var needsGlobe: Bool { needsInputModeSwitchKey }
    var fieldInfo: (keyboardType: Int, contentType: String?, secure: Bool, autocorrectOff: Bool, returnTitle: String?) {
        let p = textDocumentProxy
        let ret: String?
        switch p.returnKeyType ?? .default {
        case .go: ret = "যান"; case .search, .google, .yahoo: ret = "খুঁজুন"; case .send: ret = "পাঠান"; case .done: ret = "হয়েছে"
        case .next: ret = "পরের"; case .join: ret = "যোগ দিন"; case .route: ret = "রুট"; case .continue: ret = "চলুন"
        default: ret = nil
        }
        let ct: UITextContentType? = p.textContentType ?? nil
        return ((p.keyboardType ?? .default).rawValue, ct?.rawValue, p.isSecureTextEntry ?? false, p.autocorrectionType == .no, ret)
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        kb = KeyboardController(host: self, systemDark: traitCollection.userInterfaceStyle == .dark || textDocumentProxy.keyboardAppearance == .dark)
        view.addSubview(kb.root)
        kb.onHeightChange = { [weak self] h in self?.setHeight(h) }
        setHeight(kb.totalHeight)
    }
    func setHeight(_ h: CGFloat) {
        if let c = heightC { c.constant = h; return }
        let c = view.heightAnchor.constraint(equalToConstant: h); c.priority = .init(999); c.isActive = true; heightC = c
    }
    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        kb.systemDark = traitCollection.userInterfaceStyle == .dark || textDocumentProxy.keyboardAppearance == .dark
        kb.willAppear()
        setHeight(kb.totalHeight)
    }
    override func viewWillDisappear(_ animated: Bool) { super.viewWillDisappear(animated); kb.saveLearning() }
    override func viewDidLayoutSubviews() { super.viewDidLayoutSubviews(); kb.layout(in: view.bounds) }
    override func traitCollectionDidChange(_ p: UITraitCollection?) {
        super.traitCollectionDidChange(p)
        kb.systemDark = traitCollection.userInterfaceStyle == .dark; kb.reloadSettings()
    }
    override func textDidChange(_ textInput: UITextInput?) { super.textDidChange(textInput); kb.textDidChange() }
    override func didReceiveMemoryWarning() { super.didReceiveMemoryWarning(); kb.typer.bn?.trimMemory(); kb.typer.en?.trimMemory() }

    // KeyboardHost
    func nextKeyboard(from view: UIView, with event: UIEvent?) { advanceToNextInputMode() }
    func adjustCursor(_ by: Int) { textDocumentProxy.adjustTextPosition(byCharacterOffset: by) }
    func textAfterCursor() -> String { textDocumentProxy.documentContextAfterInput ?? "" }
    func clickSound() { if Store.settings.sound && hasFullAccess { AudioServicesPlaySystemSound(1104) } }
    func pasteboardString() -> String? { hasFullAccess ? UIPasteboard.general.string : nil }
    func setPasteboard(_ s: String) { if hasFullAccess { UIPasteboard.general.string = s } }
    /// Keyboards may not call UIApplication.open; walking the responder chain to the host application's openURL:
    /// is the method used by keyboards that open their container app (voice, settings, QR).
    func open(_ url: URL) {
        var r: UIResponder? = self
        while let x = r {
            if let app = x as? UIApplication {
                // iOS 18 ignores openURL:; call open(_:options:completionHandler:) through the runtime
                let sel3 = NSSelectorFromString("openURL:options:completionHandler:")
                if app.responds(to: sel3) {
                    typealias F = @convention(c) (AnyObject, Selector, NSURL, NSDictionary, Any?) -> Void
                    let f = unsafeBitCast(app.method(for: sel3), to: F.self)
                    f(app, sel3, url as NSURL, NSDictionary(), nil)
                } else { _ = app.perform(NSSelectorFromString("openURL:"), with: url) }
                return
            }
            r = x.next
        }
        extensionContext?.open(url, completionHandler: nil)
    }
}
