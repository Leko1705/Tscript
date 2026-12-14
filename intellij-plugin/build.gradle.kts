import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("java")
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    // Tscript compiler + runtime from the repository root (composite build, see settings.gradle.kts)
    implementation("com.tscript:Tscript9-with-JIT:1.0-SNAPSHOT")
    // tscript.toml (also a dependency of the runtime)
    implementation("org.tomlj:tomlj:1.1.1")

    testImplementation("junit:junit:4.13.2")
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine:5.10.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.0")

    intellijPlatform {
        intellijIdeaCommunity(providers.gradleProperty("platformVersion"))
        // tscript.toml: the TOML support and JSON schemas of the IDE
        bundledPlugins("org.toml.lang", "com.intellij.modules.json")
        testFramework(TestFrameworkType.Platform)
    }
}

intellijPlatform {
    pluginConfiguration {
        id = "com.tscript.lang"
        name = providers.gradleProperty("pluginName")
        version = providers.gradleProperty("pluginVersion")
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = provider { null }
        }
    }
    pluginVerification {
        ides {
            // the lowest supported version and the newest release
            create(IntelliJPlatformType.IntellijIdeaCommunity, providers.gradleProperty("platformVersion"))
            create(IntelliJPlatformType.IntellijIdea, "2026.3.1")
        }
    }
    buildSearchableOptions = false
    instrumentCode = false
}

// The Tscript Development Kit of the repository is bundled with the plugin (as resources under
// 'tdk/', with a list of its files in 'tdk/files.txt'): new projects use it without a copy of their own.
val tdkSource = layout.projectDirectory.dir("../tdk")
val generateTdkIndex by tasks.registering {
    val output = layout.buildDirectory.dir("generated/tdk")
    inputs.dir(tdkSource)
    outputs.dir(output)
    doLast {
        val root = tdkSource.asFile
        val files = root.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
        val index = output.get().file("tdk/files.txt").asFile
        index.parentFile.mkdirs()
        index.writeText(files.joinToString("\n", postfix = "\n"))
    }
}

tasks {
    processResources {
        from(tdkSource) { into("tdk") }
        from(generateTdkIndex)
    }
    test {
        useJUnitPlatform()
    }
}

// the sources are UTF-8, whatever the encoding of the system
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
