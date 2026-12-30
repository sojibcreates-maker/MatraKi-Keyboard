// Adapted from Nokshi Keyboard (Apache-2.0), modified — see android/third_party/nokshi/NOTICE
package com.sojib.matraki

import android.graphics.Rect
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider

/**
 * v4.3 TalkBack: what a screen reader says for each key, in Bangla (or English when the app's language is English).
 * Bangla letters are read as they are; signs a screen reader skips or misreads (কার, হসন্ত, ফলা, চন্দ্রবিন্দু …) and
 * punctuation get names. Pure (unit-tested in V43Test).
 */
object KeyAccessibility {
    /** [label] is what the key types now (shift applied); [shift] 0 off, 1 on, 2 caps lock. */
    fun description(type: KType, label: String, shift: Int, enterLabel: String, en: Boolean, hasPopup: Boolean = false): String {
        fun L(bn: String, e: String) = if (en) e else bn
        val base = when (type) {
            KType.SHIFT -> when (shift) { 1 -> L("শিফট, চালু", "Shift, on"); 2 -> L("ক্যাপস লক, চালু", "Caps lock, on"); else -> L("শিফট", "Shift") }
            KType.DELETE -> L("মুছুন", "Delete")
            KType.SPACE -> L("স্পেস", "Space") + (if (label.isNotBlank() && label != " ") ", $label" else "")
            KType.ENTER -> when (enterLabel) {
                "🔍" -> L("খুঁজুন", "Search"); "➤" -> L("পাঠান", "Send"); "➜" -> L("যান", "Go")
                "⇥" -> L("পরের ঘর", "Next"); "✓" -> L("শেষ", "Done"); else -> L("এন্টার, নতুন লাইন", "Enter")
            }
            KType.LANG -> L("ভাষা বা লেআউট বদলান", "Switch language")
            KType.SYMBOLS -> L("সংখ্যা ও চিহ্ন", "Numbers and symbols")
            KType.SYMBOLS2 -> L("আরও চিহ্ন", "More symbols")
            KType.ALPHA -> L("অক্ষর", "Letters")
            KType.EMOJI -> L("ইমোজি", "Emoji")
            KType.CHAR, KType.PUNCT -> spoken(label, en)
        }
        return if (hasPopup && (type == KType.CHAR || type == KType.PUNCT)) base + L(", চেপে ধরলে আরও", ", hold for more") else base
    }

    /** Names for characters screen readers often skip or misread. */
    fun spoken(text: String, en: Boolean = false): String {
        NAMES[text]?.let { return if (en) (EN[text] ?: it) else it }
        if (text.length == 1 && text[0] in 'A'..'Z') return if (en) "Capital ${text}" else "বড় হাতের $text"
        return text
    }

    private val NAMES = mapOf(
        "." to "বিন্দু", "," to "কমা", "?" to "প্রশ্নবোধক", "!" to "বিস্ময়সূচক", "'" to "অ্যাপোস্ট্রফি", "\"" to "উদ্ধৃতি",
        ":" to "কোলন", ";" to "সেমিকোলন", "-" to "হাইফেন", "_" to "আন্ডারস্কোর", "/" to "স্ল্যাশ", "\\" to "ব্যাকস্ল্যাশ",
        "@" to "অ্যাট", "#" to "হ্যাশ", "&" to "অ্যান্ড", "*" to "তারকা", "(" to "প্রথম বন্ধনী খোলা", ")" to "প্রথম বন্ধনী বন্ধ",
        "+" to "যোগ", "=" to "সমান", "%" to "শতাংশ", "$" to "ডলার", "৳" to "টাকা", "।" to "দাঁড়ি",
        "্" to "হসন্ত", "্র" to "র-ফলা", "্য" to "য-ফলা", "র্" to "রেফ", "ং" to "অনুস্বার", "ঃ" to "বিসর্গ", "ঁ" to "চন্দ্রবিন্দু",
        "ৎ" to "খণ্ড ত", "া" to "আ-কার", "ি" to "ই-কার", "ী" to "ঈ-কার", "ু" to "উ-কার", "ূ" to "ঊ-কার", "ৃ" to "ঋ-কার",
        "ে" to "এ-কার", "ৈ" to "ঐ-কার", "ো" to "ও-কার", "ৌ" to "ঔ-কার", "ৗ" to "ঔ-কারের চিহ্ন", "়" to "নুক্তা",
        "\u200C" to "জিরো-উইডথ নন-জয়নার", "\u200D" to "জিরো-উইডথ জয়নার",
    )
    private val EN = mapOf(
        "." to "Period", "," to "Comma", "?" to "Question mark", "!" to "Exclamation mark", "'" to "Apostrophe", "\"" to "Quote",
        ":" to "Colon", ";" to "Semicolon", "-" to "Dash", "_" to "Underscore", "/" to "Slash", "\\" to "Backslash", "@" to "At",
        "#" to "Hash", "&" to "Ampersand", "*" to "Star", "(" to "Open bracket", ")" to "Close bracket", "+" to "Plus", "=" to "Equals",
        "%" to "Percent", "$" to "Dollar", "৳" to "Taka", "।" to "Dari",
    )
}

