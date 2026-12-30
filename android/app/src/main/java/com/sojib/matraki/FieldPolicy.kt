// Adapted from Nokshi Keyboard (Apache-2.0), modified — see android/third_party/nokshi/NOTICE
package com.sojib.matraki

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * v4.3: what the keyboard may do with the words typed in a field. Showing a word and changing the text are separate
 * permissions. Many apps and web pages ask for "no suggestions" on ordinary boxes (browsers do for
 * autocomplete="off"), meaning "don't spell-check this": MatraKi still offers words there, but nothing in the text
 * changes until the user taps one (no English auto-correct, phonetic keeps the plain spelling instead of the
 * dictionary pick, no Bangla Academy spelling swap), and nothing is learned. Password fields and fields that ask for
 * no personalized learning (incognito tabs) never learn, whatever the user's private-mode setting. The user's own
 * switches (auto-correct, smart dictionary …) can only narrow this further. Pure (unit-tested in V43Test).
 */
data class FieldPolicy(
    /** Completions / alternatives in the suggestion bar. */
    val words: Boolean,
    /** English typos may be replaced on space. */
    val autoCorrect: Boolean,
    /** Phonetic may commit the dictionary word instead of the plain spelling; Bangla spelling fixes may apply. */
    val dictionaryDefault: Boolean,
    /** Typed words, emoji, clipboard and touch offsets may be remembered. */
    val learn: Boolean,
) {
    companion object {
        val OFF = FieldPolicy(words = false, autoCorrect = false, dictionaryDefault = false, learn = false)
        val FULL = FieldPolicy(words = true, autoCorrect = true, dictionaryDefault = true, learn = true)

        fun of(inputType: Int, imeOptions: Int): FieldPolicy {
            if (PrivateMode.isPassword(inputType)) return OFF
            val cls = inputType and InputType.TYPE_MASK_CLASS
            if (cls != InputType.TYPE_CLASS_TEXT) return OFF.copy(words = cls == 0) // numbers, phone, date
            val v = inputType and InputType.TYPE_MASK_VARIATION
            val noPersonal = (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
            val asked = (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0
            val prose = v != InputType.TYPE_TEXT_VARIATION_URI && v != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS &&
                v != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS && v != InputType.TYPE_TEXT_VARIATION_FILTER
            return FieldPolicy(
                words = true,
                autoCorrect = prose && asked,
                dictionaryDefault = asked,
                learn = prose && asked && !noPersonal,
            )
        }
    }
}
