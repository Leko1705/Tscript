plugins {
    application
    id("java")
}

group = "com.tscript"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}


dependencies {
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    implementation("info.picocli:picocli:4.7.6")
    implementation("org.ow2.asm:asm:6.0")
    implementation("org.ow2.asm:asm-util:6.0")
}

tasks.test {
    useJUnitPlatform()
    // canvas and turtle are not shown in windows during the tests
    systemProperty("java.awt.headless", "true")
}

application {
    mainClass.set("com.tscript.cli.tscript")
    // Tscript strings are unicode: print them as UTF-8 independent of the platform's locale
    applicationDefaultJvmArgs = listOf("-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
}

tasks.jar {
    manifest {
        attributes["Main-Class"] = application.mainClass.get()
    }
}

tasks.named<JavaExec>("run") {
    standardInput = System.`in`
}
// ------------------------------------------------------------------ the builtin modules (tdk)

// The builtin modules in 'tdk/' are packed into the runtime (resources under 'tscript/tdk/',
// listed in 'tscript/tdk/files.txt'): 'tscript install' installs them as $TSCRIPT_HOME/lib, and a
// runtime that is not installed uses them directly.
val tdkSource = layout.projectDirectory.dir("tdk")
val generateTdkResources by tasks.registering {
    val output = layout.buildDirectory.dir("generated/tdk-resources")
    inputs.dir(tdkSource)
    outputs.dir(output)
    doLast {
        val root = tdkSource.asFile
        val target = output.get().dir("tscript/tdk").asFile
        target.deleteRecursively()
        val files = root.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
        for (file in files) root.resolve(file).copyTo(target.resolve(file), overwrite = true)
        target.resolve("files.txt").writeText(files.joinToString("\n", postfix = "\n"))
    }
}
sourceSets.main {
    resources.srcDir(generateTdkResources)
}

// ------------------------------------------------------------------ installation

// The runtime with all its dependencies in one jar: 'java -jar build/libs/tscript.jar install'.
val tscriptJar by tasks.registering(Jar::class) {
    group = "distribution"
    description = "Builds build/libs/tscript.jar, the runtime with its dependencies (java -jar tscript.jar install)."
    archiveFileName.set("tscript.jar")
    manifest {
        attributes["Main-Class"] = application.mainClass.get()
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().filter { it.name.endsWith(".jar") }.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF", "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA", "META-INF/*.EC", "module-info.class",
            "META-INF/versions/*/module-info.class")
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

// Installs the runtime and the builtin modules of this repository into the Tscript home
// (-PtscriptHome=<dir>, else TSCRIPT_HOME, else ~/.tscript), the same as 'tscript install'.
tasks.register<JavaExec>("installTscript") {
    group = "distribution"
    description = "Installs the runtime and the builtin modules (tdk/) into the Tscript home (default ~/.tscript)."
    dependsOn(tscriptJar)
    classpath = files(tscriptJar)
    mainClass.set(application.mainClass.get())
    val home = providers.gradleProperty("tscriptHome")
    argumentProviders.add(CommandLineArgumentProvider {
        listOf("install") + (if (home.isPresent) listOf("--home", home.get()) else emptyList())
    })
}
