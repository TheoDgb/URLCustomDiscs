plugins {
    // Mod build plugins, applied in mod/fabric and mod/neoforge. Newer versions:
    // https://fabricmc.net/develop/ (Loom) and https://projects.neoforged.net/neoforged/moddevgradle
    id("net.fabricmc.fabric-loom") version "1.19-SNAPSHOT" apply false
    id("net.neoforged.moddev") version "2.0.150" apply false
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
            // The plugin (and core, which it ships) also runs on Paper 1.21.6 to 1.21.11, which use Java 21.
            // The mod only targets Minecraft 26.x, which needs Java 25.
            options.release = if (project.path.startsWith(":mod-")) 25 else 21
            options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-serial", "-parameters"))
        }
    }
}
