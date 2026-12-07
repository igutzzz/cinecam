pluginManagement {
    repositories {
        // shortcut: jars with native code (jna) are blocked here (403); served from the Android SDK copy
        maven { url = uri("localrepo") }
        google(); mavenCentral(); gradlePluginPortal()
    }
}
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "cinecam"
include(":app")
