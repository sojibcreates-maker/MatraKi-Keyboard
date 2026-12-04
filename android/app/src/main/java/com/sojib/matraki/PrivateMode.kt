package com.sojib.matraki

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * v3.21 «প্রাইভেট মোড». On by itself in password fields (text, web, visible and number passwords) and in fields
 * that ask for no personalized learning (IME_FLAG_NO_PERSONALIZED_LEARNING, e.g. a browser's incognito tab), or
 * by the user's switch (Settings › প্রাইভেসি ও ডেটা, or the long-press-space menu). While on: nothing is learned, no
 * clipboard history is saved, no AI or voice cloud calls (rewrite, translation, Whisper, AI cleanup, handwriting,
 * online voice), no currency-rate fetch, no suggestion history (remembered spellings, recent emoji). A small lock on
 * the logo shows it. Pure, so it is unit tested.
 */
object PrivateMode {
    enum class Use { LEARN, CLIP_SAVE, CLOUD_AI, CLOUD_VOICE, ONDEVICE_VOICE, SUGG_HISTORY, RATES_FETCH, LOCAL_TOOLS }

    fun isPassword(inputType: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val v = inputType and InputType.TYPE_MASK_VARIATION
        return (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) || (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    /** The field itself asks for privacy (password, or no personalized learning). */
    fun fieldAsks(inputType: Int, imeOptions: Int): Boolean =
        isPassword(inputType) || (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0

    fun active(manual: Boolean, autoOn: Boolean, fieldAsks: Boolean) = manual || (autoOn && fieldAsks)

    /** What private mode still allows: local tools and the phone's own offline recognizer. */
    fun allows(active: Boolean, use: Use): Boolean = !active || use == Use.LOCAL_TOOLS || use == Use.ONDEVICE_VOICE
}
