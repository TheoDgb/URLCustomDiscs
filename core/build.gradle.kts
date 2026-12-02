plugins {
    `java-library`
}

// No Minecraft here: this code is shared by the plugin and the API.
// These libraries come with Paper at runtime; the API bundles its own copy.
dependencies {
    compileOnlyApi("com.google.code.gson:gson:2.13.1")
    compileOnlyApi("org.slf4j:slf4j-api:2.0.17")
    compileOnlyApi("org.tukaani:xz:1.10")
}

// The mod modules compile these sources into their own jar (see mod/build-logic, multiloader-loader).
val coreJava by configurations.creating {
    isCanBeResolved = false
    isCanBeConsumed = true
}
val coreResources by configurations.creating {
    isCanBeResolved = false
    isCanBeConsumed = true
}
artifacts {
    add(coreJava.name, sourceSets.main.get().java.sourceDirectories.singleFile)
    add(coreResources.name, sourceSets.main.get().resources.sourceDirectories.singleFile)
}
