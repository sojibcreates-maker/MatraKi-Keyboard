import SwiftUI
import UIKit
import MatraKiCore

/// Runs the real keyboard (KeyboardController, the same code as the extension) inside the app over an in-memory
/// field: «পরখ করুন» on Home and the CI screenshots of the keyboard (iOS does not let a test switch the
/// simulator's system keyboard to a third-party one).
final class PreviewHost: UIView, KeyboardHost {
    let mem = MemoryTarget()
    var target: TextTarget & UndoEditor { mem }
    var needsGlobe: Bool { false }
    var hasFullAccess: Bool { true }
    var fieldInfo: (keyboardType: Int, contentType: String?, secure: Bool, autocorrectOff: Bool, returnTitle: String?) { (0, nil, false, false, nil) }
    private(set) var kb: KeyboardController!
    var onText: ((String, String) -> Void)?
    var onHeight: ((CGFloat) -> Void)?

    init(dark: Bool) {
        super.init(frame: .zero)
        kb = KeyboardController(host: self, systemDark: dark)
        addSubview(kb.root)
        mem.onChange = { [weak self] in guard let s = self else { return }; s.onText?(s.mem.text, s.mem.marked) }
        kb.onHeightChange = { [weak self] h in self?.onHeight?(h) }
    }
    required init?(coder: NSCoder) { fatalError() }
    override func layoutSubviews() { super.layoutSubviews(); kb.layout(in: bounds) }
    func nextKeyboard(from view: UIView, with event: UIEvent?) {}
    func adjustCursor(_ by: Int) {}
    func textAfterCursor() -> String { "" }
    func open(_ url: URL) { UIApplication.shared.open(url) }
    func clickSound() {}
    func pasteboardString() -> String? { UIPasteboard.general.hasStrings ? UIPasteboard.general.string : nil }
    func setPasteboard(_ s: String) { UIPasteboard.general.string = s }

    /// Screenshot helper: types [demo] (space-separated tokens; "⏎" = space, "#emoji", "#clip", "#sym", "#layouts").
    func play(_ demo: String) {
        for tok in demo.components(separatedBy: "|") {
            switch tok {
            case "#emoji": kb.toolTapped("emoji")
            case "#clip": kb.toolTapped("clip")
            case "#myinfo": kb.toolTapped("myinfo")
            case "#layouts": kb.toolTapped("layouts")
            case "#find": kb.toolTapped("find")
            case "#secret": kb.toolTapped("secret")
            case "#sym": kb.specialTapped(.symbols, key: Key("?123", .symbols))
            case "#all": kb.toolTapped("all")
            case " ": kb.typer.space()
            default: for c in tok.unicodeScalars { let s = String(c); if s == " " { kb.typer.space() } else { kb.typer.key(s) } }
            }
        }
    }
}

struct KeyboardPreview: UIViewRepresentable {
    var dark: Bool
    var demo: String? = nil
    @Binding var text: String
    @Binding var height: CGFloat
    func makeUIView(context: Context) -> PreviewHost {
        let h = PreviewHost(dark: dark)
        h.onText = { t, m in DispatchQueue.main.async { text = t + m } }
        h.onHeight = { v in DispatchQueue.main.async { height = v } }
        DispatchQueue.main.async { height = h.kb.totalHeight; if let d = demo { h.play(d) } }
        return h
    }
    func updateUIView(_ v: PreviewHost, context: Context) {}
}

/// -MKShot keyboard: a mock chat field with the keyboard under it, as on a phone.
struct KeyboardShotView: View {
    @Environment(\.colorScheme) var scheme
    @State private var text = ""
    @State private var height: CGFloat = 300
    let demo = ProcessInfo.processInfo.argument("-MKDemo")
    let caption = ProcessInfo.processInfo.argument("-MKCaption") ?? ""
    var body: some View {
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 10) {
                Text(caption.isEmpty ? "মাত্রা-কী · " + Themes.name(Store.settings.theme) : caption).font(AppStyle.bn(15)).foregroundColor(.secondary)
                HStack {
                    Text(text.isEmpty ? "লিখুন…" : text).font(AppStyle.bn(20)).foregroundColor(text.isEmpty ? .secondary : .primary)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(14)
                        .background(RoundedRectangle(cornerRadius: 18).fill(Color(uiColor: .secondarySystemBackground)))
                    Image(systemName: "arrow.up.circle.fill").font(.system(size: 30)).foregroundColor(AppStyle.accent)
                }
            }.padding(16)
            Spacer()
            KeyboardPreview(dark: scheme == .dark, demo: demo, text: $text, height: $height).frame(height: height)
        }
        .background(Color(uiColor: .systemBackground).ignoresSafeArea())
    }
}
