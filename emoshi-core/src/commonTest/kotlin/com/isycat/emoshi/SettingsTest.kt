package com.isycat.emoshi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsTest {
    private val notepad = Program("Notepad", "notepad.exe")

    /** Slack as the system the test runs on knows it. */
    private val slack = Program("Slack", listOf("slack.exe", "slack", "com.tinyspeck.slackmacgap").first { programsOff.why(it) != null })
    private val chrome = Program("Google Chrome", "chrome.exe")

    @Test
    fun areReadBackAsWritten() {
        val settings = Settings(
            look = Look.Ditto,
            tone = SkinTone.MediumDark,
            keys = "Win + =",
            takesWinPeriod = true,
            suggests = false,
            finishes = false,
            replacesSmileys = true,
            startsWithSystem = false,
            names = setOf(NameSource.Unicode),
            own = listOf(OwnShortcut("shrug", "¯\\_(ツ)_/¯"), OwnShortcut("two", "a = b\nc\\n")),
            where = Where(false, false, listOf("Windows Terminal", "figma.com"), listOf("Microsoft Teams"), listOf("Notepad")),
        )
        assertEquals(settings, Settings.parse(settings.toString()))
        assertEquals(Settings(names = emptySet()), Settings.parse(Settings(names = emptySet()).toString()))
    }

    @Test
    fun whatIsWrongOrMissingIsAsAtFirst() {
        assertEquals(Settings(), Settings.parse(""))
        assertEquals(Settings(), Settings.parse("look = round\nskin tone = 9\nsuggest = perhaps\nshortcut = x\nnonsense"))
    }

    @Test
    fun staysOffWhereThereIsAPicker() {
        val where = Where()
        assertTrue(where.worksIn(notepad, null))
        assertFalse(where.worksIn(slack, null))
        assertFalse(where.worksIn(chrome, "app.slack.com"))
        assertFalse(where.worksIn(chrome, Where.hostOf("claude.ai/new")))
        assertTrue(where.worksIn(chrome, "example.com"))
        assertTrue(where.worksIn(chrome, "notslack.com"))
        assertTrue(where.copy(always = listOf("slack")).worksIn(slack, null))
        assertTrue(where.copy(always = listOf("slack.com")).worksIn(chrome, "app.slack.com"))
        assertTrue(where.copy(dodges = false).worksIn(slack, null))
        assertTrue(where.copy(dodges = false).worksIn(chrome, "github.com"))
        assertFalse(where.copy(dodges = false).worksIn(chrome, "vscode.dev"))
        assertTrue(where.copy(dodges = false, always = listOf("vscode.dev")).worksIn(chrome, "vscode.dev"))
        assertFalse(where.copy(never = listOf("notepad"), always = listOf("Notepad")).worksIn(notepad, null))
    }

    @Test
    fun worksOnlyWhereChosen() {
        val where = Where(everywhere = false, only = listOf("Notepad", "figma.com"))
        assertTrue(where.worksIn(notepad, null))
        assertTrue(where.worksIn(chrome, "www.figma.com"))
        assertFalse(where.worksIn(chrome, "example.com"))
        assertFalse(where.worksIn(slack, null))
        assertFalse(where.without("Notepad").worksIn(notepad, null))
    }

    @Test
    fun turningOffTakesAProgramOutOfAlways() {
        val where = Where(always = listOf("Slack")).without("Slack")
        assertEquals(listOf("Slack"), where.never)
        assertFalse(where.worksIn(slack, null))
    }

    @Test
    fun readsTheHostOfAnAddressBar() {
        assertEquals("app.slack.com", Where.hostOf("app.slack.com/client/T1"))
        assertEquals("github.com", Where.hostOf("https://www.github.com/a?b=c.d"))
        assertEquals("localhost.test", Where.hostOf("http://localhost.test:8080/"))
        for (none in listOf("", "cats and dogs", "chrome://settings", "cats", "about:blank")) assertNull(Where.hostOf(none), none)
    }

    @Test
    fun aBrowsersTitleNamesItsSite() {
        assertEquals("slack.com", Where.siteTitled("general (Channel) - Acme - Slack — Mozilla Firefox"))
        assertEquals("discord.com", Where.siteTitled("(3) Discord | #general | Acme — Mozilla Firefox"))
        assertEquals("youtube.com", Where.siteTitled("(12) A talk about Slack - YouTube — Mozilla Firefox"))
        assertEquals("claude.ai", Where.siteTitled("Holiday plans - Claude — Mozilla Firefox"))
        assertEquals(null, Where.siteTitled("Slack is down, again — Mozilla Firefox"))
    }
}
