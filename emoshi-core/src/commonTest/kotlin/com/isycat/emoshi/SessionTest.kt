package com.isycat.emoshi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionTest {
    private val session = Session(EmojiIndex.gitHub)

    private fun type(text: String): Completion? {
        var last: Completion? = null
        for (char in text) last = session.type(char)
        return last
    }

    @Test
    fun opensAfterTwoLetters() {
        type("hello :s")
        assertNull(session.suggestions)
        type("m")
        assertEquals("sm", session.suggestions?.query)
    }

    @Test
    fun acceptReplacesWhatWasTyped() {
        type(":smi")
        assertEquals(Completion(4, "😄"), session.accept())
        assertNull(session.suggestions)
        assertFalse(session.active)
    }

    @Test
    fun aClosingColonCompletesAWholeShortcode() {
        assertEquals(Completion(7, "😄"), type(":smile:"))
        assertEquals(Completion(4, "👍"), type(":+1:"))
        assertNull(type(":nonsense:"))
    }

    @Test
    fun timesAndAddressesOpenNothing() {
        for (text in listOf("10:30", "at 9:15am", "https://smile", "C:\\smile", "std::smile", "note:smile")) {
            type(text)
            assertNull(session.suggestions, text)
            session.cancel()
        }
    }

    @Test
    fun aColonAfterASpaceBracketOrQuoteOpens() {
        for (before in listOf("note:smile ", "(", "\"", "done. ")) {
            type("$before:smile")
            assertNotNull(session.suggestions, before)
            session.cancel()
        }
    }

    @Test
    fun aSpaceCloses() {
        type(":smi ")
        assertNull(session.suggestions)
        type("le")
        assertNull(session.suggestions)
    }

    @Test
    fun backspaceSearchesAgainAndClosesPastTheColon() {
        type(":smil")
        session.backspace()
        assertEquals("smi", session.suggestions?.query)
        repeat(3) { session.backspace() }
        assertTrue(session.active)
        session.backspace()
        assertFalse(session.active)
    }

    @Test
    fun theSelectionGoesAround() {
        type(":smi")
        session.move(-1)
        assertEquals(session.suggestions!!.items.lastIndex, session.suggestions!!.selected)
        session.move(1)
        assertEquals(0, session.suggestions!!.selected)
        session.select(2)
        assertEquals(session.suggestions!!.items[2].emoji.text, session.accept()?.text)
    }

    @Test
    fun capitalsAreFoundAsSmallLetters() {
        type(":SMI")
        assertEquals("smile", session.suggestions?.items?.first()?.shortcode)
    }

    @Test
    fun nothingFoundShowsNothingUntilItIsFoundAgain() {
        type(":smizz")
        assertNull(session.suggestions)
        assertNull(session.accept())
        session.backspace()
        session.backspace()
        assertNotNull(session.suggestions)
    }
}
