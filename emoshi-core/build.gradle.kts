// Shortcodes, their search and the ":" matcher: no interface and no system calls.
plugins { kotlin("multiplatform") }

val shortcodeSource by tasks.registering(ShortcodeSource::class) {
    table.set(layout.projectDirectory.file("data/shortcodes.tsv"))
    directory.set(layout.buildDirectory.dir("generated/shortcodes"))
}

kotlin {
    jvmToolchain(21)
    jvm()
    linuxX64()
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain { kotlin.srcDir(shortcodeSource) }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
