package com.isycat.emoshi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmojiIndexTest {
    private val index = EmojiIndex.standard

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
    fun findsWhatTheMockDoes() {
        fun found(query: String) = index.search(query, 5).map { it.shortcode }
        assertEquals(listOf("smile", "sweat_smile", "smirk", "smiley", "smile_cat"), found("smi"))
        assertEquals(listOf("tada", "taco", "taxi", "tamale", "taurus"), found("ta"))
        assertEquals(listOf("fire", "fish", "five", "fiji", "finland"), found("fi"))
    }

    @Test
    fun knowsSlacksShortcodesToo() {
        assertEquals(index.named("thinking"), index.named("thinking_face"))
        assertEquals("🇫🇮", index.named("flag-fi")?.text)
    }

    @Test
    fun knowsFlagsByCodeAndCountry() {
        for (code in listOf("gb", "flag_gb", "flag-gb", "united_kingdom")) assertEquals("🇬🇧", index.named(code)?.text, code)
        assertEquals("🇳🇿", index.search("nz", 5).single().emoji.text)
        assertEquals("🇩🇪", index.search("germ", 5).first().emoji.text)
        assertEquals("🇯🇵", index.named("flag_japan")?.text)
    }

    @Test
    fun matchesOnlyWordStarts() {
        assertTrue(index.search("mile", 50).none { it.shortcode == "smile" })
        val cat = index.search("cat", 50).first { it.shortcode == "smile_cat" }
        assertEquals(6..8, cat.match)
    }
}
