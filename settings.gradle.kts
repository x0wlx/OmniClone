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
        maven {
            name = "localLibxposed"
            url = uri("$rootDir/repo")
        }
        mavenLocal()
        google()
        mavenCentral()
    }
}

rootProject.name = "OmniClone"
include(":app")
