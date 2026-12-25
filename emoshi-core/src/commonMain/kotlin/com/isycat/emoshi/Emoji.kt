package com.isycat.emoshi

/** Unicode's groups of emoji, in its order, which the table counts them by. */
enum class EmojiGroup {
    SmileysAndEmotion, PeopleAndBody, AnimalsAndNature, FoodAndDrink, TravelAndPlaces, Activities, Objects, Symbols, Flags
}

/** A colour for the hands and people that take one; [modifier] is the character that asks for it. */
enum class SkinTone(val modifier: String) {
    Default(""),
    Light("\uD83C\uDFFB"),
    MediumLight("\uD83C\uDFFC"),
    Medium("\uD83C\uDFFD"),
    MediumDark("\uD83C\uDFFE"),
    Dark("\uD83C\uDFFF"),
}

/**
 * An emoji with its [shortcodes], the first its usual one. A person's own shortcut is one too: its [text] is what they
 * chose, and it has no [group].
 */
class Emoji(
    val text: String,
    val shortcodes: List<String>,
    val group: EmojiGroup? = null,
    val takesTone: Boolean = false,
    /** Whether it is newer than Emoji 15.0, so that a system's font may have no picture of it yet. */
    val isNew: Boolean = false,
) {
    /** The shortcodes with underscores for hyphens, as they are searched. */
    internal val plainShortcodes = shortcodes.map { it.replace('-', '_') }

    /** Whether it is the flag of a country or a part of one, which Windows' own emoji font has no pictures of. */
    val isPlaceFlag: Boolean = text.length >= 4 && text[0] == '\uD83C' && text[1] in '\uDDE6'..'\uDDFF' || TAG_G in text

    /** The emoji in [tone], where it takes one. The tone follows the first character, in place of its picture selector. */
    fun toned(tone: SkinTone): String {
        if (!takesTone || tone == SkinTone.Default) return text
        val first = if (text[0].isHighSurrogate()) 2 else 1
        return text.substring(0, first) + tone.modifier + text.substring(first).removePrefix(PICTURE_SELECTOR)
    }

    override fun toString() = ":${shortcodes.first()}:"

    private companion object {
        /** The tag letter that starts the flags of England, Scotland and Wales, after a black flag. */
        const val TAG_G = "\uDB40\uDC67"
        const val PICTURE_SELECTOR = "\uFE0F"
    }
}

/** What is offered for [shortcode], in which the query stands at [match]: an [emoji], or else a [command]. */
class Suggestion private constructor(val emoji: Emoji?, val command: Command?, val shortcode: String, val match: IntRange) {
    constructor(emoji: Emoji, shortcode: String, match: IntRange) : this(emoji, null, shortcode, match)
    constructor(command: Command, shortcode: String, match: IntRange) : this(null, command, shortcode, match)
}

/** What can be asked of emoshi itself where an emoji is typed; nothing is written for it. */
enum class Command(vararg val shortcodes: String) {
    /** Stays off in the program in front, or on the site it shows, from now on. */
    Ignore("ignore"),
    Preferences("preferences", "settings");

    companion object {
        private const val SHORTEST_QUERY = 3

        fun named(shortcode: String): Command? = entries.find { shortcode in it.shortcodes }

        /** Those with a shortcode that starts with [query], once it is long enough to be meant. */
        fun search(query: String): List<Suggestion> = if (query.length < SHORTEST_QUERY) emptyList() else entries.mapNotNull { command ->
            command.shortcodes.find { it.startsWith(query) }?.let { Suggestion(command, it, query.indices) }
        }
    }
}

/** Whose names the emoji go by. */
enum class NameSource { GitHub, Slack, Discord, Unicode }

/** A shortcut of the person's own: [text], an emoji or any words, for :[name]:. */
data class OwnShortcut(val name: String, val text: String) {
    companion object {
        /** [name] as a shortcode may be written; empty where nothing of it can. */
        fun nameOf(name: String): String =
            name.trim().lowercase().replace(Regex("[^a-z0-9_+-]+"), "_").trim('_')
    }
}
