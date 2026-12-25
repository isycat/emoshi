package com.isycat.emoshi

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The systems' lists; only a JVM carries them all. */
class ProgramsOffTest {
    private val lists = mapOf("sites" to sitesOff, "windows" to windowsOff, "mac" to macOff, "linux" to linuxOff)

    @Test
    fun everyLineOfEveryTableIsFound() {
        for ((name, list) in lists) {
            val lines = File("data/off/$name.tsv").readLines().filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.split('\t') }
            for ((entry, why) in lines) assertEquals(why, list.why(entry.removeSuffix("*"))?.name?.lowercase(), "$name: $entry")
        }
    }

    @Test
    fun knowsProgramsByWhatIsTypedThere() {
        assertEquals(Off.Picker, windowsOff.why("slack.exe"))
        assertEquals(Off.Terminal, windowsOff.why("windowsterminal.exe"))
        assertEquals(Off.Code, windowsOff.why("code - insiders.exe"))
        assertEquals(Off.Remote, windowsOff.why("mstsc.exe"))
        assertEquals(Off.Game, windowsOff.why("eldenring.exe"))
        assertEquals(Off.Password, windowsOff.why("keepassxc.exe"))
        assertEquals(Off.Ai, windowsOff.why("claude.exe"))
        assertEquals(Off.Ai, windowsOff.why("chatgpt.exe"))
        assertEquals(Off.Ai, macOff.why("com.anthropic.claudefordesktop"))
        assertEquals(Off.Picker, macOff.why("com.tinyspeck.slackmacgap"))
        assertEquals(Off.Terminal, macOff.why("com.apple.terminal"))
        assertEquals(Off.Picker, linuxOff.why("org.telegram.desktop"))
        assertEquals(Off.Terminal, linuxOff.why("org.gnome.terminal"))
    }

    @Test
    fun leavesProgramsForWritingAndBrowsersOn() {
        val writing = listOf(
            "notepad.exe", "winword.exe", "excel.exe", "powerpnt.exe", "onenote.exe", "outlook.exe", "obsidian.exe", "explorer.exe", "wordpad.exe",
            "thunderbird.exe", "acrobat.exe", "photoshop.exe", "applicationframehost.exe", "javaw.exe", "python.exe", "electron.exe",
        )
        for (file in writing + Where.BROWSERS) assertNull(windowsOff.why(file), file)
        for (id in listOf("com.apple.textedit", "com.apple.safari", "com.apple.notes", "com.google.chrome", "com.microsoft.word")) assertNull(macOff.why(id), id)
        for (id in listOf("org.gnome.texteditor", "gedit", "firefox", "org.mozilla.firefox", "libreoffice-writer", "google-chrome", "python3", "java")) {
            assertNull(linuxOff.why(id), id)
        }
    }
}