/**
 * v4.3 explore-by-touch for [KeyboardView]: every key is a virtual view TalkBack can find, focus and announce (the
 * framework's AccessibilityNodeProvider, the same thing AndroidX's ExploreByTouchHelper wraps, so the app needs no
 * AndroidX library). Sliding a finger announces the key under it; a double-tap types it.
 */
internal class KeyA11y(
    private val host: View,
    private val keys: () -> List<Key>,
    private val describe: (Key) -> String,
    private val onClick: (Key) -> Unit,
) : AccessibilityNodeProvider() {
    private var focused = -1
    private var hovered = -1

    override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
        val ks = keys()
        if (id == View.NO_ID) {
            val info = AccessibilityNodeInfo.obtain(host)
            host.onInitializeAccessibilityNodeInfo(info)
            for (i in ks.indices) info.addChild(host, i)
            return info
        }
        val k = ks.getOrNull(id) ?: return null
        val info = AccessibilityNodeInfo.obtain(host, id)
        info.packageName = host.context.packageName
        info.className = "android.inputmethodservice.Keyboard\$Key"
        info.setParent(host)
        info.contentDescription = describe(k)
        val r = Rect(k.x.toInt(), k.y.toInt(), (k.x + k.w).toInt(), (k.y + k.h).toInt())
        @Suppress("DEPRECATION") info.setBoundsInParent(r)
        val loc = IntArray(2); host.getLocationOnScreen(loc); r.offset(loc[0], loc[1]); info.setBoundsInScreen(r)
        info.isClickable = true; info.isEnabled = true; info.isVisibleToUser = true
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
        if (focused == id) { info.isAccessibilityFocused = true; info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS) }
        else info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
        return info
    }

    override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
        if (id == View.NO_ID) return host.performAccessibilityAction(action, args)
        val k = keys().getOrNull(id) ?: return false
        return when (action) {
            AccessibilityNodeInfo.ACTION_CLICK -> { send(id, AccessibilityEvent.TYPE_VIEW_CLICKED); onClick(k); true }
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                if (focused != id) { val old = focused; focused = id; if (old >= 0) send(old, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED); send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED); host.invalidate() }
                true
            }
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> { if (focused == id) { focused = -1; send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED); host.invalidate() }; true }
            else -> false
        }
    }

    /** Explore-by-touch: announce the key under the finger. True when TalkBack's touch exploration handled it. */
    fun hover(e: MotionEvent): Boolean {
        val am = host.context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        if (am == null || !am.isEnabled || !am.isTouchExplorationEnabled) return false
        val ks = keys()
        val i = if (e.actionMasked == MotionEvent.ACTION_HOVER_EXIT) -1 else ks.indexOfFirst { e.x >= it.x && e.x < it.x + it.w && e.y >= it.y && e.y < it.y + it.h }
        if (i != hovered) { if (hovered >= 0) send(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT); hovered = i; if (i >= 0) send(i, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) }
        return true
    }

    /** The layout changed: forget focus and tell TalkBack the keys are new. */
    fun reset() {
        focused = -1; hovered = -1
        val parent = host.parent ?: return
        val ev = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        ev.packageName = host.context.packageName
        ev.setSource(host)
        runCatching { parent.requestSendAccessibilityEvent(host, ev) }
    }

    private fun send(id: Int, type: Int) {
        val parent = host.parent ?: return
        val k = keys().getOrNull(id) ?: return
        val ev = AccessibilityEvent.obtain(type)
        ev.packageName = host.context.packageName
        ev.className = "android.inputmethodservice.Keyboard\$Key"
        ev.contentDescription = describe(k)
        ev.setSource(host, id)
        runCatching { parent.requestSendAccessibilityEvent(host, ev) }
    }
}
