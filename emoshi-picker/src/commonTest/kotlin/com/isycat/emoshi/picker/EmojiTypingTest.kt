package com.isycat.emoshi.picker

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.isycat.emoshi.EmojiIndex
import com.isycat.emoshi.Session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EmojiTypingTest {
    private val typing = EmojiTyping(Session(EmojiIndex.standard))
    private var field = TextFieldValue("")

    private fun type(text: String) {
        for (char in text) {
            val at = field.selection.min
            field = typing.onChange(field, TextFieldValue(field.text.substring(0, at) + char + field.text.substring(at), TextRange(at + 1)))
        }
    }

    @Test
    fun aFinishedShortcodeBecomesItsEmojiWhereTheCaretIs() {
        field = TextFieldValue("ab", TextRange(1))
        type(" :tada:")
        assertEquals("a 🎉b", field.text)
        assertEquals(TextRange(4), field.selection)
    }

    @Test
    fun theSelectedSuggestionReplacesWhatWasTyped() {
        type("hi :tad")
        assertEquals("tada", typing.suggestions?.items?.first()?.shortcode)
        field = typing.accept(field)
        assertEquals("hi 🎉", field.text)
        assertNull(typing.suggestions)
    }

    @Test
    fun movingTheCaretEndsTheSuggestions() {
        type(":tad")
        field = typing.onChange(field, field.copy(selection = TextRange(0)))
        assertNull(typing.suggestions)
    }
}
