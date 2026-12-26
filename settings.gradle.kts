@file:Suppress("UnstableApiUsage")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("build-logic")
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
        // N9: scope the JetBrains Compose dev repo to org.jetbrains.* so pre-release artifacts
        // here can't shadow arbitrary groups (e.g. androidx/com.google) resolved from stable repos.
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev") {
            content { includeGroupByRegex("org\\.jetbrains.*") }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        // N9: scope these repos to the groups they legitimately serve so neither the JetBrains
        // Compose dev channel nor JogAmp can shadow unrelated groups from the stable repos.
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev") {
            content { includeGroupByRegex("org\\.jetbrains.*") }
        }
        // Desktop WebView (KCEF) requires JogAmp Maven
        maven("https://jogamp.org/deployment/maven") {
            content { includeGroupByRegex("org\\.jogamp.*") }
        }
    }
}

rootProject.name = "onvo"

include(":core")
include(":domain")
include(":data")
include(":platform")
include(":mvi")
include(":design")
include(":navigation")
include(":play")
include(":upload")
include(":testkit")

// Interface parts that several features draw. A feature never depends on another feature.
include(":shared:cards")
include(":shared:people")
include(":shared:posts")
include(":shared:tools")

include(":feature:auth")
include(":feature:home")
include(":feature:thread")
include(":feature:compose")
include(":feature:stories")
include(":feature:games")
include(":feature:rooms")
include(":feature:player")
include(":feature:inbox")
include(":feature:chat")
include(":feature:questions")
include(":feature:people")
include(":feature:profile")
include(":feature:notifications")
include(":feature:studio")
include(":feature:projects")
include(":feature:agents")
include(":feature:settings")
include(":feature:membership")
include(":feature:share")
include(":feature:search")
include(":feature:extras")

include(":composeApp")

// The design system on a device. Never ships.
include(":gallery")
