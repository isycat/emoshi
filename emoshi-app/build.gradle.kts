import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink

// emoshi's native program. Windows is the first system it runs on; Linux has the picker's preview alone so far.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}
ditto.gradle.ComposeNativeVariants.apply(project)
ditto.gradle.SkiaWindowsRuntime.apply(project)

kotlin {
    applyDefaultHierarchyTemplate()

    mingwX64 {
        compilations.getByName("main").cinterops.create("windowsExtra")
        binaries.executable(listOf(NativeBuildType.RELEASE)) {
            entryPoint = "com.isycat.emoshi.app.main"
            baseName = "emoshi"
            // No console window beside it.
            linkerOpts("-Wl,--subsystem,windows")
        }
    }
    linuxX64 {
        binaries.executable(listOf(NativeBuildType.RELEASE)) {
            entryPoint = "com.isycat.emoshi.app.main"
            baseName = "emoshi-preview"
            linkerOpts("-L/usr/lib/x86_64-linux-gnu", "--allow-shlib-undefined")
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":emoshi-picker"))
            implementation(libs.compose.ui)
        }
    }
}

// The font goes beside the program, which reads it from there.
tasks.withType<KotlinNativeLink>().configureEach {
    val fonts = fileTree("fonts")
    val program = destinationDirectory
    inputs.files(fonts)
    doLast { for (font in fonts) font.copyTo(program.get().file(font.name).asFile, overwrite = true) }
}

/** emoshi for Windows, with all it needs beside it. */
tasks.register<Zip>("windowsZip") {
    from(tasks.named("linkReleaseExecutableMingwX64"))
    from(project(":emoshi-core").files("data/gemoji-LICENSE", "data/emoji-data-LICENSE")) { rename { "$it.txt" } }
    into("emoshi")
    archiveFileName = "emoshi-windows-x64.zip"
    destinationDirectory = layout.buildDirectory.dir("distributions")
}
