plugins { `kotlin-dsl` }

repositories {
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    gradlePluginPortal()
}

dependencies {
    implementation(libs.kotlin.gradle)
    implementation(libs.compose.compiler.gradle)
}
