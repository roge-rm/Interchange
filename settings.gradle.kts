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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Tools for the browser build: Node.js, Yarn and Binaryen, each from its
        // release page and limited to the one tool it serves. The Kotlin plugin
        // would add these itself but project repositories are refused above
        // (see the root build.gradle.kts).
        exclusiveContent {
            forRepository {
                ivy("https://nodejs.org/dist") {
                    name = "Node.js distributions"
                    patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("org.nodejs", "node") }
        }
        exclusiveContent {
            forRepository {
                ivy("https://github.com/yarnpkg/yarn/releases/download") {
                    name = "Yarn distributions"
                    patternLayout { artifact("v[revision]/[artifact](-v[revision]).[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.yarnpkg", "yarn") }
        }
        exclusiveContent {
            forRepository {
                ivy("https://github.com/WebAssembly/binaryen/releases/download") {
                    name = "Binaryen distributions"
                    patternLayout { artifact("version_[revision]/[module]-version_[revision]-[classifier].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.github.webassembly", "binaryen") }
        }
    }
}

rootProject.name = "Interchange"
// The world and its simulation, with no UI. Deterministic, so every player in
// a game keeps the same world from the same commands. Its tests run on the JVM.
include(":sim")
// The messages players and servers send each other.
include(":net")
// The game server, used by a phone hosting a game and by the dedicated server.
include(":server")
// The dedicated server, run on its own or with docker compose.
include(":dedicated")
// Checks content packs and zips them up.
include(":packtool")

// The Docker build has no Android SDK, so it builds the server modules only.
val hasAndroidSdk = file("local.properties").exists() ||
    System.getenv("ANDROID_HOME") != null ||
    System.getenv("ANDROID_SDK_ROOT") != null

if (!providers.gradleProperty("interchange.serverOnly").isPresent) {
    include(":shared", ":desktop")
}
if (hasAndroidSdk && !providers.gradleProperty("interchange.serverOnly").isPresent) {
    // The Android app.
    include(":app")
}
