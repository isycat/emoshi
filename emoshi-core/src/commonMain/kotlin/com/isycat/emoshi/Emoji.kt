package com.isycat.emoshi

/** An emoji with its [shortcodes], the first its usual one. */
class Emoji(val text: String, val shortcodes: List<String>) {
    /** The shortcodes with underscores for hyphens, as they are searched. */
    internal val plainShortcodes = shortcodes.map { it.replace('-', '_') }

    /** Whether it is the flag of a country or a part of one, which Windows' own emoji font has no pictures of. */
    val isPlaceFlag: Boolean = text.length >= 4 && text[0] == '\uD83C' && text[1] in '\uDDE6'..'\uDDFF' || TAG_G in text

    override fun toString() = ":${shortcodes.first()}:"

    private companion object {
        /** The tag letter that starts the flags of England, Scotland and Wales, after a black flag. */
        const val TAG_G = "\uDB40\uDC67"
    }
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

    /** The emoji [shortcode] names; an underscore stands for a hyphen too, as in flag_gb. */
    fun named(shortcode: String): Emoji? = byShortcode[shortcode] ?: byShortcode[shortcode.replace('_', '-')]

    /**
     * At most [limit] emoji for [query], each once, best first: the shortcode itself, then those with a word of a
     * shortcode that starts with it (the common ones first, then whole starts, then the shortest), then
     * those it ends after a hyphen.
     */
    fun search(query: String, limit: Int): List<Suggestion> {
        if (query.isEmpty()) return emptyList()
        val ranked = ArrayList<Ranked>()
        val plain = query.replace('-', '_')
        for (each in emoji) best(each, plain)?.let(ranked::add)
        ranked.sortBy { it.rank }
        return ranked.take(limit).map { it.suggestion }
    }

    private class Ranked(val rank: Int, val suggestion: Suggestion)

    private fun best(emoji: Emoji, query: String): Ranked? {
        var rank = Int.MAX_VALUE
        var found = ""
        var at = 0
        for ((place, code) in emoji.plainShortcodes.withIndex()) {
            val shortcode = emoji.shortcodes[place]
            val start = start(shortcode, code, query)
            val codeRank = when {
                start < 0 -> continue
                code == query -> EXACT
                start == 0 -> WHOLE_START
                shortcode[start - 1] == '_' -> LATER_WORD
                else -> ENDING
            }
            // Of an emoji's shortcodes that match as well, the first is the most usual.
            if (codeRank < rank) {
                rank = codeRank
                found = shortcode
                at = start
            }
        }
        if (found.isEmpty()) return null
        if (rank != EXACT) rank += (places[emoji] ?: NOT_COMMON) * PLACE + found.length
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
        private const val ENDING = 2_000_000
        private const val PLACE = 1_000
        private const val NOT_COMMON = 1_000

        /** The most used, in the picker's mock's order. */
        private const val COMMON =
            "joy heart sob tada fire thumbsup pray eyes rocket sparkles smile thinking wave clap 100 white_check_mark " +
                "heart_eyes sweat_smile muscle ok_hand raised_hands sunglasses cry laughing wink skull tea taco star bug " +
                "warning bulb sun coffee pizza cat dog point_right zap thermometer thought_balloon three thread tent"

        /** GitHub's and Slack's shortcodes (data/shortcodes.tsv). */
        val standard: EmojiIndex by lazy {
            EmojiIndex(
                shortcodeTable.flatMap { it.split('\n') }.map { line ->
                    val (text, codes) = line.split('\t')
                    Emoji(text, codes.split(' '))
                },
                COMMON.split(' '),
            )
        }
    }
}
