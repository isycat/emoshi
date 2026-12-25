package com.isycat.emoshi

/** Why emoshi stays off somewhere from the start; data/off says what each means. */
enum class Off { Picker, Terminal, Code, Remote, Game, Password, Ai }

/**
 * Thousands of names and why emoshi stays off in each. They stay the text they are in the program, sorted, and are searched
 * by halves: that takes no memory, no time at start and nothing to clear away after.
 */
internal class OffList(private val parts: List<String>) {
    /** Why [name], in small letters, is listed; null where it is not. */
    fun why(name: String): Off? = why(name, 0, name.length)

    /** Why the site at [host], in small letters, is listed: by itself, else by what it is a part of, else by its first part. */
    fun whyAt(host: String): Off? {
        var start = 0
        while (true) {
            why(host, start, host.length)?.let { return it }
            start = host.indexOf('.', start) + 1
            if (start == 0) break
        }
        // "gitlab." stands for "gitlab.*".
        return why(host, 0, host.indexOf('.') + 1)
    }

    private fun why(text: String, from: Int, to: Int): Off? {
        if (from >= to) return null
        // The last part that does not start after the name.
        var low = 0
        var high = parts.size - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (compare(text, from, to, parts[middle], 0) >= 0) low = middle else high = middle - 1
        }
        val part = parts.getOrNull(low) ?: return null
        // Lines from [start] to [end]; each is a name, a tab, a digit and a line's end.
        var start = 0
        var end = part.length
        while (start < end) {
            var line = (start + end) / 2
            while (line > start && part[line - 1] != '\n') line--
            val order = compare(text, from, to, part, line)
            val tab = part.indexOf('\t', line)
            when {
                order == 0 -> return Off.entries[part[tab + 1] - '0']
                order < 0 -> end = line
                else -> start = tab + 3
            }
        }
        return null
    }

    /** The order of [text]'s characters [from] to [to] and the name at [line] of [part]. */
    private fun compare(text: String, from: Int, to: Int, part: String, line: Int): Int {
        var at = 0
        while (true) {
            val listed = part[line + at]
            val ended = from + at == to
            if (listed == '\t') return if (ended) 0 else 1
            if (ended) return -1
            val difference = text[from + at].compareTo(listed)
            if (difference != 0) return difference
            at++
        }
    }
}

/** The programs for this system emoshi stays off in, by [Program.file]. */
internal expect val programsOff: OffList
