pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "stashista"

include(
    ":app",
    ":benchmark",
    ":core:model",
    ":core:data",
    ":core:domain",
    ":core:ai",
    ":core:share",
    ":core:security",
    ":core:designsystem",
    ":core:ui",
    ":feature:home",
    ":feature:products",
    ":feature:websites",
    ":feature:folders",
    ":feature:profiles",
    ":feature:browser",
    ":feature:cart",
    ":feature:settings",
    ":feature:videos",
    ":feature:add",
    ":feature:you",
)
