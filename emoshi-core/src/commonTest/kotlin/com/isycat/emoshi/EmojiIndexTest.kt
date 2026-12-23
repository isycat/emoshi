package com.isycat.emoshi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmojiIndexTest {
    private val index = EmojiIndex.gitHub

    @Test
    fun holdsGitHubsShortcodes() {
        assertEquals(1870, index.emoji.size)
        assertEquals("👍", index.named("+1")?.text)
        assertEquals("🎉", index.named("tada")?.text)
        assertNotNull(index.named("hash"))
        assertNull(index.named("no_such_emoji"))
    }

    @Test
    fun theShortcodeItselfComesFirst() {
        for (code in listOf("smile", "heart", "cat", "x", "tada")) {
            assertEquals(code, index.search(code, 7).first().shortcode)
        }
    }

    @Test
    fun commonOnesComeFirstThenWholeStartsThenLaterWords() {
        val found = index.search("smi", 50)
        assertEquals(listOf("smile", "sweat_smile", "smirk", "smiley"), found.take(4).map { it.shortcode })
        val rest = found.drop(2).filter { !it.match.isEmpty() }.map { it.match.first > 0 }
        assertEquals(rest.sorted(), rest)
        assertEquals(found.size, found.map { it.emoji }.distinct().size)
    }

    @Test
    fun findsByAnotherWord() {
        val found = index.search("hooray", 7)
        assertTrue(found.any { it.emoji.text == "🎉" && it.match.isEmpty() })
    }

    @Test
    fun matchesOnlyWordStarts() {
        assertTrue(index.search("mile", 50).none { it.shortcode == "smile" })
        val cat = index.search("cat", 50).first { it.shortcode == "smile_cat" }
        assertEquals(6..8, cat.match)
    }
}
