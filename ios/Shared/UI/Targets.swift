import UIKit
import MatraKiCore

/// TextTarget over the host app's UITextDocumentProxy. The word being typed is marked text (setMarkedText);
/// iOS counts deleteBackward in Characters.
final class ProxyTarget: TextTarget, UndoEditor {
    let proxy: UITextDocumentProxy
    private(set) var marked = ""
    init(_ p: UITextDocumentProxy) { proxy = p }

    func insertText(_ s: String) { if !marked.isEmpty { unmarkText() }; proxy.insertText(s) }
    func deleteBackward() { if !marked.isEmpty { setMarkedText(String(marked.dropLast())); return }; proxy.deleteBackward() }
    func setMarkedText(_ s: String) {
        marked = s
        proxy.setMarkedText(s, selectedRange: NSRange(location: (s as NSString).length, length: 0))
        if s.isEmpty { proxy.unmarkText() }
    }
    func unmarkText() { if marked.isEmpty { return }; marked = ""; proxy.unmarkText() }
    var contextBefore: String {
        let b = proxy.documentContextBeforeInput ?? ""
        // some apps include the marked text in the context, some don't
        if !marked.isEmpty && b.hasSuffix(marked) { return String(b.dropLast(marked.count)) }
        return b
    }
    var selected: String { proxy.selectedText ?? "" }
    // UndoEditor
    func textBeforeCursor(_ n: Int) -> String { String((proxy.documentContextBeforeInput ?? "").suffix(n)) }
    func selectedText() -> String { selected }
    func replaceBefore(_ deleteCount: Int, _ insert: String) {
        unmarkText()
        for _ in 0..<deleteCount { proxy.deleteBackward() }
        if !insert.isEmpty { proxy.insertText(insert) }
    }
}

/// An in-memory text field for the app's keyboard preview (screenshots and «পরখ করুন»).
final class MemoryTarget: TextTarget, UndoEditor {
    var text = ""; var marked = ""
    var onChange: (() -> Void)?
    func insertText(_ s: String) { if !marked.isEmpty { text += marked; marked = "" }; text += s; onChange?() }
    func deleteBackward() { if !marked.isEmpty { marked = String(marked.dropLast()) } else if !text.isEmpty { text.removeLast() }; onChange?() }
    func setMarkedText(_ s: String) { marked = s; onChange?() }
    func unmarkText() { text += marked; marked = ""; onChange?() }
    var contextBefore: String { text }
    var selected: String { "" }
    func textBeforeCursor(_ n: Int) -> String { String((text + marked).suffix(n)) }
    func selectedText() -> String { "" }
    func replaceBefore(_ d: Int, _ ins: String) { text += marked; marked = ""; text = String(text.dropLast(d)) + ins; onChange?() }
}
