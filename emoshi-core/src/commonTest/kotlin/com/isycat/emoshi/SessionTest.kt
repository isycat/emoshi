package com.isycat.emoshi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionTest {
    private val session = Session(EmojiIndex.standard)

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
        assertEquals(Completion(4, "😄", replaced = ":smi"), session.accept())
        assertNull(session.suggestions)
        assertFalse(session.active)
    }

    @Test
    fun aClosingColonCompletesAWholeShortcode() {
        assertEquals(Completion(7, "😄", replaced = ":smile:"), type(":smile:"))
        assertEquals(Completion(4, "👍", replaced = ":+1:"), type(":+1:"))
        assertNull(type(":nonsense:"))
    }

    /** Windows has no pictures of country flags; they are written all the same. */
    @Test
    fun writesEveryFlag() {
        val flags = EmojiIndex.standard.emoji.filter { it.isPlaceFlag }
        assertEquals(262, flags.size)
        for (flag in flags) {
            val own = flag.shortcodes.filter { EmojiIndex.standard.named(it) == flag }
            assertTrue(own.isNotEmpty(), flag.text)
            for (code in own) {
                assertEquals(Completion(code.length + 2, flag.text, replaced = ":$code:"), type(":$code:"), code)
                type(":$code")
                assertEquals(Completion(code.length + 1, flag.text, replaced = ":$code"), session.accept(), code)
            }
        }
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
    fun closedByThePersonItOpensAgainAsTheyTypeOn() {
        type(":smi")
        session.close()
        assertNull(session.suggestions)
        type("l")
        assertEquals("smil", session.suggestions?.query)
    }

    @Test
    fun theSelectionGoesAround() {
        type(":smi")
        session.move(-1)
        assertEquals(session.suggestions!!.items.lastIndex, session.suggestions!!.selected)
        session.move(1)
        assertEquals(0, session.suggestions!!.selected)
        session.select(2)
        assertEquals(session.suggestions!!.items[2].emoji?.text, session.accept()?.text)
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

    @Test
    fun restoresWhatWasTyped() {
        type(":smi")
        session.accept()
        assertTrue(session.restorable)
        assertEquals(Completion(1, ":smi", replaced = "😄"), session.restore())
        assertNull(session.suggestions)
        assertFalse(session.restorable)
        type("l")
        assertEquals("smil", session.suggestions?.query)
        session.cancel()
        type(":smile:")
        assertEquals(Completion(1, ":smile:", replaced = "😄"), session.restore())
        type(" :flag_gb:")
        // Two characters that show as one: taken away whole.
        assertEquals(Completion(0, ":flag_gb:", eraseCluster = true, replaced = "🇬🇧"), session.restore())
    }

    @Test
    fun nothingIsRestoredOnceMoreIsTyped() {
        for (then in listOf<() -> Unit>({ session.type('x') }, session::backspace, session::cancel)) {
            type(" :smile:")
            then()
            assertNull(session.restore())
        }
    }

    @Test
    fun smileysAreReplacedAtTheSpaceAfterThemWhereAskedFor() {
        assertNull(type("hi :) "))
        session.replacesSmileys = true
        assertEquals(Completion(3, "🙂 ", replaced = ":) "), type("hi :) "))
        assertEquals(Completion(2, ":) ", replaced = "🙂 "), session.restore())
        assertEquals(Completion(3, "❤️ ", replaced = "<3 "), type("I <3 "))
        assertEquals(Completion(1, "<3 ", eraseCluster = true, replaced = "❤️ "), session.restore())
        for (text in listOf("f(x:) ", "::) ", ":)) ", "a<3 ", "C:/ ", "http:/ ")) {
            session.cancel()
            assertNull(type(text), text)
        }
        // A smiley and a shortcode may start alike.
        session.cancel()
        type(" :p")
        type("i")
        assertNotNull(session.suggestions)
    }

    @Test
    fun putsInTheToneAndTheOwnShortcuts() {
        session.tone = SkinTone.Medium
        assertEquals("👍🏽", type(":+1:")?.text)
        assertEquals("😄", type(" :smile:")?.text)
        session.index = EmojiIndex.of(setOf(NameSource.GitHub), listOf(OwnShortcut("shrug", "¯\\_(ツ)_/¯")))
        assertEquals("¯\\_(ツ)_/¯", type(" :shrug:")?.text)
        assertEquals(Completion(9, ":shrug:", replaced = "¯\\_(ツ)_/¯"), session.restore())
        type(" :sh")
        assertEquals("shrug", session.suggestions?.items?.first()?.shortcode)
    }

    @Test
    fun switchedOffPartsDoNothing() {
        session.suggests = false
        type(":smi")
        assertNull(session.suggestions)
        assertEquals("😄", type("le:")?.text)
        session.finishes = false
        assertNull(type(" :smile:"))
    }

    @Test
    fun everyEmojiComesWholeHoweverItIsAskedFor() {
        for (emoji in EmojiIndex.standard.emoji) for (letters in 2..5) {
            val query = emoji.shortcodes.first().take(letters)
            // Again at once, and then after another.
            val texts = List(3) {
                type(" :$query")
                val text = session.accept()?.text
                type(" :$query")
                assertEquals(text, session.accept()?.text)
                type(" :fir")
                session.accept()
                text
            }
            assertEquals(1, texts.toSet().size)
            texts.first()?.let { assertEquals(it, it.encodeToByteArray(throwOnInvalidSequence = true).decodeToString()) }
        }
    }

    @Test
    fun offersCommandsWhereAsked() {
        type(":ignore")
        assertNull(session.suggestions?.items?.find { it.command != null })
        session.cancel()
        session.takesCommands = true
        type(":ig")
        assertNull(session.suggestions?.items?.find { it.command != null })
        type("nore")
        assertEquals(Command.Ignore, session.suggestions?.items?.first()?.command)
        assertEquals(Completion(7, "", replaced = ":ignore", command = Command.Ignore), session.accept())
        assertFalse(session.restorable)
        for (name in listOf("preferences", "settings")) assertEquals(Command.Preferences, type(" :$name:")?.command)
        type(" :pre")
        assertEquals(Command.Preferences, session.suggestions?.items?.last()?.command)
    }
}
