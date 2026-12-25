package com.isycat.emoshi

/**
 * The program in front: [name] as people know it, "Notepad"; [file] its file's, "notepad.exe", or on macOS its bundle's
 * identifier, "com.apple.TextEdit".
 */
data class Program(val name: String, val file: String) {
    /** Whether [entry] of a list means it. */
    fun isNamed(entry: String): Boolean =
        entry.equals(name, ignoreCase = true) || entry.equals(file, ignoreCase = true) ||
            entry.equals(file.substringBeforeLast('.'), ignoreCase = true)
}

/** Where emoshi works. Each list holds programs' names, sites' addresses, and in quotes the titles of pages without one. */
data class Where(
    /** Everywhere but in [never]; else only in [only]. */
    val everywhere: Boolean = true,
    /** Whether to stay off where there is a picker already. AI chats, terminals, games and the like are off without it too. */
    val dodges: Boolean = true,
    val never: List<String> = emptyList(),
    /** Where emoshi works although it would stay off by itself. */
    val always: List<String> = emptyList(),
    val only: List<String> = emptyList(),
) {
    /**
     * Whether emoshi works in [program], at [site] (a host, "app.slack.com") where the program shows one, or on the page
     * titled [page] where it is a browser that shows none.
     */
    fun worksIn(program: Program, site: String?, page: String? = null): Boolean {
        fun List<String>.has() = any {
            if (isPage(it)) it.equals(page?.let(::entryOf), ignoreCase = true) else if (isSite(it)) site != null && isAt(site, it) else program.isNamed(it)
        }
        if (!everywhere) return only.has()
        if (never.has()) return false
        if (always.has()) return true
        val off = if (site != null) sitesOff.whyAt(site.lowercase()) else programsOff.why(program.file.lowercase())
        return off == null || off == Off.Picker && !dodges
    }

    /** Whether the answer in a browser depends on the site it shows. */
    fun asksForSite(): Boolean = everywhere || only.any(::isSite)

    /** Whether the person listed any site. */
    val namesSites: Boolean get() = (if (everywhere) never + always else only).any(::isSite)

    /** Turned off in [entry], a program's name, a site or a page. */
    fun without(entry: String): Where = when {
        everywhere -> copy(never = never.filter { it != entry } + entry, always = always.filter { it != entry })
        else -> copy(only = only.filterNot { it.equals(entry, ignoreCase = true) || isSite(it) && isSite(entry) && isAt(entry, it) })
    }

    companion object {
        private val site = Regex("[^ ]+\\.[a-z]{2,}", RegexOption.IGNORE_CASE)

        /** Whether [entry] is a site's address rather than a program's name. */
        fun isSite(entry: String): Boolean = !isPage(entry) && site.matches(entry) && !entry.endsWith(".exe", ignoreCase = true)

        private fun isPage(entry: String) = entry.length > 2 && entry.startsWith('"') && entry.endsWith('"')

        /** The page titled [title] as the lists hold it. */
        fun entryOf(title: String): String = "\"$title\""

        /** The page's own title in a browser's window [title], without the browser's name; null where it has none. */
        fun pageTitled(title: String): String? {
            val ours = title.replace(EDGE, "")
            val name = if (ours != title) ours else ours.substring(0, TITLE_PARTS.findAll(ours).lastOrNull()?.range?.first ?: return null)
            return name.trim().replace(UNREAD, "").takeIf { it.isNotEmpty() }
        }

        /** Whether [host] is [site] or a part of it. */
        internal fun isAt(host: String, site: String): Boolean =
            host.equals(site, ignoreCase = true) || host.endsWith(".$site", ignoreCase = true)

        /** The host in what a browser's address bar shows, which may leave out the scheme; null where it shows no site. */
        fun hostOf(address: String): String? {
            val rest = address.trim().substringAfter("://", address.trim())
            if (rest.isEmpty() || rest.any(Char::isWhitespace)) return null
            val host = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@').substringBefore(':')
            return host.lowercase().removePrefix("www.").takeIf { '.' in it && !it.startsWith('.') && !it.endsWith('.') }
        }

        /** Browsers, by their files: what they show is a site's, not their own. */
        val BROWSERS = setOf(
            "chrome.exe", "msedge.exe", "firefox.exe", "brave.exe", "opera.exe", "vivaldi.exe", "arc.exe", "chromium.exe",
            "librewolf.exe", "waterfox.exe", "zen.exe", "floorp.exe", "thorium.exe",
        )

        /** Those of [BROWSERS] made from Firefox. */
        val FIREFOXES = setOf("firefox.exe", "librewolf.exe", "waterfox.exe", "zen.exe", "floorp.exe")

        /** The site emoshi stays off on that a browser's window [title] names; null where it names none. */
        fun siteTitled(title: String): String? {
            // "general - Acme - Slack - Mozilla Firefox", "(3) Discord | #general | Acme"
            val parts = title.split(TITLE_PARTS).map { it.trim().replace(UNREAD, "").lowercase() }
            return parts.asReversed().firstNotNullOfOrNull(sitesOffTitled::get)
        }

        private val TITLE_PARTS = Regex(" [-–—|/·•] ")
        /** "News and 3 more pages - Personal - Microsoft Edge", its name with a character that does not show. */
        private val EDGE = Regex("( and \\d+ more pages?)?( - [^-]+)? - Microsoft\\W+Edge$")
        private val UNREAD = Regex("^\\(\\d+\\+?\\) *")
    }
}
