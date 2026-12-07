pluginManagement {
    repositories {
        google()
        mavenLocal()
        mavenCentral()
        maven(url = "https://gitlab.com/api/v4/projects/18497829/packages/maven")
        maven(url = "https://jitpack.io")
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenLocal()
        mavenCentral()
        maven(url = "https://gitlab.com/api/v4/projects/18497829/packages/maven")
        maven(url = "https://jitpack.io")
    }
}

rootProject.name = "LesonOS-Launcher-Mobile"
include(":app")
