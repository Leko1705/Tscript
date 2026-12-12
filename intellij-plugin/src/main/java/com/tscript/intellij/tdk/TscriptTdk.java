package com.tscript.intellij.tdk;

import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.diagnostic.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The Tscript Development Kit (tdk: the standard modules such as {@code threading}, {@code time} or
 * {@code net}, and the natives they need) that is
 * bundled with the plugin. Projects use it unless their project file adds a tdk of its own
 * with a {@code package} line: the run configuration passes it to the runtime and the IDE
 * shows it under External Libraries.
 */
public final class TscriptTdk {

    private static final Logger LOG = Logger.getInstance(TscriptTdk.class);

    /** the module that marks a directory as a tdk: {@code threading}, with the native class {@code Thread} */
    public static final String MARKER_FILE = "threading.tscript";
    /** the module of {@link #MARKER_FILE} */
    public static final String MARKER_MODULE = "threading";

    private static volatile Path directory;

    private TscriptTdk() {
    }

    /**
     * The directory of the bundled tdk. Its files are extracted from the plugin into the IDE's
     * system directory (once per tdk version).
     */
    public static @NotNull Path getDirectory() {
        Path dir = directory;
        if (dir == null) {
            synchronized (TscriptTdk.class) {
                dir = directory;
                if (dir == null) {
                    try {
                        dir = extract(PathManager.getSystemDir().resolve("tscript"));
                    }
                    catch (IOException e) {
                        throw new UncheckedIOException("Can not extract the Tscript Development Kit", e);
                    }
                    directory = dir;
                }
            }
        }
        return dir;
    }

    /** Extracts the bundled tdk into {@code parent/tdk-<hash of its files>} unless it is there already. */
    static @NotNull Path extract(@NotNull Path parent) throws IOException {
        Map<String, byte[]> files = readBundledFiles();
        Path target = parent.resolve("tdk-" + hash(files));
        if (Files.isRegularFile(target.resolve(MARKER_FILE))) return target;

        Files.createDirectories(parent);
        Path temp = Files.createTempDirectory(parent, "tdk-extracting");
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            Path path = temp.resolve(file.getKey());
            Files.createDirectories(path.getParent());
            Files.write(path, file.getValue());
            // the files are shared by all projects: they are not meant to be edited
            path.toFile().setReadOnly();
        }
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        }
        catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target);
        }
        catch (IOException e) {
            // another IDE process extracted it at the same time
            if (!Files.isRegularFile(target.resolve(MARKER_FILE))) throw e;
            deleteRecursively(temp);
        }
        return target;
    }

    private static Map<String, byte[]> readBundledFiles() throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        for (String name : read("files.txt").lines().map(String::strip).filter(l -> !l.isEmpty()).toList()) {
            if (name.contains("..")) continue;
            try (InputStream in = resource(name)) {
                files.put(name, in.readAllBytes());
            }
        }
        return files;
    }

    private static String read(String name) throws IOException {
        try (InputStream in = resource(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static InputStream resource(String name) throws IOException {
        InputStream in = TscriptTdk.class.getResourceAsStream("/tdk/" + name);
        if (in == null) throw new IOException("bundled tdk file not found: " + name);
        return in;
    }

    private static String hash(Map<String, byte[]> files) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                digest.update(file.getKey().getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(file.getValue());
            }
            return HexFormat.of().formatHex(digest.digest(), 0, 8);
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void deleteRecursively(Path dir) {
        try (Stream<Path> paths = Files.walk(dir)) {
            List<Path> all = new ArrayList<>(paths.toList());
            java.util.Collections.reverse(all);
            for (Path path : all) Files.deleteIfExists(path);
        }
        catch (IOException e) {
            LOG.debug(e);
        }
    }

    // ------------------------------------------------------------------ project files

    /**
     * Whether a {@code tscript.toml} adds a tdk of its own: a dependency of a path has a
     * {@code threading.tscript} in its sources.
     * @param text the text of the file, or null to read it
     */
    public static boolean hasOwnTdk(@NotNull Path tomlFile, @Nullable String text) {
        if (TscriptLibraryRoots.providesTdk()) return true;
        for (Path dependency : com.tscript.intellij.project.TscriptProjectFiles.pathDependencies(tomlFile, text)) {
            for (Path sources : com.tscript.intellij.project.TscriptProjectFiles.sourceDirectories(dependency)) {
                if (Files.isRegularFile(sources.resolve(MARKER_FILE))) return true;
            }
        }
        return false;
    }
}
