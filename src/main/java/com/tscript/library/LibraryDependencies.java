package com.tscript.library;

import com.tscript.compiler.tools.SourceScanner;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * The packages of the library roots a program uses: the ones of the modules it imports and of
 * the files it includes, also indirectly. Used to export a program with the libraries it needs.
 */
public final class LibraryDependencies {

    private LibraryDependencies() {
    }

    /**
     * A top-level package (a folder) or single-file module of a library root.
     * @param root the library root
     * @param name the name of the package, e.g. {@code regex}
     */
    public record LibraryPackage(Path root, String name) {

        /**
         * The files of the package: every file of the folder {@code root/name}, or
         * {@code root/name.tscript} and {@code root/name.jar}.
         */
        public List<Path> files() {
            Path folder = root.resolve(name);
            if (Files.isDirectory(folder)) {
                try (Stream<Path> files = Files.walk(folder)) {
                    return files.filter(Files::isRegularFile).sorted().toList();
                }
                catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            List<Path> result = new ArrayList<>();
            for (String file : new String[]{name + TscriptLibraries.EXTENSION, name + ".jar"}) {
                if (Files.isRegularFile(root.resolve(file))) result.add(root.resolve(file));
            }
            return result;
        }
    }

    /**
     * @param libraries the library roots
     * @param sources the source files of the program
     * @return the packages the sources use, in the order they were found
     * @throws com.tscript.compiler.source.utils.CompileException if a file can not be parsed
     * @throws LibraryException if a library root has a module twice
     */
    public static Set<LibraryPackage> collect(TscriptLibraries libraries, Collection<Path> sources) throws IOException {
        Set<LibraryPackage> result = new LinkedHashSet<>();
        if (libraries.isEmpty()) return result;
        Deque<String> imports = new ArrayDeque<>();
        Set<String> found = new HashSet<>();
        for (Path source : sources) scan(libraries, source, imports, result);

        while (!imports.isEmpty()) {
            String[] chain = imports.pop().split("[.]");
            for (int length = chain.length; length >= 1; length--) {
                String name = String.join(".", Arrays.copyOf(chain, length));
                TscriptLibraries.LibraryModule module = libraries.findModule(name);
                if (module == null) continue;
                if (found.add(name)) {
                    result.add(new LibraryPackage(module.root(), module.packageName()));
                    scan(libraries, module.source(), imports, result);
                }
                break;
            }
        }
        return result;
    }

    private static void scan(TscriptLibraries libraries, Path source, Deque<String> imports, Set<LibraryPackage> result) throws IOException {
        SourceScanner.SourceInfo info = SourceScanner.scan(source);
        imports.addAll(info.imports());
        for (Path included : info.includedFiles()) {
            // any included file of a root, also one whose name is no module name
            Path file = included.toAbsolutePath().normalize();
            for (Path root : libraries.roots()) {
                if (!file.startsWith(root) || file.equals(root)) continue;
                String first = root.relativize(file).getName(0).toString();
                if (root.relativize(file).getNameCount() == 1 && first.endsWith(TscriptLibraries.EXTENSION)) {
                    first = first.substring(0, first.length() - TscriptLibraries.EXTENSION.length());
                }
                result.add(new LibraryPackage(root, first));
                break;
            }
        }
    }
}
