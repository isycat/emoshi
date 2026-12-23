rootProject.name = "emoshi"

dependencyResolutionManagement {
    repositories {
        // Compose's AndroidX libraries are published only to Google's repository.
        exclusiveContent {
            forRepository { google() }
            filter { includeGroupByRegex("""androidx\..*""") }
        }
        // isycat's libraries, Compose for native Windows and Linux among them, from isycat's repository alone.
        exclusiveContent {
            forRepository { maven("https://repo.isycat.com") }
            filter { includeGroupAndSubgroups("com.isycat") }
        }
        // Google's mirror of Maven Central first: Central answers many requests at once with 429.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

include(":emoshi-core")
include(":emoshi-picker")
include(":emoshi-app")
