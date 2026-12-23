package com.isycat.emoshi

/** An emoji with its [shortcodes], the first its usual one, and the other [words] it is found by. */
class Emoji(val text: String, val shortcodes: List<String>, val words: List<String>) {
    override fun toString() = ":${shortcodes.first()}:"
}

/** An emoji found by [shortcode], in which the query stands at [match]. */
class Suggestion(val emoji: Emoji, val shortcode: String, val match: IntRange)

/** The emoji and their search; [common] names the most used by shortcode, the most used first. */
class EmojiIndex(val emoji: List<Emoji>, common: List<String> = emptyList()) {
    private val byShortcode = HashMap<String, Emoji>().apply {
        for (each in emoji) for (code in each.shortcodes) if (code !in this) put(code, each)
    }

    /** Each common emoji's place among them. */
    private val places = HashMap<Emoji, Int>().apply {
        common.mapNotNull(byShortcode::get).forEach { if (it !in this) put(it, size) }
    }

    fun named(shortcode: String): Emoji? = byShortcode[shortcode]

    /**
     * At most [limit] emoji for [query], each once, best first: the shortcode itself, then those with a word of a
     * shortcode that starts with it (the common ones first, then whole starts, then the shortest), then those known by
     * another such word.
     */
    fun search(query: String, limit: Int): List<Suggestion> {
        if (query.isEmpty()) return emptyList()
        val ranked = ArrayList<Ranked>()
        for (each in emoji) best(each, query)?.let(ranked::add)
        ranked.sortBy { it.rank }
        return ranked.take(limit).map { it.suggestion }
    }

    private class Ranked(val rank: Int, val suggestion: Suggestion)

    private fun best(emoji: Emoji, query: String): Ranked? {
        var rank = Int.MAX_VALUE
        var found = ""
        var at = 0
        for (code in emoji.shortcodes) {
            val start = wordStart(code, query)
            if (start < 0) continue
            val codeRank = if (code == query) 0 else (if (start == 0) WHOLE_START else LATER_WORD) + code.length
            if (codeRank < rank) {
                rank = codeRank
                found = code
                at = start
            }
        }
        val uncommon = places[emoji] ?: NOT_COMMON
        if (found.isNotEmpty()) {
            return Ranked(if (rank == 0) 0 else uncommon * PLACE + rank, Suggestion(emoji, found, at until at + query.length))
        }
        if (emoji.words.none { wordStart(it, query) == 0 }) return null
        return Ranked(OTHER_WORD + uncommon, Suggestion(emoji, emoji.shortcodes.first(), IntRange.EMPTY))
    }

    /** Where [query] starts a word of [code] (its start, or after an underscore or hyphen); -1 where it starts none. */
    private fun wordStart(code: String, query: String): Int {
        var at = code.indexOf(query)
        while (at > 0 && code[at - 1] != '_' && code[at - 1] != '-') at = code.indexOf(query, at + 1)
        return at
    }

    companion object {
        // A shortcode's length, under 100, is added to its start's rank; a place among the common ones outweighs both.
        private const val WHOLE_START = 100
        private const val LATER_WORD = 200
        private const val PLACE = 1_000
        private const val NOT_COMMON = 1_000
        private const val OTHER_WORD = 2_000_000

        /** The most used, in the picker's mock's order. */
        private const val COMMON =
            "joy heart sob tada fire thumbsup pray eyes rocket sparkles smile thinking wave clap 100 white_check_mark " +
                "heart_eyes sweat_smile muscle ok_hand raised_hands sunglasses cry laughing wink skull tea taco star bug " +
                "warning bulb sun coffee pizza cat dog point_right zap thermometer thought_balloon three thread tent"

        /** GitHub's shortcodes (data/shortcodes.tsv). */
        val gitHub: EmojiIndex by lazy {
            EmojiIndex(
                shortcodeTable.flatMap { it.split('\n') }.map { line ->
                    val (text, codes, words) = line.split('\t')
                    Emoji(text, codes.split(' '), words.split(' ').filter { it.isNotEmpty() })
                },
                COMMON.split(' '),
            )
        }
    }
}
