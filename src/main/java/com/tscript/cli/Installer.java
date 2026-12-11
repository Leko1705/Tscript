package com.tscript.cli;

import com.tscript.library.BundledTdk;
import com.tscript.library.TscriptLibraries;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;

/**
 * Installs the running Tscript runtime into a Tscript home directory ({@code tscript install}):
 * <pre>
 * $TSCRIPT_HOME/              ~/.tscript by default
 *   bin/tscript, tscript.bat  launch scripts (add bin/ to the PATH)
 *   runtime/tscript.jar       the runtime (this jar)
 *   lib/                      the builtin modules (the tdk), replaced on every installation
 *   packages/                 installed packages, never changed by an installation
 * </pre>
 */
public final class Installer {

    public static final String BIN = "bin";
    public static final String RUNTIME = "runtime";
    public static final String RUNTIME_JAR = "tscript.jar";

    private Installer() {
    }

    /**
     * @param home the Tscript home directory
     * @param runtimeJar the jar of the runtime to install (with all its dependencies)
     * @param out progress messages
     */
    public static void install(Path home, Path runtimeJar, PrintStream out) throws IOException {
        home = home.toAbsolutePath().normalize();
        if (!Files.isRegularFile(runtimeJar) || !runtimeJar.getFileName().toString().endsWith(".jar"))
            throw new IOException("the runtime is not run from a jar (" + runtimeJar + "): build it with './gradlew tscriptJar'");

        Path runtime = Files.createDirectories(home.resolve(RUNTIME));
        Path target = runtime.resolve(RUNTIME_JAR);
        if (!Files.exists(target) || !Files.isSameFile(runtimeJar, target)) {
            Files.copy(runtimeJar, target, StandardCopyOption.REPLACE_EXISTING);
        }
        out.println("runtime:  " + target);

        Path bin = Files.createDirectories(home.resolve(BIN));
        writeScript(bin.resolve("tscript"), unixScript(), true);
        writeScript(bin.resolve("tscript.bat"), windowsScript(), false);
        out.println("commands: " + bin);

        Path lib = home.resolve(TscriptLibraries.BUILTINS_FOLDER);
        BundledTdk.writeTo(lib);
        out.println("builtins: " + lib + " (version " + BundledTdk.version() + ")");

        Path packages = Files.createDirectories(home.resolve(TscriptLibraries.PACKAGES_FOLDER));
        out.println("packages: " + packages + " (unchanged)");

        out.println();
        out.println("Add " + bin + " to your PATH to run 'tscript -p project.tsrt' from anywhere.");
        Path defaultHome = TscriptLibraries.home();
        if (defaultHome == null || !home.equals(defaultHome.toAbsolutePath().normalize())) {
            out.println("Set TSCRIPT_HOME=" + home + " so that other tools (e.g. the IDE) find this installation.");
        }
    }

    /** The jar the runtime runs from, or null (e.g. classes directories in a development build). */
    public static Path runningJar() {
        try {
            var source = Installer.class.getProtectionDomain().getCodeSource();
            if (source == null) return null;
            Path path = Path.of(source.getLocation().toURI());
            return Files.isRegularFile(path) ? path : null;
        }
        catch (URISyntaxException | IllegalArgumentException | SecurityException e) {
            return null;
        }
    }

    private static void writeScript(Path file, String text, boolean executable) throws IOException {
        Files.writeString(file, text, StandardCharsets.UTF_8);
        if (executable) {
            try {
                Set<PosixFilePermission> permissions = EnumSet.copyOf(Files.getPosixFilePermissions(file));
                permissions.addAll(Set.of(PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_EXECUTE));
                Files.setPosixFilePermissions(file, permissions);
            }
            catch (UnsupportedOperationException ignored) {
                // no POSIX file system (Windows): the .bat script is used there
            }
        }
    }

    /** The JVM options of the launch scripts (UTF-8 output, as the Gradle application). */
    private static final String JVM_OPTIONS = "-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8";

    static String unixScript() {
        return """
                #!/bin/sh
                # Runs the Tscript runtime of this installation, e.g.: tscript -p project.tsrt
                # The installation is the directory above this script, unless TSCRIPT_HOME is set.
                SCRIPT="$0"
                while [ -h "$SCRIPT" ]; do
                    LINK=$(ls -ld "$SCRIPT" | sed 's/.*-> //')
                    case "$LINK" in
                        /*) SCRIPT="$LINK" ;;
                        *) SCRIPT="$(dirname "$SCRIPT")/$LINK" ;;
                    esac
                done
                INSTALLATION=$(cd "$(dirname "$SCRIPT")/.." && pwd)
                if [ -n "$JAVA_HOME" ]; then JAVA="$JAVA_HOME/bin/java"; else JAVA=java; fi
                exec "$JAVA" %s $TSCRIPT_OPTS "-Dtscript.home=${TSCRIPT_HOME:-$INSTALLATION}" -jar "$INSTALLATION/runtime/tscript.jar" "$@"
                """.formatted(JVM_OPTIONS);
    }

    static String windowsScript() {
        return """
                @echo off\r
                rem Runs the Tscript runtime of this installation, e.g.: tscript -p project.tsrt\r
                rem The installation is the directory above this script, unless TSCRIPT_HOME is set.\r
                setlocal\r
                set "INSTALLATION=%%~dp0.."\r
                set "HOME_DIRECTORY=%%INSTALLATION%%"\r
                if defined TSCRIPT_HOME set "HOME_DIRECTORY=%%TSCRIPT_HOME%%"\r
                set "JAVA=java"\r
                if defined JAVA_HOME set "JAVA=%%JAVA_HOME%%\\bin\\java"\r
                "%%JAVA%%" %s %%TSCRIPT_OPTS%% "-Dtscript.home=%%HOME_DIRECTORY%%" -jar "%%INSTALLATION%%\\runtime\\tscript.jar" %%*\r
                """.formatted(JVM_OPTIONS);
    }
}
