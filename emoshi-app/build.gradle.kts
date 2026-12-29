import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink

// emoshi's native program. Windows is the first system it runs on; Linux and macOS have the picker's preview alone so far.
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
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("native") {
                group("preview") {
                    withLinuxX64()
                    withMacosArm64()
                }
            }
        }
    }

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
    macosArm64 {
        binaries.executable(listOf(NativeBuildType.RELEASE)) {
            entryPoint = "com.isycat.emoshi.app.main"
            baseName = "emoshi-preview"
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

val distributions = layout.buildDirectory.dir("distributions")
val licences = copySpec {
    from(project(":emoshi-core").fileTree("data") { include("*-LICENSE") }) { rename { "$it.txt" } }
    from(project(":emoshi-picker").files("licenses")) { rename { "$it.txt" } }
}

/** emoshi for Windows, with all it needs beside it. */
tasks.register<Zip>("windowsZip") {
    from(tasks.named("linkReleaseExecutableMingwX64"))
    with(licences)
    into("emoshi")
    archiveFileName = "emoshi-windows-x64.zip"
    destinationDirectory = distributions
}

/** The preview for Linux. A tar.gz, as a zip would lose the right to be run. */
tasks.register<Tar>("linuxTar") {
    from(tasks.named("linkReleaseExecutableLinuxX64")) {
        rename("(.*)\\.kexe", "$1")
        eachFile { if (name == "emoshi-preview") permissions { unix("755") } }
    }
    with(licences)
    into("emoshi-preview")
    compression = Compression.GZIP
    archiveFileName = "emoshi-preview-linux-x64.tar.gz"
    destinationDirectory = distributions
}

/** The preview for macOS as an app, whose fonts and licences are its resources. */
val macosApp by tasks.registering(Sync::class) {
    val number = version.toString().removeSuffix("-SNAPSHOT")
    inputs.property("number", number)
    into(layout.buildDirectory.dir("macos/emoshi preview.app/Contents"))
    from("macos") { expand("version" to number) }
    from(tasks.named("linkReleaseExecutableMacosArm64")) {
        include("*.kexe")
        rename("(.*)\\.kexe", "$1")
        into("MacOS")
    }
    from("fonts") { into("Resources") }
    into("Resources") { with(licences) }
}

/** That app in a zip. Only on a Mac: it is signed, though by nobody, as Apple silicon starts nothing unsigned. */
tasks.register<Exec>("macosZip") {
    val app = macosApp.map { it.destinationDir.parentFile }
    val zip = distributions.map { it.file("emoshi-preview-macos-arm64.zip") }
    inputs.files(macosApp)
    outputs.file(zip)
    commandLine(
        "bash", "-ec", "codesign --force --sign - \"$1\"; codesign --verify --strict \"$1\"; rm -f \"$2\"; ditto -c -k --keepParent \"$1\" \"$2\"",
        "macosZip", app.get().path, zip.get().asFile.path,
    )
}
