package com.isycat.emoshi.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.emoshi.picker.MenuItem
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import toolkit.updates.ReleaseServer
import toolkit.updates.Updater
import toolkit.updates.UpdaterConfig

/**
 * What this emoshi was released as, which its packaging writes beside the program (release.txt): a line each for the
 * version and the public half of the key its updates are signed with, and, in a test of them alone (.github/scripts/updates.py),
 * the server they come from and "restart", which presses Restart as soon as there is one to press.
 */
internal class Release private constructor(val version: String, val key: String?, val server: String?, val restarts: Boolean) {
    companion object {
        fun ofThisProgram(): Release {
            val lines = readBesideProgram("release.txt")?.decodeToString()?.lines()?.map(String::trim).orEmpty()
            fun line(at: Int) = lines.getOrNull(at)?.takeIf(String::isNotEmpty)
            return Release(line(0) ?: "unreleased", line(1), line(2), line(3) == "restart")
        }
    }
}

/**
 * emoshi's new versions, from its GitHub releases (toolkit-updates). While they are [follow]ed, each is brought in as it
 * comes out and is there from the next start on. Nothing is looked for otherwise. The main thread owns it.
 */
internal class OwnUpdates {
    private val release = Release.ofThisProgram()
    private val scope = CoroutineScope(SupervisorJob() + mainThread)
    private val said = ArrayDeque<String>()
    private var following: Job? = null
    private var restarts = false

    private val updater = Updater(
        UpdaterConfig(
            "isycat/emoshi", release.key ?: NO_KEY,
            server = release.server?.let { ReleaseServer(it, it) } ?: ReleaseServer.GITHUB,
        ),
        program = "emoshi",
        // A build that nobody signs for has no updates.
        version = release.version.takeIf { release.key != null },
        log = { line -> scope.launch { note(line) } },
    )

    /** The version that runs. */
    val version: String get() = release.version

    /** The version that is in place for the next start; null while there is none. */
    var pending by mutableStateOf<String?>(null)
        private set

    /** Runs as [pending] changes. */
    var onPending: () -> Unit = {}

    /** Ends the program, to start anew ([restartAtEnd]). */
    var restart: () -> Unit = {}

    /** The first thing the program does: a new version run once to see whether it starts ends here. */
    fun start() = updater.start()

    /** Looks for new versions from now on, or no longer. */
    fun follow(on: Boolean) {
        if (on == (following != null)) return
        following?.cancel()
        following = if (!on) null else scope.launch {
            // What the person started emoshi for comes first.
            delay(5.seconds)
            while (true) {
                bringIn()
                delay(6.hours)
            }
        }
    }

    private suspend fun bringIn() {
        val update = updater.check() ?: return
        if (!update.install()) return
        pending = update.version
        onPending()
        if (release.restarts) restart()
    }

    /** Has emoshi start anew once it has ended ([ended]). */
    fun restartAtEnd() {
        restarts = true
    }

    /** The last thing the program does, all it held let go. */
    fun ended() {
        if (restarts) updater.startAnew()
    }

    /** What the tray's menu says of a version in place, and the item that has it. */
    fun menu(): List<MenuItem> =
        if (pending == null) emptyList() else listOf(MenuItem("Update pending, restart to apply", null), MenuItem("Restart") { restart() })

    /** Kept in ~/.emoshi/updates.txt, for when an update does not come. */
    private fun note(line: String) {
        if (said.size == MOST_LINES) said.removeFirst()
        said += line
        writeOwnFile("updates.txt", said.joinToString("\n", postfix = "\n"))
    }

    private companion object {
        val NO_KEY = "0".repeat(128)
        const val MOST_LINES = 50
    }
}

/** The text of emoshi's own file [name], in ~/.emoshi; null where there is none. */
internal expect fun readOwnFile(name: String): String?

/** Writes [text] to one of emoshi's own files, which holds the old text until all of the new is written. */
internal expect fun writeOwnFile(name: String, text: String)
