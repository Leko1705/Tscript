rootProject.name = "tscript-intellij-plugin"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // downloads the JDK of the toolchain (Java 21) if none is installed
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.9.0"
}

// The Tscript compiler and runtime (the repository root) are used for
// on-the-fly compiler diagnostics and are bundled to run Tscript projects.
includeBuild("..")
