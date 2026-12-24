package com.saytype.android.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.saytype.android.core.text.EditorContext
import com.saytype.android.core.text.ImeAction

enum class ReturnKey { NewLine, Enter, Go, Search, Send, Next, Done, Previous }

data class FieldTraits(
    val packageName: String?,
    val fieldId: Int,
    val inputType: Int,
    val imeOptions: Int,
    val hint: String? = null,
) {
    val isPassword: Boolean = when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT -> variation in TEXT_PASSWORDS
        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }

    val allowsLearning: Boolean = !isPassword && imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0

    val holdsAddress: Boolean = variation in ADDRESSES

    val isRawKeyField: Boolean = inputType == InputType.TYPE_NULL

    /** Compose and web pages host many fields in one view, so a restart there can mean a different field. */
    val hasOwnView: Boolean = fieldId > 0 && variation !in WEB_VARIATIONS

    val action: ImeAction = ImeAction.fromImeOptions(imeOptions)

    val returnKey: ReturnKey = when {
        imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0 -> plainReturn
        else -> when (action) {
            ImeAction.Go -> ReturnKey.Go
            ImeAction.Search -> ReturnKey.Search
            ImeAction.Send -> ReturnKey.Send
            ImeAction.Next -> ReturnKey.Next
            ImeAction.Done -> ReturnKey.Done
            ImeAction.Previous -> ReturnKey.Previous
            ImeAction.None, ImeAction.Unspecified -> plainReturn
        }
    }

    private val variation get() = inputType and InputType.TYPE_MASK_VARIATION

    private val plainReturn
        get() = if (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) ReturnKey.NewLine else ReturnKey.Enter

    companion object {
        private val TEXT_PASSWORDS = setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )
        private val ADDRESSES = setOf(
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        )
        private val WEB_VARIATIONS = setOf(
            InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )

        fun of(info: EditorInfo) =
            FieldTraits(info.packageName, info.fieldId, info.inputType, info.imeOptions, info.hintText?.toString())
    }
}

enum class FieldContent { Empty, Text, Selection }

class Field(val session: Int, val traits: FieldTraits, val editor: Editor) {
    fun read(): EditorContext? = editor.before(EditorContext.MAX_SIDE)?.let { before ->
        EditorContext.of(before, editor.after(EditorContext.MAX_SIDE), editor.selected(), traits.packageName, traits.action, !traits.holdsAddress)
    }

    fun content(): FieldContent = when {
        editor.selected().isNotEmpty() -> FieldContent.Selection
        editor.before(1).isNullOrEmpty() && editor.after(1).isEmpty() -> FieldContent.Empty
        else -> FieldContent.Text
    }

    fun deleteBackward(): Boolean {
        if (editor.selected().isNotEmpty()) return editor.commit("")
        val before = editor.before(Graphemes.LOOKBACK) ?: return false
        return before.isNotEmpty() && editor.deleteBefore(Graphemes.lastLength(before))
    }
}

val EditorContext.whole: String get() = before + selected + after
