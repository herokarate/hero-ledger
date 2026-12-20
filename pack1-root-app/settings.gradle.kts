pluginManagement {
    repositories {
        val localMaven = System.getenv("HERO_LOCAL_MAVEN")?.let { java.io.File(it) }
        if (localMaven != null && localMaven.isDirectory) {
            maven { url = uri(localMaven) }
        } else {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        val localMaven = System.getenv("HERO_LOCAL_MAVEN")?.let { java.io.File(it) }
        if (localMaven != null && localMaven.isDirectory) {
            maven { url = uri(localMaven) }
        } else {
            google()
            mavenCentral()
        }
    }
}
rootProject.name = "HeroLedger"
include(":app", ":whisperlib")
