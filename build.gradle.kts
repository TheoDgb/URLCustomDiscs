plugins {
    // Mod build plugins, applied in mod/fabric and mod/neoforge. Newer versions:
    // https://fabricmc.net/develop/ (Loom) and https://projects.neoforged.net/neoforged/moddevgradle
    // Minecraft 1.21.11 is obfuscated: Loom's remapping plugin (net.fabricmc.fabric-loom is for 26.1+).
    id("net.fabricmc.fabric-loom-remap") version "1.15.5" apply false
    id("net.neoforged.moddev") version "2.0.141" apply false
}

// Settings shared by every Java module. Each module applies its own plugins in its build.gradle.kts.
subprojects {
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://repo.opencollab.dev/main/") // Geyser API
    }

    plugins.withId("java") {
        extensions.configure<JavaPluginExtension> {
            toolchain.languageVersion = JavaLanguageVersion.of(25)
        }
        tasks.withType<JavaCompile>().configureEach {
            options.encoding = Charsets.UTF_8.name()
            // The mod (and core, compiled into it) runs on Minecraft 1.21.11, which uses Java 21.
            options.release = if (project.path.startsWith(":mod-") || project.path == ":core") 21 else 25
            options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-serial", "-parameters"))
        }
    }
}
