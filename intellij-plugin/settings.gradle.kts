rootProject.name = "tscript-intellij-plugin"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

// The Tscript compiler and runtime (the repository root) are used for
// on-the-fly compiler diagnostics and are bundled to run Tscript projects.
includeBuild("..")
