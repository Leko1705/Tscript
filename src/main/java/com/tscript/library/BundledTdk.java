package com.tscript.library;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;

/**
 * The Tscript Development Kit (the builtin modules, the {@code tdk} folder of the repository)
 * that is packed into the runtime: resources under {@code tscript/tdk/}, listed in
 * {@code tscript/tdk/files.txt}. It is installed as {@code $TSCRIPT_HOME/lib}
 * ({@code tscript install}), and without an installation the runtime uses an extracted copy as
 * its last library root.
 */
public final class BundledTdk {

    public static final String RESOURCES = "tscript/tdk/";
    public static final String FILE_LIST = RESOURCES + "files.txt";
    /** the file with the version of an installed tdk ({@code $TSCRIPT_HOME/lib/VERSION}) */
    public static final String VERSION_FILE = "VERSION";

    private BundledTdk() {
    }

    private static volatile Path extracted;
    private static volatile boolean extractionFailed;

    /** The files of the bundled tdk (paths relative to it, '/' separated); empty if the runtime has none. */
    public static List<String> files() {
        try (InputStream in = BundledTdk.class.getClassLoader().getResourceAsStream(FILE_LIST)) {
            if (in == null) return List.of();
            List<String> result = new ArrayList<>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                String file = line.strip();
                if (!file.isEmpty() && !file.startsWith("/") && !file.contains("..")) result.add(file);
            }
            return result;
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] read(String file) throws IOException {
        try (InputStream in = BundledTdk.class.getClassLoader().getResourceAsStream(RESOURCES + file)) {
            if (in == null) throw new IOException("the runtime misses the tdk file " + file);
            return in.readAllBytes();
        }
    }

    /** A hash of the bundled files: the version of the tdk. */
    public static String version() throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String file : files()) {
                digest.update(file.getBytes(StandardCharsets.UTF_8));
                digest.update(read(file));
            }
            return HexFormat.of().formatHex(digest.digest()).substring(0, 16);
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Writes the bundled tdk to a directory: removes the directory first, so that modules that
     * are no longer part of the tdk disappear, and writes {@link #VERSION_FILE}.
     */
    public static void writeTo(Path directory) throws IOException {
        List<String> files = files();
        if (files.isEmpty()) throw new IOException("this runtime contains no tdk");
        deleteRecursively(directory);
        Files.createDirectories(directory);
        for (String file : files) {
            Path target = directory.resolve(file).normalize();
            if (!target.startsWith(directory)) continue;
            Files.createDirectories(target.getParent());
            Files.write(target, read(file));
        }
        Files.writeString(directory.resolve(VERSION_FILE), version() + "\n");
    }

    /**
     * The bundled tdk extracted to the temporary directory (once per version), as a library root
     * for runs without an installation.
     * @return the directory or null if the runtime has no tdk or it can not be extracted
     */
    public static Path extracted() {
        Path result = extracted;
        if (result != null || extractionFailed) return result;
        synchronized (BundledTdk.class) {
            if (extracted != null || extractionFailed) return extracted;
            try {
                if (files().isEmpty()) {
                    extractionFailed = true;
                    return null;
                }
                Path target = Path.of(System.getProperty("java.io.tmpdir"), "tscript-tdk-" + version()).toAbsolutePath();
                if (!Files.isRegularFile(target.resolve(VERSION_FILE))) {
                    // extract to a fresh directory and move it, so that no half written tdk is used
                    Path temporary = Files.createTempDirectory(target.getParent(), "tscript-tdk-extracting");
                    writeTo(temporary);
                    try {
                        Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
                    }
                    catch (IOException e) {
                        // extracted by another process meanwhile
                        deleteRecursively(temporary);
                        if (!Files.isRegularFile(target.resolve(VERSION_FILE))) throw e;
                    }
                }
                extracted = target;
                return target;
            }
            catch (IOException | UncheckedIOException e) {
                extractionFailed = true;
                return null;
            }
        }
    }

    static void deleteRecursively(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
}
