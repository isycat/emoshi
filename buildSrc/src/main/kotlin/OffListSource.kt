import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * One of the lists in data/off as Kotlin source: an `OffList` named [list], in the order its search needs; and the titles
 * by which a site is known, where it has any.
 */
abstract class OffListSource : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val table: RegularFileProperty

    @get:Input
    abstract val list: Property<String>

    @get:OutputDirectory
    abstract val directory: DirectoryProperty

    @TaskAction
    fun write() {
        val rows = table.get().asFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        val entries = rows.map { row ->
            val (entry, why) = row
            require(row.size in 4..5 && why in WHYS && entry == entry.lowercase()) { "${table.get().asFile.name}: ${row.joinToString("\t")}" }
            entry.removeSuffix("*") to WHYS.indexOf(why)
        }
        val twice = entries.groupBy { it.first }.filterValues { it.size > 1 }.keys
        require(twice.isEmpty()) { "${table.get().asFile.name} has twice: $twice" }
        val source = buildString {
            appendLine("package com.isycat.emoshi")
            appendLine()
            appendLine("internal val ${list.get()} = OffList(")
            appendLine("    listOf(")
            // A class file holds at most 65,535 bytes in one string.
            for (part in entries.sortedBy { it.first }.chunked(1_000)) {
                appendLine("        \"${part.joinToString("") { (entry, why) -> "$entry\t$why\n" }.quoted()}\",")
            }
            appendLine("    ),")
            appendLine(")")
            val titles = rows.filter { it.size == 5 }.flatMap { row -> row[4].split(';').map { it.lowercase() to row[0] } }
            if (titles.isNotEmpty()) {
                appendLine()
                appendLine("internal val ${list.get()}Titled: Map<String, String> = mapOf(")
                for ((title, site) in titles) appendLine("    \"${title.quoted()}\" to \"$site\",")
                appendLine(")")
            }
        }
        val name = list.get().replaceFirstChar(Char::uppercase)
        directory.file("$name.kt").get().asFile.writeText(source)
    }

    private fun String.quoted() = replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\t", "\\t").replace("\n", "\\n")

    private companion object {
        /** In the order of `Off`. */
        val WHYS = listOf("picker", "terminal", "code", "remote", "game", "password", "ai")
    }
}
