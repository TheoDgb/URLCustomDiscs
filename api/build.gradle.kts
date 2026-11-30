plugins {
    application
    id("com.gradleup.shadow") version "9.6.1"
}

base {
    archivesName = "URLCustomDiscsAPI"
}

dependencies {
    implementation(project(":core"))
    // core only compiles against these: the API is a standalone program, so it ships them.
    implementation("com.google.code.gson:gson:2.13.1")
    implementation("org.slf4j:slf4j-api:2.0.17")
    implementation("org.slf4j:slf4j-simple:2.0.17")
    implementation("org.tukaani:xz:1.10")
    implementation("org.xerial:sqlite-jdbc:3.53.2.0")
}

application {
    mainClass = "com.urlcustomdiscs.api.ApiMain"
}

tasks {
    shadowJar {
        archiveClassifier = ""
        // sqlite-jdbc registers its JDBC driver through META-INF/services.
        mergeServiceFiles()
        manifest {
            attributes(
                "Implementation-Version" to project.version.toString(),
                // sqlite-jdbc loads a native library: allowed explicitly, without a warning.
                "Enable-Native-Access" to "ALL-UNNAMED",
            )
        }
    }

    jar {
        // Only shadowJar's output can run on its own.
        // Kept out of build/libs, so that build/libs only holds the jar to use.
        archiveClassifier = "plain"
        destinationDirectory = layout.buildDirectory.dir("plain-jar")
    }

    // ./gradlew :api:run starts the API locally, with its files in api/run/
    named<JavaExec>("run") {
        val runDir = layout.projectDirectory.dir("run")
        workingDir = runDir.asFile
        doFirst { runDir.asFile.mkdirs() }
        jvmArgs("--enable-native-access=ALL-UNNAMED")
    }
}
