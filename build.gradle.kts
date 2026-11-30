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
            options.release = 25
            options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-serial", "-parameters"))
        }
    }
}
