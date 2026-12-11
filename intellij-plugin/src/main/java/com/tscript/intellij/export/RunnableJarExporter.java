package com.tscript.intellij.export;

import com.tscript.compiler.source.utils.CompileException;
import com.tscript.intellij.tdk.TscriptLibraryRoots;
import com.tscript.library.LibraryDependencies;
import com.tscript.library.LibraryException;
import com.tscript.cli.StandaloneLauncher;
import com.tscript.intellij.tdk.TscriptTdk;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Exports a Tscript project as a runnable JAR that contains the Tscript runtime, the sources
 * of the project and of its packages (e.g. the tdk) and a project file. It is started with
 * {@code java -jar program.jar} (see {@link StandaloneLauncher}), so a program can be passed
 * on without an IDE, like the standalone HTML export of the reference implementation.
 */
public final class RunnableJarExporter {

    private RunnableJarExporter() {
    }

    /**
     * @param projectFile the project file (.tsrt)
     * @param workingDirectory the directory relative paths of the project file are resolved against
     * @param runtimeClasspath the jars (or class directories) of the Tscript runtime
     * @param tdkDirectory the Tscript Development Kit to add if the project has none of its own, or null
     * @param output the JAR to write
     */
    public static void export(@NotNull Path projectFile, @NotNull Path workingDirectory, @NotNull List<Path> runtimeClasspath,
                              @Nullable Path tdkDirectory, @NotNull Path output) throws IOException {
        List<String> lines = Files.readAllLines(projectFile, StandardCharsets.UTF_8);
        Map<String, Path> files = new LinkedHashMap<>();
        List<String> project = new ArrayList<>();
        int sources = 0, packages = 0;
        boolean hasRun = false;

        for (String line : lines) {
            String[] split = line.trim().split(" ", 2);
            if (split.length < 2) continue;
            String argument = split[1].trim();
            switch (split[0]) {
                case "src" -> {
                    String name = "src" + sources++;
                    addDirectory(resolve(argument, workingDirectory, projectFile), name, files, false);
                    project.add("src " + StandaloneLauncher.APP_PLACEHOLDER + "/" + name);
                }
                case "package" -> {
                    String name = "pkg" + packages++;
                    addDirectory(resolve(argument, workingDirectory, projectFile), name, files, true);
                    project.add("package " + StandaloneLauncher.APP_PLACEHOLDER + "/" + name);
                }
                case "run" -> {
                    hasRun = true;
                    project.add(line.trim());
                }
                case "native", "jit", "checkstyle" -> project.add(line.trim());
                default -> {
                    // out, inspection and root refer to the machine the project was written on
                }
            }
        }
        if (!hasRun) throw new IOException("the project file has no 'run' line");
        if (tdkDirectory != null && !TscriptTdk.hasOwnTdk(lines, projectFile.getParent(), workingDirectory)) {
            String name = "pkg" + packages;
            addDirectory(tdkDirectory, name, files, true);
            project.add("package " + StandaloneLauncher.APP_PLACEHOLDER + "/" + name);
        }
        project.add("out " + StandaloneLauncher.APP_PLACEHOLDER + "/out");
        addLibraryPackages(files);

        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, StandaloneLauncher.class.getName());
        Files.createDirectories(output.toAbsolutePath().getParent());
        try (JarOutputStream jar = new JarOutputStream(new BufferedOutputStream(Files.newOutputStream(output)), manifest)) {
            Set<String> written = new HashSet<>(Set.of("META-INF/", "META-INF/MANIFEST.MF"));
            for (Path entry : runtimeClasspath) copyClasspathEntry(entry, jar, written);
            putEntry(jar, written, StandaloneLauncher.PROJECT_FILE, String.join("\n", project).concat("\n").getBytes(StandardCharsets.UTF_8));
            putEntry(jar, written, StandaloneLauncher.FILE_LIST, String.join("\n", files.keySet()).concat("\n").getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, Path> file : files.entrySet()) {
                putEntry(jar, written, StandaloneLauncher.FILES + file.getKey(), Files.readAllBytes(file.getValue()));
            }
        }
    }

    /**
     * Adds the packages of the library roots ({@code TSCRIPT_HOME}, {@code TSCRIPT_PATH}) that
     * the sources use, with their jars: the exported program does not depend on the library
     * roots of the machine it runs on.
     */
    private static void addLibraryPackages(Map<String, Path> files) throws IOException {
        List<Path> sources = files.values().stream().filter(f -> f.getFileName().toString().endsWith(".tscript")).toList();
        Set<LibraryDependencies.LibraryPackage> packages;
        try {
            packages = LibraryDependencies.collect(TscriptLibraryRoots.libraries(), sources);
        }
        catch (LibraryException | CompileException e) {
            throw new IOException(e instanceof CompileException c ? c.message : e.getMessage(), e);
        }
        for (LibraryDependencies.LibraryPackage library : packages) {
            for (Path file : library.files()) {
                String relative = library.root().relativize(file).toString().replace(File.separatorChar, '/');
                files.putIfAbsent(StandaloneLauncher.LIBRARIES + "/" + relative, file);
            }
        }
    }

    /** Paths are relative to the working directory of the run, else to the project file. */
    private static Path resolve(String path, Path workingDirectory, Path projectFile) {
        Path resolved = workingDirectory.resolve(path);
        if (Files.isDirectory(resolved) || projectFile.toAbsolutePath().getParent() == null) return resolved;
        Path besideProjectFile = projectFile.toAbsolutePath().getParent().resolve(path);
        return Files.isDirectory(besideProjectFile) ? besideProjectFile : resolved;
    }

    /** Adds the .tscript files (and for packages the .tsrt files) of a directory under the given name. */
    private static void addDirectory(Path directory, String name, Map<String, Path> files, boolean projectFiles) throws IOException {
        if (!Files.isDirectory(directory)) throw new IOException("directory " + directory + " does not exist");
        try (Stream<Path> stream = Files.walk(directory)) {
            for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                String fileName = file.getFileName().toString();
                if (!fileName.endsWith(".tscript") && !(projectFiles && fileName.endsWith(".tsrt"))) continue;
                String relative = directory.relativize(file).toString().replace(File.separatorChar, '/');
                files.put(name + "/" + relative, file);
            }
        }
    }

    private static void copyClasspathEntry(Path entry, JarOutputStream jar, Set<String> written) throws IOException {
        if (Files.isDirectory(entry)) {
            try (Stream<Path> stream = Files.walk(entry)) {
                for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                    String name = entry.relativize(file).toString().replace(File.separatorChar, '/');
                    if (isExcluded(name)) continue;
                    putEntry(jar, written, name, Files.readAllBytes(file));
                }
            }
            return;
        }
        if (!Files.isRegularFile(entry)) return;
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(Files.newInputStream(entry)))) {
            ZipEntry zipEntry;
            while ((zipEntry = in.getNextEntry()) != null) {
                if (zipEntry.isDirectory() || isExcluded(zipEntry.getName())) continue;
                putEntry(jar, written, zipEntry.getName(), in.readAllBytes());
            }
        }
    }

    /** Manifests, signatures and module descriptors of the runtime's jars are not copied. */
    private static boolean isExcluded(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        return upper.equals("META-INF/MANIFEST.MF") || upper.startsWith("META-INF/") && (upper.endsWith(".SF")
                || upper.endsWith(".RSA") || upper.endsWith(".DSA") || upper.endsWith(".EC"))
                || name.endsWith("module-info.class");
    }

    private static void putEntry(JarOutputStream jar, Set<String> written, String name, byte[] content) throws IOException {
        if (!written.add(name)) return;
        jar.putNextEntry(new JarEntry(name));
        jar.write(content);
        jar.closeEntry();
    }
}
