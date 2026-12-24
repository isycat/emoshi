// Shortcodes, their search and the ":" matcher: no interface and no system calls.
plugins { kotlin("multiplatform") }
publishToIsycat("emoshi core", "Emoji by their :shortcodes:, for a picker or a text field of any app")

val shortcodeSource by tasks.registering(ShortcodeSource::class) {
    table.set(layout.projectDirectory.file("data/shortcodes.tsv"))
    directory.set(layout.buildDirectory.dir("generated/shortcodes"))
}

/** Where emoshi stays off from the start: a table for sites and one for each system's programs, which only it carries. */
fun offList(file: String, name: String) = tasks.register<OffListSource>("${name}Source") {
    table.set(layout.projectDirectory.file("data/off/$file.tsv"))
    list.set(name)
    directory.set(layout.buildDirectory.dir("generated/$name"))
}
val sitesOff = offList("sites", "sitesOff")
val windowsOff = offList("windows", "windowsOff")
val macOff = offList("mac", "macOff")
val linuxOff = offList("linux", "linuxOff")

kotlin {
    jvmToolchain(21)
    jvm()
    linuxX64()
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain {
            kotlin.srcDir(shortcodeSource)
            kotlin.srcDir(sitesOff)
        }
        jvmMain {
            kotlin.srcDir(windowsOff)
            kotlin.srcDir(macOff)
            kotlin.srcDir(linuxOff)
        }
        mingwX64Main { kotlin.srcDir(windowsOff) }
        macosArm64Main { kotlin.srcDir(macOff) }
        linuxX64Main { kotlin.srcDir(linuxOff) }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
