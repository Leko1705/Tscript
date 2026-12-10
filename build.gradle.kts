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