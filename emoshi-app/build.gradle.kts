import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink

// emoshi's native program. Windows is the first system it runs on; Linux has the picker's preview alone so far.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}
ditto.gradle.ComposeNativeVariants.apply(project)
ditto.gradle.SkiaWindowsRuntime.apply(project)

/** The program's icon, as an object file to link. */
val windowsIcon by tasks.registering(Exec::class) {
    val source = layout.projectDirectory.dir("windows")
    val made = layout.buildDirectory.file("windows/icon.o").get().asFile
    inputs.dir(source)
    outputs.file(made)
    workingDir(source)
    // Kotlin/Native brings a Windows one, which a machine that has built nothing yet does not have: there it is the PATH's.
    val windres = if (org.gradle.internal.os.OperatingSystem.current().isWindows) {
        file(providers.systemProperty("user.home").get() + "/.konan/dependencies/msys2-mingw-w64-x86_64-2/bin/windres.exe")
            .takeIf { it.exists() }?.path ?: "windres"
    } else {
        "x86_64-w64-mingw32-windres"
    }
    commandLine(windres, "emoshi.rc", "-O", "coff", "-o", made.path)
}

kotlin {
    applyDefaultHierarchyTemplate()

    mingwX64 {
        compilations.getByName("main").cinterops.create("windowsExtra")
        binaries.executable(listOf(NativeBuildType.RELEASE)) {
            entryPoint = "com.isycat.emoshi.app.main"
            baseName = "emoshi"
            // No console window beside it.
            linkerOpts("-Wl,--subsystem,windows")
            val icon = windowsIcon.map { it.outputs.files.singleFile.path }
            linkTaskProvider.configure { inputs.files(windowsIcon) }
            linkerOpts(icon.get())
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
    from(project(":emoshi-core").fileTree("data") { include("*-LICENSE") }) { rename { "$it.txt" } }
    from(project(":emoshi-picker").files("licenses")) { rename { "$it.txt" } }
    into("emoshi")
    archiveFileName = "emoshi-windows-x64.zip"
    destinationDirectory = layout.buildDirectory.dir("distributions")
}
