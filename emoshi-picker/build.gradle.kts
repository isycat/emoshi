// The picker's interface in Compose, for emoshi's own window and for other programs' text fields.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}
ditto.gradle.ComposeNativeVariants.apply(project)
ditto.gradle.SkiaWindowsRuntime.apply(project)
publishToIsycat("emoshi picker", "An emoji picker in Compose, in the ditto and Windows 11 looks, and suggestions while typing")

kotlin {
    jvmToolchain(21)
    jvm()
    linuxX64 {
        // The tests are a program, which links the system's X11, OpenGL and fontconfig.
        binaries.all { linkerOpts("-L/usr/lib/x86_64-linux-gnu", "--allow-shlib-undefined") }
    }
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":emoshi-core"))
            api(libs.compose.foundation)
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
