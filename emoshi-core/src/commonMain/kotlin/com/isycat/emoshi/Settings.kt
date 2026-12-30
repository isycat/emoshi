package com.isycat.emoshi

/** The looks the picker comes in. */
enum class Look { Windows, Ditto }

/** What the person chose, and its text in a file they can read and change. */
data class Settings(
    val look: Look = Look.Windows,
    val tone: SkinTone = SkinTone.Default,
    /** The keys that open the picker, as they are shown: "Ctrl + Shift + ;". */
    val keys: String = "Ctrl + Shift + ;",
    /** Whether Win + . opens it too, in place of Windows' own. */
    val takesWinPeriod: Boolean = false,
    val suggests: Boolean = true,
    val finishes: Boolean = true,
    val replacesSmileys: Boolean = false,
    /** Whether the person has answered the questions of the first run. Until then neither of the next two is done. */
    val isSetUp: Boolean = false,
    val startsWithSystem: Boolean = true,
    /** Whether emoshi looks for new versions of itself and brings them in. */
    val updatesItself: Boolean = true,
    val names: Set<NameSource> = setOf(NameSource.GitHub, NameSource.Slack, NameSource.Discord),
    val own: List<OwnShortcut> = emptyList(),
    val where: Where = Where(),
) {
    override fun toString(): String = buildString {
        fun line(key: String, value: Any) = append(key).append(" = ").append(value).append('\n')
        line("look", look.name.lowercase())
        line("skin tone", tone.ordinal)
        line("keys", keys)
        line("win period", takesWinPeriod)
        line("suggest", suggests)
        line("finish", finishes)
        line("smileys", replacesSmileys)
        line("set up", isSetUp)
        line("start with system", startsWithSystem)
        line("update automatically", updatesItself)
        line("names", names.sorted().joinToString(" ") { it.name.lowercase() })
        line("everywhere", where.everywhere)
        line("stay off where there is a picker", where.dodges)
        where.never.forEach { line("never in", it) }
        where.always.forEach { line("always in", it) }
        where.only.forEach { line("only in", it) }
        own.forEach { line("shortcut", "${it.name} ${it.text.replace("\\", "\\\\").replace("\n", "\\n")}") }
    }

    companion object {
        /** The settings [text] holds; what it leaves out, or holds wrongly, is as it is at first. */
        fun parse(text: String): Settings {
            val lines = text.lineSequence().mapNotNull { line ->
                val at = line.indexOf('=')
                if (at < 0) null else line.substring(0, at).trim() to line.substring(at + 1).trim()
            }.filter { it.second.isNotEmpty() || it.first == "names" }.toList()
            fun one(key: String) = lines.lastOrNull { it.first == key }?.second
            fun all(key: String) = lines.filter { it.first == key }.map { it.second }.distinct()
            fun on(key: String, otherwise: Boolean) = one(key)?.toBooleanStrictOrNull() ?: otherwise
            val first = Settings()
            return Settings(
                look = Look.entries.find { it.name.equals(one("look"), ignoreCase = true) } ?: first.look,
                tone = one("skin tone")?.toIntOrNull()?.let(SkinTone.entries::getOrNull) ?: first.tone,
                keys = one("keys") ?: first.keys,
                takesWinPeriod = on("win period", first.takesWinPeriod),
                suggests = on("suggest", first.suggests),
                finishes = on("finish", first.finishes),
                replacesSmileys = on("smileys", first.replacesSmileys),
                isSetUp = on("set up", first.isSetUp),
                startsWithSystem = on("start with system", first.startsWithSystem),
                updatesItself = on("update automatically", first.updatesItself),
                names = one("names")?.split(' ')?.mapNotNull { name -> NameSource.entries.find { it.name.equals(name, ignoreCase = true) } }?.toSet()
                    ?: first.names,
                own = all("shortcut").mapNotNull { line ->
                    val name = OwnShortcut.nameOf(line.substringBefore(' '))
                    val shown = line.substringAfter(' ', "")
                    if (name.isEmpty() || shown.isEmpty()) null else OwnShortcut(name, unescaped(shown))
                },
                where = Where(
                    everywhere = on("everywhere", first.where.everywhere),
                    dodges = on("stay off where there is a picker", first.where.dodges),
                    never = all("never in"),
                    always = all("always in"),
                    only = all("only in"),
                ),
            )
        }

        private fun unescaped(text: String) = buildString {
            var at = 0
            while (at < text.length) {
                val next = text.getOrNull(at + 1)
                if (text[at] == '\\' && (next == '\\' || next == 'n')) {
                    append(if (next == 'n') '\n' else '\\')
                    at += 2
                } else {
                    append(text[at++])
                }
            }
        }
    }
}

/** The emoji used last, the last one first, filled up with the most used. */
class Recents(used: List<String> = emptyList()) {
    /** Their texts, as they are kept. */
    var used: List<String> = used.take(KEPT)
        private set

    fun add(emoji: Emoji) {
        if (emoji.group != null) used = (listOf(emoji.text) + used.filter { it != emoji.text }).take(KEPT)
    }

    /** [KEPT] of them from [index]. */
    fun of(index: EmojiIndex): List<Emoji> {
        val byText = index.emoji.associateBy { it.text }
        return (used.mapNotNull(byText::get) + index.mostUsed).distinct().take(KEPT)
    }

    private companion object {
        /** Two rows of the picker. */
        const val KEPT = 16
    }
}
