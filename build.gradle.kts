import java.security.MessageDigest

plugins {
    application
    id("java")
}

group = "com.tscript"
version = "1.0-SNAPSHOT"

// Java 21 (e.g. switch patterns), whichever JDK runs Gradle: Gradle uses an installed JDK 21,
// or downloads one (see settings.gradle.kts)
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}


dependencies {
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    implementation("info.picocli:picocli:4.7.6")
    implementation("org.ow2.asm:asm:9.11.1")
    implementation("org.ow2.asm:asm-util:9.11.1")
    implementation("org.tomlj:tomlj:1.1.1")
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

// the Java of the toolchain (21), not the one that runs Gradle
val java21 = javaToolchains.launcherFor(java.toolchain)

tasks.named<JavaExec>("run") {
    javaLauncher.set(java21)
    standardInput = System.`in`
}
// ------------------------------------------------------------------ the builtin modules (tdk)

// The release (-PtscriptVersion=v1.2.0, set by the release workflow), else "dev" with the commit
// of the checkout: "dev (b3d7e21)", "dev (b3d7e21, changed)" with uncommitted changes, plain "dev"
// without git.
fun git(vararg args: String): String? = try {
    val result = providers.exec {
        commandLine("git", *args)
        workingDir = rootDir
        isIgnoreExitValue = true
    }
    if (result.result.get().exitValue == 0) result.standardOutput.asText.get().trim() else null
}
catch (e: Exception) {
    null // no git
}
val tscriptVersion: String = (findProperty("tscriptVersion") as String?) ?: run {
    val commit = git("rev-parse", "--short", "HEAD")
    when {
        commit.isNullOrEmpty() -> "dev"
        git("status", "--porcelain", "--untracked-files=no").isNullOrEmpty() -> "dev ($commit)"
        else -> "dev ($commit, changed)"
    }
}

// Packed into the runtime: the builtin modules in 'tdk/' (resources under 'tscript/tdk/', listed in
// 'tscript/tdk/files.txt'; a runtime that is not installed uses them directly), the launch scripts
// of 'distribution/bin' (for 'tscript self install') and the version.
val tdkSource = layout.projectDirectory.dir("tdk")
val launchScripts = layout.projectDirectory.dir("distribution/bin")
val generateTdkResources by tasks.registering {
    val output = layout.buildDirectory.dir("generated/tdk-resources")
    inputs.dir(tdkSource)
    inputs.dir(launchScripts)
    inputs.property("version", tscriptVersion)
    outputs.dir(output)
    doLast {
        val root = tdkSource.asFile
        val base = output.get().dir("tscript").asFile
        base.deleteRecursively()
        val target = base.resolve("tdk")
        val files = root.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
        for (file in files) root.resolve(file).copyTo(target.resolve(file), overwrite = true)
        target.resolve("files.txt").writeText(files.joinToString("\n", postfix = "\n"))
        launchScripts.asFile.listFiles()!!.forEach { it.copyTo(base.resolve("bin/" + it.name), overwrite = true) }
        base.resolve("version.txt").writeText(tscriptVersion + "\n")
    }
}
sourceSets.main {
    resources.srcDir(generateTdkResources)
}

// ------------------------------------------------------------------ installation

// The runtime with all its dependencies in one jar: 'java -jar build/libs/tscript.jar self install'.
val tscriptJar by tasks.registering(Jar::class) {
    group = "distribution"
    description = "Builds build/libs/tscript.jar, the runtime with its dependencies."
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

// For development: installs the runtime and the builtin modules of this repository into the
// Tscript home (-PtscriptHome=<dir>, else TSCRIPT_HOME, else ~/.tscript), using the Java of the
// machine. End users install a release archive with distribution/install.sh or install.ps1.
tasks.register<JavaExec>("installTscript") {
    group = "distribution"
    description = "Installs the runtime and the builtin modules (tdk/) into the Tscript home (default ~/.tscript)" +
        " and puts 'tscript' on the PATH (not with -PnoModifyPath)."
    dependsOn(tscriptJar)
    // the installation runs with this Java (runtime/java-home.txt), see Installer
    javaLauncher.set(java21)
    classpath = files(tscriptJar)
    mainClass.set(application.mainClass.get())
    val home = providers.gradleProperty("tscriptHome")
    val noModifyPath = providers.gradleProperty("noModifyPath")
    argumentProviders.add(CommandLineArgumentProvider {
        listOf("self", "install") + (if (home.isPresent) listOf("--home", home.get()) else emptyList()) +
            (if (noModifyPath.isPresent) emptyList() else listOf("--modify-path"))
    })
}

// ------------------------------------------------------------------ release archives

// The platform this build runs on, e.g. linux-x64: archives contain a Java runtime and are built
// on each platform (see .github/workflows/release.yml).
val platform: String = run {
    val os = System.getProperty("os.name").lowercase()
    val osPart = when {
        os.contains("win") -> "windows"
        os.contains("mac") -> "macos"
        else -> "linux"
    }
    val arch = when (val a = System.getProperty("os.arch").lowercase()) {
        "amd64", "x86_64" -> "x64"
        "aarch64", "arm64" -> "aarch64"
        else -> a
    }
    "$osPart-$arch"
}
val isWindows = platform.startsWith("windows")

// The modules of the bundled Java runtime: the runtime needs java.base and java.desktop; the rest
// is there for programs that use Java classes (java.loadClass), for HTTPS and character sets.
val runtimeModules = listOf("java.se", "jdk.crypto.ec", "jdk.charsets", "jdk.zipfs", "jdk.localedata")

val tscriptRuntimeImage by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds the Java runtime that is bundled with the release archive (jlink)."
    val output = layout.buildDirectory.dir("distribution/java")
    outputs.dir(output)
    inputs.property("modules", runtimeModules)
    // the jlink of the toolchain (Java 21): the runtime it builds runs the jar
    val jlink = java21.map { it.metadata.installationPath.file("bin/jlink" + if (isWindows) ".exe" else "").asFile }
    doFirst { delete(output) }
    commandLine(jlink.get().absolutePath, "--add-modules", runtimeModules.joinToString(","),
        "--strip-debug", "--no-header-files", "--no-man-pages", "--compress=zip-6",
        "--output", output.get().asFile.absolutePath)
}

// The layout of an installation (see distribution/install.sh):
// tscript/{bin/, runtime/tscript.jar, runtime/java/, lib/, VERSION}
val stageTscriptDistribution by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("distribution/stage/tscript"))
    from(launchScripts) {
        into("bin")
        filePermissions { unix("rwxr-xr-x") }
    }
    from(tscriptJar) { into("runtime") }
    from(tscriptRuntimeImage) { into("runtime/java") }
    from(tdkSource) { into("lib") }
    val version = tscriptVersion
    doLast {
        destinationDir.resolve("VERSION").writeText(version + "\n")
        destinationDir.resolve("lib/VERSION").writeText(version + "\n")
    }
}

val tscriptArchive by tasks.registering {
    group = "distribution"
    description = "Builds the release archive of this platform, build/distributions/tscript-<platform>.tar.gz (.zip on Windows)."
    dependsOn(if (isWindows) "tscriptZip" else "tscriptTar")
}

tasks.register<Tar>("tscriptTar") {
    from(stageTscriptDistribution) { into("tscript") }
    compression = Compression.GZIP
    archiveFileName.set("tscript-$platform.tar.gz")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    finalizedBy("tscriptChecksum")
}

tasks.register<Zip>("tscriptZip") {
    from(stageTscriptDistribution) { into("tscript") }
    archiveFileName.set("tscript-$platform.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    finalizedBy("tscriptChecksum")
}

// <archive>.sha256 ("<hash>  <file name>"), checked by the install scripts.
tasks.register("tscriptChecksum") {
    val directory = layout.buildDirectory.dir("distributions")
    val name = "tscript-$platform" + if (isWindows) ".zip" else ".tar.gz"
    doLast {
        val archive = directory.get().file(name).asFile
        val digest = MessageDigest.getInstance("SHA-256")
        archive.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        File(archive.path + ".sha256").writeText("$hash  $name\n")
    }
}

// the sources are UTF-8, whatever the encoding of the system
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
