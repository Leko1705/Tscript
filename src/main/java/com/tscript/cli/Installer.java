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
 * Installs the running Tscript runtime into a Tscript home directory ({@code tscript self install};
 * end users install a release with the install scripts of distribution/ instead, which also bring
 * a Java runtime):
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
        install(home, runtimeJar, out, null);
    }

    /**
     * @param pathSetup if not null, {@code tscript} is put on the PATH of this environment (see {@link PathSetup})
     */
    public static void install(Path home, Path runtimeJar, PrintStream out, PathSetup.Environment pathSetup) throws IOException {
        home = home.toAbsolutePath().normalize();
        if (!Files.isRegularFile(runtimeJar) || !runtimeJar.getFileName().toString().endsWith(".jar"))
            throw new IOException("the runtime is not run from a jar (" + runtimeJar + "): build it with './gradlew tscriptJar'");
        if (home.equals(Path.of(System.getProperty("user.home")).toAbsolutePath().normalize()) || home.getParent() == null)
            throw new IOException("refusing to install into " + home + ": its bin/, runtime/ and lib/ would be replaced");

        Path runtime = Files.createDirectories(home.resolve(RUNTIME));
        Path target = runtime.resolve(RUNTIME_JAR);
        if (!Files.exists(target) || !Files.isSameFile(runtimeJar, target)) {
            Files.copy(runtimeJar, target, StandardCopyOption.REPLACE_EXISTING);
        }
        out.println("runtime:  " + target);

        Path bin = Files.createDirectories(home.resolve(BIN));
        writeScript(bin.resolve("tscript"), script("tscript"), true);
        writeScript(bin.resolve("tscript.bat"), script("tscript.bat"), false);
        out.println("commands: " + bin);

        Path lib = home.resolve(TscriptLibraries.BUILTINS_FOLDER);
        BundledTdk.writeTo(lib);
        out.println("builtins: " + lib + " (version " + BundledTdk.version() + ")");

        Path packages = Files.createDirectories(home.resolve(TscriptLibraries.PACKAGES_FOLDER));
        out.println("packages: " + packages + " (unchanged)");

        out.println();
        if (pathSetup != null) PathSetup.addToPath(bin, pathSetup, out);
        else out.println("Add " + bin + " to your PATH to run 'tscript run' in your projects.");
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

    /** The launch scripts packed into the runtime (from distribution/bin of the repository). */
    public static final String SCRIPT_RESOURCES = "tscript/bin/";

    static String script(String name) throws IOException {
        try (var in = Installer.class.getClassLoader().getResourceAsStream(SCRIPT_RESOURCES + name)) {
            if (in == null) throw new IOException("this runtime contains no launch script " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The version of this runtime (the release it was built for, or "dev"). */
    public static String version() {
        try (var in = Installer.class.getClassLoader().getResourceAsStream("tscript/version.txt")) {
            return in == null ? "dev" : new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
        catch (IOException e) {
            return "dev";
        }
    }
}
