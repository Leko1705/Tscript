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
        if (projectFile.getFileName().toString().endsWith(".toml")) {
            exportToml(projectFile, runtimeClasspath, output);
            return;
        }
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
        writeJar(output, runtimeClasspath, StandaloneLauncher.LEGACY_PROJECT_FILE, String.join("\n", project).concat("\n"), files);
    }

    /**
     * Exports a project of a {@code tscript.toml}: its sources and those of its dependencies of
     * paths become the sources of the exported project, its natives are copied. The builtin
     * modules are part of the runtime.
     */
    private static void exportToml(@NotNull Path projectFile, @NotNull List<Path> runtimeClasspath, @NotNull Path output) throws IOException {
        com.tscript.projectfile.ProjectFile project;
        try {
            project = com.tscript.projectfile.ProjectFile.check(projectFile, null);
        }
        catch (com.tscript.projectfile.InvalidProjectFileException e) {
            throw new IOException(e.getMessage(), e);
        }
        if (project.getBootModule() == null) throw new IOException("the project file has no 'main' in [run]");
        Map<String, Path> files = new LinkedHashMap<>();
        List<String> sources = new ArrayList<>();
        for (String sourcePath : new TreeSet<>(project.getSourcePaths())) {
            String name = "src" + sources.size();
            addDirectory(Path.of(sourcePath), name, files, false);
            sources.add(name);
        }
        List<String> natives = new ArrayList<>();
        for (Path jar : project.getNativeJars()) {
            String name = "natives/" + natives.size() + "-" + jar.getFileName();
            files.put(name, jar);
            natives.add(name);
        }
        addLibraryPackages(files);

        StringBuilder toml = new StringBuilder("[package]\n");
        if (project.getPackageInfo() != null && project.getPackageInfo().name() != null) {
            toml.append("name = ").append(quote(project.getPackageInfo().name())).append('\n');
        }
        toml.append("src = ").append(array(sources)).append('\n');
        if (!natives.isEmpty()) toml.append("natives = ").append(array(natives)).append('\n');
        toml.append("\n[run]\nmain = ").append(quote(project.getBootModule())).append('\n');
        toml.append("jit = ").append(project.isJitEnabled()).append('\n');
        writeJar(output, runtimeClasspath, StandaloneLauncher.PROJECT_FILE, toml.toString(), files);
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String array(List<String> values) {
        return "[" + String.join(", ", values.stream().map(RunnableJarExporter::quote).toList()) + "]";
    }

    private static void writeJar(Path output, List<Path> runtimeClasspath, String projectFileEntry, String projectFileText,
                                 Map<String, Path> files) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, StandaloneLauncher.class.getName());
        Files.createDirectories(output.toAbsolutePath().getParent());
        try (JarOutputStream jar = new JarOutputStream(new BufferedOutputStream(Files.newOutputStream(output)), manifest)) {
            Set<String> written = new HashSet<>(Set.of("META-INF/", "META-INF/MANIFEST.MF"));
            for (Path entry : runtimeClasspath) copyClasspathEntry(entry, jar, written);
            putEntry(jar, written, projectFileEntry, projectFileText.getBytes(StandardCharsets.UTF_8));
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
