package com.isycat.emoshi

/** What the picker shows: [items] for the typed [query], [selected] the one Enter takes. */
data class Suggestions(val query: String, val items: List<Suggestion>, val selected: Int)

/** [text] to put in place of the last [erase] characters typed. */
data class Completion(val erase: Int, val text: String)

/**
 * Follows typing and offers emoji for what comes after a colon. It keeps only the shortcode being typed, never other
 * text. One thread owns it.
 */
class Session(
    private val index: EmojiIndex,
    private val limit: Int = 5,
    private val shortestQuery: Int = 2,
) {
    private var typed: StringBuilder? = null

    /** Whether a colon typed now may start a shortcode: at a start, or after a space, bracket or quote; not in "10:30". */
    private var atBoundary = true

    /** What the picker shows; null while it is closed. */
    var suggestions: Suggestions? = null
        private set

    /** Whether a shortcode is being typed, its picker open or not yet. */
    val active: Boolean get() = typed != null

    /** Takes a typed [char]; the completion where it closes a shortcode written out, as in ":smile:". */
    fun type(char: Char): Completion? {
        val typed = typed
        if (char == ':') {
            val named = typed?.let { index.named(it.toString()) }
            if (typed != null && named != null) {
                val completion = Completion(typed.length + 2, named.text)
                cancel()
                return completion
            }
            val starts = atBoundary
            cancel()
            if (starts) this.typed = StringBuilder()
            atBoundary = false
            return null
        }
        val inShortcode = char.isLetterOrDigit() || char == '_' || char == '-' || char == '+'
        val boundary = char.isWhitespace() || char in "([{\"'"
        if (typed == null) {
            atBoundary = boundary
            return null
        }
        if (inShortcode && typed.length < LONGEST) {
            typed.append(char.lowercaseChar())
            atBoundary = false
            find()
        } else {
            cancel()
            atBoundary = boundary
        }
        return null
    }

    fun backspace() {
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
        val completion = Completion(shown.query.length + 1, shown.items[shown.selected].emoji.text)
        cancel()
        return completion
    }

    /** The person closed the picker: it stays closed until they type on. */
    fun close() {
        suggestions = null
    }

    /** The caret went elsewhere: nothing is offered until the next colon. */
    fun cancel() {
        typed = null
        suggestions = null
        atBoundary = true
    }

    private fun find() {
        val query = typed.toString()
        val items = if (query.length < shortestQuery) emptyList() else index.search(query, limit)
        suggestions = if (items.isEmpty()) null else Suggestions(query, items, 0)
    }

    private companion object {
        /** No shortcode is longer. */
        const val LONGEST = 48
    }
}
