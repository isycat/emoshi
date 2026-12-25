package com.isycat.emoshi

/**
 * The emoji and their search. [common] names the most used by shortcode, the most used first; [own] are the person's own
 * shortcuts, which come before any other and take their names from them.
 */
class EmojiIndex private constructor(
    val emoji: List<Emoji>,
    /** The emoji each shortcode names: one, though several may be found by it. */
    named: Map<String, Emoji>,
    common: List<String>,
    own: List<OwnShortcut>,
) {
    private val mine = own.map { Emoji(it.text, listOf(it.name)) }

    /** By shortcode, the person's own first. */
    private val byShortcode = named + mine.associateBy { it.shortcodes.first() }

    /** Each common emoji's place among them. */
    private val places = HashMap<Emoji, Int>().apply {
        common.mapNotNull(byShortcode::get).forEach { if (it !in this) put(it, size) }
    }

    /** The most used emoji, the most used first. */
    val mostUsed: List<Emoji> = places.entries.filter { it.key.group != null }.sortedBy { it.value }.map { it.key }

    private val byGroup = emoji.groupBy { it.group }

    fun inGroup(group: EmojiGroup): List<Emoji> = byGroup[group].orEmpty()

    /** The emoji [shortcode] names; an underscore stands for a hyphen too, as in flag_gb. */
    fun named(shortcode: String): Emoji? = byShortcode[shortcode] ?: byShortcode[shortcode.replace('_', '-')]

    /**
     * What to offer while [query] is typed: at most [limit], each once, best first. The shortcode itself, then those with
     * a word of a shortcode that starts with it (the person's own, the common ones, then whole starts, then the
     * shortest), then those it ends after a hyphen.
     */
    fun search(query: String, limit: Int): List<Suggestion> = ranked(mine + emoji, query, limit, inside = false)

    /** The emoji for [query] asked of the whole picker: as [search], then those with it anywhere in a shortcode. */
    fun find(query: String, limit: Int): List<Emoji> =
        ranked(emoji, query.trim().removeSurrounding(":").removePrefix(":").replace(' ', '_'), limit, inside = true).mapNotNull { it.emoji }

    private fun ranked(among: List<Emoji>, query: String, limit: Int, inside: Boolean): List<Suggestion> {
        if (query.isEmpty()) return emptyList()
        val plain = query.lowercase().replace('-', '_')
        val ranked = ArrayList<Ranked>()
        for (each in among) best(each, plain, inside)?.let(ranked::add)
        ranked.sortBy { it.rank }
        return ranked.take(limit).map { it.suggestion }
    }

    private class Ranked(val rank: Int, val suggestion: Suggestion)

    private fun best(emoji: Emoji, query: String, inside: Boolean): Ranked? {
        var rank = Int.MAX_VALUE
        var found = ""
        var at = 0
        for ((place, code) in emoji.plainShortcodes.withIndex()) {
            val shortcode = emoji.shortcodes[place]
            var start = start(shortcode, code, query)
            if (start < 0 && inside) start = code.indexOf(query)
            val codeRank = when {
                start < 0 -> continue
                code == query -> EXACT
                start == 0 -> WHOLE_START
                shortcode[start - 1] == '_' -> LATER_WORD
                else -> INSIDE
            }
            // Of an emoji's shortcodes that match as well, the first is the most usual.
            if (codeRank < rank) {
                rank = codeRank
                found = shortcode
                at = start
            }
        }
        if (found.isEmpty()) return null
        val place = if (emoji.group == null) 0 else 1 + (places[emoji] ?: NOT_COMMON)
        if (rank != EXACT) rank += place * PLACE + found.length
        return Ranked(rank, Suggestion(emoji, found, at until at + query.length))
    }

    /**
     * Where [query] starts a word of [shortcode], which is [plain] without hyphens; or where it is all that follows a
     * hyphen, as a country's code does in flag-gb. -1 where it is neither.
     */
    private fun start(shortcode: String, plain: String, query: String): Int {
        var at = plain.indexOf(query)
        while (at > 0 && shortcode[at - 1] != '_' && !(shortcode[at - 1] == '-' && at + query.length == plain.length)) {
            at = plain.indexOf(query, at + 1)
        }
        return at
    }

    companion object {
        // A shortcode's length, under 100, is added to its start's rank; a place among the common ones outweighs both.
        private const val EXACT = 0
        private const val WHOLE_START = 100
        private const val LATER_WORD = 200
        private const val INSIDE = 2_000_000
        private const val PLACE = 1_000
        private const val NOT_COMMON = 1_000

        /** The most used, in the picker's mock's order. */
        private const val COMMON =
            "joy heart sob tada fire thumbsup pray eyes rocket sparkles smile thinking wave clap 100 white_check_mark " +
                "heart_eyes sweat_smile muscle ok_hand raised_hands sunglasses cry laughing wink skull tea taco star bug " +
                "warning bulb sun coffee pizza cat dog point_right zap thermometer thought_balloon three thread tent"

        /** GitHub's and Slack's shortcodes. */
        val standard: EmojiIndex by lazy { of(setOf(NameSource.GitHub, NameSource.Slack)) }

        /**
         * Every emoji by the names of [sources] and [own]. Where two sources give one name to different emoji, it
         * names the first of [NameSource]'s. An emoji none of them names keeps GitHub's.
         */
        fun of(sources: Set<NameSource>, own: List<OwnShortcut> = emptyList()): EmojiIndex {
            val rows = shortcodeTable.flatMap { it.split('\n') }.map { it.split('\t') }
            val names = List(rows.size) { LinkedHashSet<String>() }
            val owners = HashMap<String, Int>()
            for (column in NameSource.entries.filter { it in sources }.map { FIRST_NAMES + it.ordinal } + OWN_NAMES) {
                rows.forEachIndexed { row, columns ->
                    names[row] += names(columns[column]).onEach { owners.getOrPut(it) { row } }
                }
            }
            val emoji = rows.mapIndexed { row, columns ->
                Emoji(
                    columns[0], names[row].ifEmpty { names(columns[FIRST_NAMES]) }.toList(),
                    EmojiGroup.entries[columns[1][0] - '0'], columns[1].endsWith('*'), '+' in columns[1],
                )
            }
            return EmojiIndex(emoji, owners.mapValues { emoji[it.value] }, COMMON.split(' '), own)
        }

        // The table's columns.
        private const val FIRST_NAMES = 2
        private val OWN_NAMES = FIRST_NAMES + NameSource.entries.size

        private fun names(column: String) = if (column.isEmpty()) emptyList() else column.split(' ')
    }
}
