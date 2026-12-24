package com.isycat.emoshi.picker

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.isycat.emoshi.Completion
import com.isycat.emoshi.Session
import com.isycat.emoshi.Suggestions

/**
 * Shortcodes in a text field of the app's own: the field's changes go through [onChange] and its keys through [onKey]
 * (from onPreviewKeyEvent), and the app shows a [SuggestionList] by the caret while there are [suggestions].
 */
@Stable
class EmojiTyping(private val session: Session) {
    var suggestions by mutableStateOf<Suggestions?>(null)
        private set

    /** What put the last emoji in, while Backspace still takes it back: the field with it, and without. */
    private var undone: Pair<TextFieldValue, TextFieldValue>? = null

    /** The field as it becomes when it goes from [before] to [after]. */
    fun onChange(before: TextFieldValue, after: TextFieldValue): TextFieldValue {
        val caret = after.selection.min
        val typed = after.selection.collapsed && before.selection.collapsed
        if (after.text == before.text) {
            if (after.selection != before.selection) cancel()
            return after
        }
        undone = null
        val length = after.text.length - before.text.length
        val completion = when {
            typed && length == 1 && caret == before.selection.min + 1 && after.text.removeRange(caret - 1, caret) == before.text ->
                session.type(after.text[caret - 1])
            typed && length == -1 && caret == before.selection.min - 1 && before.text.removeRange(caret, caret + 1) == after.text -> {
                session.backspace()
                null
            }
            else -> {
                session.cancel()
                null
            }
        }
        suggestions = session.suggestions
        return if (completion == null) after else complete(after, completion)
    }

    /** The field after [event], pressed in [field], where the suggestions take it; null where it is the field's. */
    fun onKey(event: KeyEvent, field: TextFieldValue): TextFieldValue? {
        if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed || event.isShiftPressed || event.isMetaPressed) return null
        val undone = undone
        if (event.key == Key.Backspace && undone != null && undone.first == field) {
            cancel()
            return undone.second
        }
        if (suggestions == null) return null
        when (event.key) {
            Key.DirectionUp -> session.move(-1)
            Key.DirectionDown -> session.move(1)
            Key.Escape -> session.close()
            Key.Enter, Key.NumPadEnter, Key.Tab -> return accept(field)
            else -> return null
        }
        suggestions = session.suggestions
        return field
    }

    /** The pointer moved onto [item]. */
    fun select(item: Int) {
        session.select(item)
        suggestions = session.suggestions
    }

    /** [field] with the selected emoji in place of what was typed for it. */
    fun accept(field: TextFieldValue): TextFieldValue = session.accept()?.let { complete(field, it) } ?: field

    /** The caret went elsewhere, or the field lost the focus. */
    fun cancel() {
        session.cancel()
        suggestions = null
        undone = null
    }

    private fun complete(field: TextFieldValue, completion: Completion): TextFieldValue {
        suggestions = null
        val end = field.selection.min
        val start = (end - completion.erase).coerceAtLeast(0)
        val made = TextFieldValue(field.text.replaceRange(start, end, completion.text), TextRange(start + completion.text.length))
        undone = made to field
        return made
    }
}
