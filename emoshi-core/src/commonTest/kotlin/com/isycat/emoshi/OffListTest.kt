package com.isycat.emoshi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OffListTest {
    private fun listOf(vararg lines: String, part: Int) =
        OffList(lines.toList().chunked(part) { it.joinToString("") { line -> "$line\n" } })

    @Test
    fun findsEveryNameAndNoOther() {
        val names = listOf("a", "a b", "ab", "abc.exe", "b.exe", "b.exe2", "ba", "é.exe", "名.exe").sorted()
        for (part in 1..names.size) {
            val list = listOf(*names.mapIndexed { index, name -> "$name\t${index % 6}" }.toTypedArray(), part = part)
            names.forEachIndexed { index, name -> assertEquals(Off.entries[index % 6], list.why(name), "$name of $part") }
            for (other in listOf("", "0", "a ", "abc", "abc.ex", "b", "b.exe1", "b.exe22", "z", "龍")) assertNull(list.why(other), "$other of $part")
        }
        assertNull(OffList(emptyList()).why("a"))
    }

    @Test
    fun aSiteIsAsTheNearestThatIsListed() {
        val list = listOf("a.example.com\t2", "example.com\t0", "git.\t1", part = 2)
        assertEquals(Off.Picker, list.whyAt("example.com"))
        assertEquals(Off.Picker, list.whyAt("b.example.com"))
        assertEquals(Off.Code, list.whyAt("a.example.com"))
        assertEquals(Off.Code, list.whyAt("x.a.example.com"))
        assertEquals(Off.Terminal, list.whyAt("git.acme.org"))
        for (other in listOf("notexample.com", "com", "acme.org", "my.git.acme.org", "git", "github.acme.org")) assertNull(list.whyAt(other), other)
    }

    @Test
    fun knowsSitesByWhatIsTypedThere() {
        val sites = mapOf(
            "app.slack.com" to Off.Picker, "github.com" to Off.Picker, "gitlab.acme.org" to Off.Picker, "acme.atlassian.net" to Off.Picker,
            "mastodon.social" to Off.Picker, "meta.discourse.org" to Off.Picker, "discuss.python.org" to Off.Picker, "vscode.dev" to Off.Code,
            "colab.research.google.com" to Off.Code, "remotedesktop.google.com" to Off.Remote, "passwords.google.com" to Off.Password,
            "agar.io" to Off.Game, "shell.cloud.google.com" to Off.Terminal,
        )
        for ((site, why) in sites) assertEquals(why, sitesOff.whyAt(site), site)
        val ai = listOf(
            "claude.ai", "chatgpt.com", "gemini.google.com", "copilot.microsoft.com", "chat.deepseek.com", "grok.com", "perplexity.ai", "meta.ai",
            "chat.mistral.ai", "chat.qwen.ai", "kimi.com", "doubao.com", "poe.com", "character.ai", "duck.ai", "notebooklm.google.com",
        )
        for (site in ai) assertEquals(Off.Ai, sitesOff.whyAt(site), site)
        for (site in listOf("google.com", "example.com", "wikipedia.org", "bbc.co.uk", "stackoverflow.com", "news.ycombinator.com", "amazon.com")) {
            assertNull(sitesOff.whyAt(site), site)
        }
        for ((title, site) in sitesOffTitled) assertNotNull(sitesOff.whyAt(site), title)
    }
}
