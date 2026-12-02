pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        exclusiveContent {
            forRepository {
                maven("https://maven.fabricmc.net") { name = "Fabric" }
            }
            filter {
                includeGroupAndSubgroups("net.fabricmc")
            }
        }
    }
}

plugins {
    // Lets Gradle download a JDK 25 automatically if none is installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "URLCustomDiscs"

// core:   Minecraft-free code shared by the plugin and the API (pack builders, conversion, tools)
// plugin: the Paper plugin
// api:    URLCustomDiscsAPI, the hosting service used by servers in API mode
include("core", "plugin", "api")

// The mod (Fabric + NeoForge), in mod/:
// mod-common:   mod code shared by both loaders (vanilla Minecraft only)
// mod-fabric:   Fabric entry point and platform code
// mod-neoforge: NeoForge entry point and platform code
includeBuild("mod/build-logic")
include("mod-common", "mod-fabric", "mod-neoforge")
project(":mod-common").projectDir = file("mod/common")
project(":mod-fabric").projectDir = file("mod/fabric")
project(":mod-neoforge").projectDir = file("mod/neoforge")
