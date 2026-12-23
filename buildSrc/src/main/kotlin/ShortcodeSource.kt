import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** The shortcode table as Kotlin source, so that a program carries it without a file beside it. */
abstract class ShortcodeSource : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val table: RegularFileProperty

    @get:OutputDirectory
    abstract val directory: DirectoryProperty

    @TaskAction
    fun write() {
        // A class file holds at most 65,535 bytes in one string, so the table goes in as parts.
        // A comment is "# ": the keycap emoji "#" starts a line too.
        val parts = table.get().asFile.readLines().filter { it.isNotBlank() && !it.startsWith("# ") }.chunked(500)
        val source = buildString {
            appendLine("package com.isycat.emoshi")
            appendLine()
            appendLine("internal val shortcodeTable: List<String> = listOf(")
            for (part in parts) {
                append("    \"")
                append(part.joinToString("\\n") { it.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\t", "\\t") })
                appendLine("\",")
            }
            appendLine(")")
        }
        directory.file("ShortcodeTable.kt").get().asFile.writeText(source)
    }
}
