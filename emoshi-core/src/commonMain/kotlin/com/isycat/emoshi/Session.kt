package com.isycat.emoshi

/** What the picker shows: [items] for the typed [query], [selected] the one Enter takes. */
data class Suggestions(val query: String, val items: List<Suggestion>, val selected: Int)

/**
 * [text] to put in place of what stands before the caret: the last [erase] characters, and before those, where
 * [eraseCluster], an emoji of several characters that show as one. All that goes is [replaced], but for capitals. Where there is
 * a [command], it is to be done after.
 */
data class Completion(val erase: Int, val text: String, val eraseCluster: Boolean = false, val replaced: String = "", val command: Command? = null)

/**
 * Follows typing and offers emoji for what comes after a colon. It keeps only the shortcode or smiley being typed, never
 * other text. One thread owns it.
 */
class Session(
    var index: EmojiIndex,
    private val limit: Int = 5,
    private val shortestQuery: Int = 2,
) {
    /** Whether emoji are offered while a shortcode is typed. */
    var suggests = true

    /** Whether a shortcode written out, as :smile:, becomes its emoji at its last colon. */
    var finishes = true

    /** Whether smileys, as :) and <3, become emoji at the space after them. */
    var replacesSmileys = false

    /** Whether emoshi's own commands, as :ignore:, are offered among the emoji. */
    var takesCommands = false

    var tone = SkinTone.Default

    private var typed: StringBuilder? = null

    /** What may become a smiley, from its first character; null where the word cannot. */
    private var smiley: String? = ""

    /** Whether a colon typed now may start a shortcode: at a start, or after a space, bracket or quote; not in "10:30". */
    private var atBoundary = true

    /** What was typed for the emoji just put in, while nothing else has happened since. */
    private var before: Before? = null

    private class Before(val typed: String, val inserted: String, val query: String?)

    /** What the picker shows; null while it is closed. */
    var suggestions: Suggestions? = null
        private set

    /** Whether a shortcode is being typed, its picker open or not yet. */
    val active: Boolean get() = typed != null

    /** Whether [restore] has something to bring back. */
    val restorable: Boolean get() = before != null

    /** Takes a typed [char]; the completion where it ends a shortcode written out, as in ":smile:", or a smiley. */
    fun type(char: Char): Completion? {
        before = null
        if (replacesSmileys) smiley(char)?.let { return it }
        val typed = typed
        if (char == ':') {
            val named = if (finishes) typed?.let { index.named(it.toString()) } else null
            if (typed != null && named != null) return complete(":$typed:", named.toned(tone), null)
            val command = if (finishes && takesCommands) typed?.let { Command.named(it.toString()) } else null
            if (command != null) return command(":$typed:", command)
            val starts = atBoundary
            stop()
            if (starts) this.typed = StringBuilder()
            atBoundary = false
            return null
        }
        val boundary = char.isWhitespace() || char in "([{\"'"
        if (typed == null) {
            atBoundary = boundary
            return null
        }
        if ((char.isLetterOrDigit() || char == '_' || char == '-' || char == '+') && typed.length < LONGEST) {
            typed.append(char.lowercaseChar())
            atBoundary = false
            find()
        } else {
            stop()
            atBoundary = boundary
        }
        return null
    }

    /** Follows the word being typed as a smiley; its completion where [char] is the space after one. */
    private fun smiley(char: Char): Completion? {
        val word = smiley
        if (char.isWhitespace()) {
            smiley = ""
            val emoji = if (char == ' ') SMILEYS[word] else null
            if (emoji == null) return null
            return complete("$word ", "$emoji ", null)
        }
        smiley = word?.plus(char)?.takeIf { longer -> SMILEYS.keys.any { it.startsWith(longer) } }
        return null
    }

    fun backspace() {
        before = null
        smiley = null
        val typed = typed
        if (typed == null) {
            // What now stands before the caret is unknown; a colon there is more often wanted than not.
            atBoundary = true
        } else if (typed.isEmpty()) {
            cancel()
        } else {
            typed.setLength(typed.length - 1)
            find()
        }
    }

    /** Moves the selection by [by], around the ends. */
    fun move(by: Int) {
        val shown = suggestions ?: return
        suggestions = shown.copy(selected = (shown.selected + by).mod(shown.items.size))
    }

    fun select(item: Int) {
        val shown = suggestions ?: return
        if (item in shown.items.indices && item != shown.selected) suggestions = shown.copy(selected = item)
    }

    /** The selected emoji for what was typed; closes the picker. */
    fun accept(): Completion? {
        val shown = suggestions ?: return null
        val item = shown.items[shown.selected]
        item.command?.let { return command(":${shown.query}", it) }
        return item.emoji?.let { complete(":${shown.query}", it.toned(tone), shown.query) }
    }

    /** What was typed, in place of the emoji it became just now. The picker stays closed until more is typed. */
    fun restore(): Completion? {
        val before = before ?: return null
        cancel()
        atBoundary = false
        smiley = null
        typed = before.query?.let(::StringBuilder)
        val spaces = before.inserted.length - before.inserted.trimEnd().length
        val text = before.inserted.dropLast(spaces)
        val clusters = clusters(text)
        // One emoji of several characters is taken away whole; programs differ in how many presses it takes them.
        val whole = clusters == 1 && text.length > (if (text[0].isHighSurrogate()) 2 else 1)
        return Completion(spaces + if (whole) 0 else clusters, before.typed, whole, before.inserted)
    }

    /** The person closed the picker: it stays closed until they type on. */
    fun close() {
        suggestions = null
    }

    /** The caret went elsewhere: nothing is offered until the next colon. */
    fun cancel() {
        stop()
        before = null
        smiley = ""
        atBoundary = true
    }

    private fun stop() {
        typed = null
        suggestions = null
    }

    private fun complete(typed: String, text: String, query: String?): Completion {
        // Another may follow at once, as in ":tada::tada:".
        cancel()
        before = Before(typed, text, query)
        return Completion(typed.length, text, replaced = typed)
    }

    private fun command(typed: String, command: Command): Completion {
        cancel()
        return Completion(typed.length, "", replaced = typed, command = command)
    }

    private fun find() {
        val query = typed.toString()
        val items = if (!suggests || query.length < shortestQuery) emptyList() else offered(query)
        suggestions = if (items.isEmpty()) null else Suggestions(query, items, 0)
    }

    /** The emoji for [query], and the command, which is last unless written in full. */
    private fun offered(query: String): List<Suggestion> {
        val command = (if (takesCommands) Command.search(query) else emptyList()).firstOrNull() ?: return index.search(query, limit)
        val emoji = index.search(query, limit - 1)
        return if (command.shortcode == query) listOf(command) + emoji else emoji + command
    }

    private companion object {
        /** No shortcode is longer. */
        const val LONGEST = 48

        /** Those of emoji-data, but for the ones that start with a letter or digit, as other words do. */
        val SMILEYS: Map<String, String> = buildMap {
            fun all(emoji: String, vararg smileys: String) = smileys.forEach { put(it, emoji) }
            all("🙂", ":)", ":-)")
            all("😃", "=)")
            all("😄", ":D", ":-D")
            all("😉", ";)", ";-)")
            all("😞", ":(", ":-(")
            all("😢", ":'(")
            all("😠", ">:(", ">:-(")
            all("😛", ":p", ":P", ":-p", ":-P")
            all("😜", ";p", ";P", ";-p", ";-P")
            all("😮", ":o", ":O", ":-o", ":-O")
            all("😐", ":|", ":-|")
            all("😕", ":/", ":-/", ":\\", ":-\\")
            all("😘", ":*", ":-*")
            all("❤️", "<3")
            all("💔", "</3")
        }

        /** How many characters [text] shows as: what joins on to the one before it is not one of its own. */
        fun clusters(text: String): Int {
            var count = 0
            var joined = false
            var halfFlag = false
            var at = 0
            while (at < text.length) {
                val pair = text[at].isHighSurrogate() && at + 1 < text.length
                val point = if (pair) 0x10000 + ((text[at].code - 0xD800) shl 10) + (text[at + 1].code - 0xDC00) else text[at].code
                at += if (pair) 2 else 1
                val letter = point in 0x1F1E6..0x1F1FF
                val continues = joined || point == 0x200D || point == 0xFE0F || point == 0x20E3 ||
                    point in 0x1F3FB..0x1F3FF || point in 0xE0020..0xE007F || point in 0x300..0x36F || letter && halfFlag
                if (!continues) count++
                halfFlag = letter && !halfFlag
                joined = point == 0x200D
            }
            return count
        }
    }
}
