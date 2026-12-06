pluginManagement {
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://jitpack.io")
        maven("https://repo.extendedclip.com/releases/") {
            mavenContent { includeGroup("me.clip") }
        }
    }
}

rootProject.name = "bogusSectors"

include("common")

include("api")
include("paper")
include("velocity")
include("backend")