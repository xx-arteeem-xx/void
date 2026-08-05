pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "void"

// --- brought up incrementally, bottom-up (architecture 01) ---
include(":core:common")
include(":core:crypto")
include(":core:protocol")
include(":core:domain")
include(":core:keystore")
include(":core:database")
include(":core:tor")
include(":core:network")
include(":core:data")
include(":core:designsystem")
include(":feature:onboarding")
include(":feature:unlock")
include(":feature:chatlist")
include(":feature:settings")
include(":feature:chat")
include(":app")
