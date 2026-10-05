// ANKA Browser (GeckoView) — Gradle ayarları
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        // GeckoView yalnızca Mozilla'nın Maven deposunda yayınlanır.
        maven { url = uri("https://maven.mozilla.org/maven2/") }
    }
}
rootProject.name = "anka-gecko"
include(":app")
