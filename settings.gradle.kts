pluginManagement {
    repositories {
        google()
        // Google's mirror of Maven Central first: CI runners get HTTP 429 from
        // repo.maven.apache.org under load, and that used to fail the whole build.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "GoldIntel"
include(":app")
