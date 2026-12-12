pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Robolectric only from Google's mirror of Maven Central (the same artifacts): Central
        // rate-limits (HTTP 429) downloads of Robolectric's ~200 MB framework jar.
        exclusiveContent {
            forRepository { maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "CentralGoogleMirror" } }
            filter { includeGroup("org.robolectric") }
        }
        mavenCentral()
    }
}
rootProject.name = "reeltinee-android"
include(":app")
