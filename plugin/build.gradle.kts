plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

val paperApiVersion: String by project
val runServerVersion: String by project

base {
    archivesName = "URLCustomDiscs"
}

dependencies {
    // Our shared code, copied into the plugin jar by shadowJar.
    implementation(project(":core"))
    compileOnly("io.papermc.paper:paper-api:$paperApiVersion")
    // Downloaded by Paper at runtime (see URLCustomDiscsLoader), so compile-only here.
    compileOnly("org.tukaani:xz:1.10")
    // Optional: only used when Geyser runs on the same server.
    compileOnly("org.geysermc.geyser:api:2.9.0-SNAPSHOT")
}

tasks {
    // The plugin jar = plugin + core. Paper already provides Gson and SLF4J, the loader downloads XZ.
    shadowJar {
        archiveClassifier = ""
    }
    jar {
        // Only shadowJar's output is a usable plugin.
        // Kept out of build/libs, so that build/libs only holds the jar to use.
        archiveClassifier = "plain"
        destinationDirectory = layout.buildDirectory.dir("plain-jar")
    }

    processResources {
        filteringCharset = Charsets.UTF_8.name()
        val props = mapOf("version" to project.version.toString())
        inputs.properties(props)
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
    }

    runServer {
        minecraftVersion(runServerVersion)
        // Same test server folder as before the split into modules.
        runDirectory = rootProject.layout.projectDirectory.dir("run")
        jvmArgs("-Xms2G", "-Xmx2G", "-Dcom.mojang.eula.agree=true")
        // Paper 1.21 to 1.21.5 run on Java 21: on Java 25, the spark profiler they bundle crashes the JVM.
        javaLauncher = project.extensions.getByType<JavaToolchainService>().launcherFor { languageVersion = JavaLanguageVersion.of(21) }
        // Bedrock test players (Geyser + Floodgate), downloaded into run/plugins
        downloadPlugins {
            url("https://download.geysermc.org/v2/projects/geyser/versions/latest/builds/latest/downloads/spigot")
            url("https://download.geysermc.org/v2/projects/floodgate/versions/latest/builds/latest/downloads/spigot")
        }
    }
}
