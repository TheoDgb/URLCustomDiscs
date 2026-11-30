plugins {
    // Lets Gradle download a JDK 25 automatically if none is installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "URLCustomDiscs"

// core:   Minecraft-free code shared by the plugin and the API (pack builders, conversion, tools)
// plugin: the Paper plugin
// api:    URLCustomDiscsAPI, the hosting service used by servers in API mode
include("core", "plugin", "api")
