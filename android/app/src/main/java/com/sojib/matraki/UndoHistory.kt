// Adapted from Nokshi Keyboard (Apache-2.0), modified — see android/third_party/nokshi/NOTICE
package com.sojib.matraki

/** What [UndoHistory] needs from the field being typed in (the IME wraps its InputConnection in one). */
interface UndoEditor {
    /** Up to [n] characters before the cursor (empty when unknown). */
    fun textBeforeCursor(n: Int): String
    /** The selected text (empty when none). */
    fun selectedText(): String
    /** Deletes [deleteCount] characters before the cursor, then inserts [insert], as one edit. */
    fun replaceBefore(deleteCount: Int, insert: String)
}

/**
 * v4.3 «আনডু / রিডু»: MatraKi's own undo and redo for the field being typed in, so Undo works in every app (sending
 * Ctrl+Z does nothing in most plain text boxes).
 *
 * Snapshots of the text just before the cursor are taken at natural steps: a typed word with its space or
 * punctuation, a run of deletes, a paste, a picked suggestion, a glided word. Undo puts the text before the cursor
 * back the way it was at the last step (only the part that differs is replaced, as one edit); redo goes forward
 * again. A new edit after an undo drops the redo steps.
 *
 * Safety: the history only applies while the cursor is where MatraKi's last edit left it. If the text just before
 * the cursor isn't what it was (the user tapped elsewhere, or the app changed the text), the old steps are
 * forgotten instead of being applied in the wrong place, and the caller falls back to asking the app. Nothing is
 * kept in password fields (the IME doesn't feed it there) and nothing is written to storage. Pure Kotlin
 * (unit-tested in V43Test).
 */
class UndoHistory(private val maxSteps: Int = 40, private val window: Int = 2000) {
    enum class Kind {
        /** A letter (part of a word). */
        TYPE,
        /** Space, Enter or punctuation: stays in the step before it (the word, paste or suggestion). */
        WORD_END,
        /** Backspace (a run of them is one step). */
        DELETE,
        /** Paste, a picked suggestion, a glided word, a snippet: always its own step. */
        INSERT,
        /** Doesn't change the text (Shift, panels, layouts): no step. */
        OTHER,
    }

    private class Snap(val before: String, val selected: String)

    private val undoSteps = ArrayDeque<Snap>()
    private val redoSteps = ArrayDeque<Snap>()
    private var lastKind = Kind.OTHER
    private var lastTime = Long.MIN_VALUE
    private var lastTail: String? = null

    val canUndo: Boolean get() = undoSteps.isNotEmpty()
    val canRedo: Boolean get() = redoSteps.isNotEmpty()

    fun clear() {
        undoSteps.clear(); redoSteps.clear()
        lastKind = Kind.OTHER; lastTime = Long.MIN_VALUE; lastTail = null
    }

    /** Call before a key press of [kind] changes the text in [editor], at time [now] (ms). */
    fun before(kind: Kind, editor: UndoEditor, now: Long) {
        if (kind == Kind.OTHER) return
        if (!stillHere(editor)) { undoSteps.clear(); redoSteps.clear(); lastKind = Kind.OTHER }
        val pause = lastTime != Long.MIN_VALUE && now - lastTime > PAUSE_MS
        val boundary = when (kind) {
            Kind.TYPE -> lastKind != Kind.TYPE || pause
            Kind.WORD_END -> lastKind == Kind.DELETE || lastKind == Kind.OTHER || pause
            Kind.DELETE -> lastKind != Kind.DELETE || pause
            Kind.INSERT -> true
            Kind.OTHER -> false
        }
        if (boundary) {
            val snap = Snap(editor.textBeforeCursor(window), editor.selectedText().take(window))
            val top = undoSteps.lastOrNull()
            if (top == null || top.before != snap.before || top.selected != snap.selected) {
                undoSteps.addLast(snap)
                if (undoSteps.size > maxSteps) undoSteps.removeFirst()
            }
            redoSteps.clear()
        }
        lastKind = kind
        lastTime = now
    }

    /** Call after every edit MatraKi makes: remembers where the cursor is now. */
    fun after(editor: UndoEditor) { lastTail = editor.textBeforeCursor(TAIL) }

    /** Undoes the last step; false when there is nothing of ours to undo here (the caller can then ask the app). */
    fun undo(editor: UndoEditor): Boolean = move(editor, undoSteps, redoSteps)

    /** Redoes the last undone step; false when there is nothing to redo here. */
    fun redo(editor: UndoEditor): Boolean = move(editor, redoSteps, undoSteps)

    private fun move(editor: UndoEditor, from: ArrayDeque<Snap>, to: ArrayDeque<Snap>): Boolean {
        if (editor.selectedText().isNotEmpty() || !stillHere(editor)) { clear(); return false }
        val current = editor.textBeforeCursor(window)
        while (from.isNotEmpty()) {
            val target = from.removeLast()
            if (target.before == current && target.selected.isEmpty()) continue // that step changed nothing
            val edit = TextDiff.between(current, target.before, window) ?: run { clear(); return false }
            editor.replaceBefore(edit.deleteCount, edit.insert + target.selected)
            to.addLast(Snap(current, ""))
            lastKind = Kind.OTHER // the next key press starts a new step
            after(editor)
            return true
        }
        return false
    }

    private fun stillHere(editor: UndoEditor): Boolean {
        val tail = lastTail ?: return true
        return editor.textBeforeCursor(TAIL) == tail
    }

    companion object {
        /** A pause this long in typing starts a new step even mid-word. */
        const val PAUSE_MS = 2500L
        /** Characters compared to check the cursor hasn't moved. */
        const val TAIL = 48
    }
}

/** The single edit at the cursor that turns one text into another: delete [deleteCount] characters, insert [insert]. */
data class TextEdit(val deleteCount: Int, val insert: String)

object TextDiff {
    private const val ANCHOR = 32

    /** The edit at the cursor that turns [current] into [target] (both the last ≤ [window] chars before the cursor). */
    fun between(current: String, target: String, window: Int): TextEdit? {
        val (oc, ot) = align(current, target, window) ?: return null
        var p = 0
        while (oc + p < current.length && ot + p < target.length && current[oc + p] == target[ot + p]) p++
        // never split a surrogate pair (emoji)
        if (p > 0 && Character.isHighSurrogate(current[oc + p - 1])) p--
        return TextEdit(current.length - (oc + p), target.substring(ot + p))
    }

    private fun align(a: String, b: String, window: Int): Pair<Int, Int>? {
        val aWhole = a.length < window
        val bWhole = b.length < window
        if (aWhole && bWhole) return 0 to 0
        // v4.3: the anchor must occur once only; in repetitive text the place is uncertain, so nothing is changed
        if (!aWhole && a.length >= ANCHOR) { val k = a.substring(0, ANCHOR); val i = b.indexOf(k); if (i >= 0 && b.lastIndexOf(k) == i) return 0 to i }
        if (!bWhole && b.length >= ANCHOR) { val k = b.substring(0, ANCHOR); val j = a.indexOf(k); if (j >= 0 && a.lastIndexOf(k) == j) return j to 0 }
        return null
    }
}
