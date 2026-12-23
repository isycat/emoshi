// The picker's interface in Compose, for emoshi's own window and for other programs' text fields.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}
ditto.gradle.ComposeNativeVariants.apply(project)

kotlin {
    jvmToolchain(21)
    jvm()
    linuxX64()
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":emoshi-core"))
            api(libs.compose.foundation)
        }
    }
}
