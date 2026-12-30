import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType

// emoshi's native program. On Windows it types into other programs; on Linux and macOS it is the tray, the preferences,
// the updates and the picker to look at so far.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}
ditto.gradle.ComposeNativeVariants.apply(project)
ditto.gradle.SkiaWindowsRuntime.apply(project)

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("native") {
                group("posix") {
                    withLinuxX64()
                    withMacosArm64()
                }
            }
        }
    }

    mingwX64 {
        compilations.getByName("main").cinterops.create("windowsExtra")
        // emoshi.exe is the toolkit's launcher with this library and all it needs inside, as Skia is a DLL of its own.
        binaries.sharedLib(listOf(NativeBuildType.RELEASE)) { baseName = "emoshi" }
    }
    linuxX64 {
        compilations.getByName("main").cinterops.create("gio")
        binaries.executable(listOf(NativeBuildType.RELEASE)) {
            entryPoint = "com.isycat.emoshi.app.main"
            baseName = "emoshi"
            linkerOpts("-L/usr/lib/x86_64-linux-gnu", "--allow-shlib-undefined")
        }
    }
    macosArm64 {
        binaries.executable(listOf(NativeBuildType.RELEASE)) {
            entryPoint = "com.isycat.emoshi.app.main"
            baseName = "emoshi"
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":emoshi-picker"))
            implementation(libs.compose.ui)
            implementation(libs.toolkit.updates)
            implementation(libs.toolkit.files)
        }
    }
}

val distributions = layout.buildDirectory.dir("distributions")
val licences = copySpec {
    from(project(":emoshi-core").fileTree("data") { include("*-LICENSE") }) { rename { "$it.txt" } }
    from(project(":emoshi-picker").files("licenses")) { rename { "$it.txt" } }
}

/** The packaging tool of isycat's toolkit. */
val packagingTool: Configuration by configurations.creating { isCanBeConsumed = false }
dependencies { packagingTool(libs.toolkit.packaging) }

/**
 * What the program reads of its own release (Release, OwnUpdates.kt): the version, and the public half of the key its
 * updates are signed with, from -PreleaseKey. Without one it has no updates.
 */
val releaseText by tasks.registering {
    val text = "$version\n${providers.gradleProperty("releaseKey").getOrElse("")}\n"
    val file = layout.buildDirectory.file("release/release.txt")
    inputs.property("text", text)
    outputs.file(file)
    doLast { file.get().asFile.writeText(text) }
}

/** All the program needs beside it: its fonts, the licences of what it carries, and what it was released as. */
val beside = copySpec {
    from("fonts")
    from(releaseText)
    with(licences)
}

val windowsDirectory by tasks.registering(Sync::class) {
    from(tasks.named("linkReleaseSharedMingwX64")) { include("*.dll", "icudtl.dat") }
    with(beside)
    into(layout.buildDirectory.dir("program/windows"))
}

val linuxDirectory by tasks.registering(Sync::class) {
    from(tasks.named("linkReleaseExecutableLinuxX64")) {
        include("*.kexe")
        rename { "emoshi" }
        filePermissions { unix("755") }
    }
    with(beside)
    into(layout.buildDirectory.dir("program/linux"))
}

/** Writes [directory] as the one file [name], which unpacks itself into ~/.emoshi/apps and which updates take the place of. */
fun oneFile(task: String, directory: TaskProvider<Sync>, name: String, vararg options: String) = tasks.register<JavaExec>(task) {
    val from = directory.map { it.destinationDir }
    val file = distributions.map { it.file(name) }
    inputs.files(directory)
    outputs.file(file)
    classpath = packagingTool
    mainClass = "toolkit.packaging.Cli"
    args("single-file", from.get().path, file.get().asFile.path, "--product", "emoshi", "--home", ".emoshi", *options)
}

/** emoshi for Windows. */
val windowsProgram = oneFile(
    "windowsProgram", windowsDirectory, "emoshi.exe",
    "--launcher", "emoshi.dll", "--system", "windows-x86_64", "--icon", file("windows/emoshi.ico").path,
)

/** emoshi for Linux; only on Linux. */
val linuxProgram = oneFile("linuxProgram", linuxDirectory, "emoshi-linux-x64", "--launcher", "emoshi", "--system", "linux-x86_64")

/** emoshi for macOS as an app, whose fonts and licences are its resources. */
val macosApp by tasks.registering(Sync::class) {
    val number = version.toString().removeSuffix("-SNAPSHOT")
    inputs.property("number", number)
    into(layout.buildDirectory.dir("program/macos/emoshi.app/Contents"))
    from("macos") { expand("version" to number) }
    from(tasks.named("linkReleaseExecutableMacosArm64")) {
        include("*.kexe")
        rename { "emoshi" }
        into("MacOS")
    }
    into("Resources") { with(beside) }
}

/** That app in a zip. Only on a Mac: it is signed, though by nobody, as Apple silicon starts nothing unsigned. */
tasks.register<Exec>("macosZip") {
    val app = macosApp.map { it.destinationDir.parentFile }
    val zip = distributions.map { it.file("emoshi-macos-arm64.zip") }
    inputs.files(macosApp)
    outputs.file(zip)
    commandLine(
        "bash", "-ec", "codesign --force --sign - \"$1\"; codesign --verify --strict \"$1\"; rm -f \"$2\"; ditto -c -k --keepParent \"$1\" \"$2\"",
        "macosZip", app.get().path, zip.get().asFile.path,
    )
}

/** The packaging tool's jars in one directory, for .github/scripts/updates.py. */
tasks.register<Sync>("packagingToolJars") {
    from(packagingTool)
    into(layout.buildDirectory.dir("tool"))
}

/**
 * Signs a release: -Prelease has a directory for each system (windows-x64, linux-x64, macos-arm64) with its one file, and
 * gets update.json, which the program's updates read. The key is RELEASE_KEY in the environment, and goes nowhere else.
 */
tasks.register<JavaExec>("signRelease") {
    val directory = providers.gradleProperty("release").map(::File)
    val public = providers.gradleProperty("releaseKey")
    val number = version.toString()
    outputs.upToDateWhen { false }
    classpath = packagingTool
    mainClass = "toolkit.packaging.Cli"
    argumentProviders += CommandLineArgumentProvider {
        listOf("sign-release", directory.get().resolve("update.json").path, "--program", "emoshi", "--version", number, "--public", public.get()) +
            directory.get().listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }.map { "${it.name}=${it.listFiles().orEmpty().single().path}" }
    }
    doFirst { standardInput = (System.getenv("RELEASE_KEY") ?: error("No RELEASE_KEY to sign with")).byteInputStream() }
}
