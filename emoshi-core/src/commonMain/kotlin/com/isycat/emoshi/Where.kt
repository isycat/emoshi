package com.isycat.emoshi

/** The program in front: [name] as people know it, "Notepad"; [file] its file's, "notepad.exe". */
data class Program(val name: String, val file: String) {
    /** Whether [entry] of a list means it. */
    fun isNamed(entry: String): Boolean =
        entry.equals(name, ignoreCase = true) || entry.equals(file, ignoreCase = true) ||
            entry.equals(file.substringBeforeLast('.'), ignoreCase = true)
}

/** Where emoshi works. Each list holds programs' names and sites' addresses. */
data class Where(
    /** Everywhere but in [never]; else only in [only]. */
    val everywhere: Boolean = true,
    /** Whether to stay off where there is a picker already, but in [always]. */
    val dodges: Boolean = true,
    val never: List<String> = emptyList(),
    val always: List<String> = emptyList(),
    val only: List<String> = emptyList(),
) {
    /** Whether emoshi works in [program], at [site] (a host, "app.slack.com") where the program shows one. */
    fun worksIn(program: Program, site: String?): Boolean {
        fun List<String>.has() = any { if (isSite(it)) site != null && isAt(site, it) else program.isNamed(it) }
        if (!everywhere) return only.has()
        if (never.has()) return false
        if (!dodges || always.has()) return true
        return if (site != null) SITES_WITH_PICKERS.none { isAt(site, it) } else program.file.lowercase() !in PROGRAMS_WITH_PICKERS
    }

    /** Whether the answer in a browser depends on the site it shows. */
    fun asksForSite(): Boolean = if (everywhere) dodges || never.any(::isSite) else only.any(::isSite)

    /** Turned off in [entry], a program's name or a site. */
    fun without(entry: String): Where = when {
        everywhere -> copy(never = never.filter { it != entry } + entry, always = always.filter { it != entry })
        else -> copy(only = only.filterNot { it.equals(entry, ignoreCase = true) })
    }

    companion object {
        private val site = Regex("[^ ]+\\.[a-z]{2,}", RegexOption.IGNORE_CASE)

        /** Whether [entry] is a site's address rather than a program's name. */
        fun isSite(entry: String): Boolean = site.matches(entry) && !entry.endsWith(".exe", ignoreCase = true)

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

        /** Programs that offer emoji themselves. */
        internal val PROGRAMS_WITH_PICKERS = setOf(
            "slack.exe", "discord.exe", "discordptb.exe", "discordcanary.exe", "vesktop.exe", "ms-teams.exe", "teams.exe",
            "telegram.exe", "whatsapp.exe", "whatsapp.root.exe", "element.exe", "signal.exe", "notion.exe", "zulip.exe",
            "mattermost.exe", "linear.exe", "clickup.exe", "messenger.exe", "beeper.exe", "caprine.exe",
        )

        /** Sites that offer emoji themselves. */
        internal val SITES_WITH_PICKERS = setOf(
            "slack.com", "discord.com", "teams.microsoft.com", "teams.live.com", "teams.cloud.microsoft", "web.telegram.org",
            "web.whatsapp.com", "messenger.com", "facebook.com", "instagram.com", "x.com", "twitter.com", "bsky.app",
            "linkedin.com", "reddit.com", "youtube.com", "tiktok.com", "github.com", "gitlab.com", "bitbucket.org",
            "notion.so", "notion.com", "linear.app", "clickup.com", "asana.com", "trello.com", "atlassian.net", "monday.com",
            "mail.google.com", "chat.google.com", "docs.google.com", "outlook.live.com", "outlook.office.com",
            "outlook.cloud.microsoft", "app.element.io", "zulipchat.com", "mattermost.com",
        )
    }
}
