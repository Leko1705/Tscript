package com.tscript.compiler.impl.parse;

import com.tscript.compiler.impl.utils.Phase;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.TCTree.TCDefinitionTree;
import com.tscript.compiler.impl.utils.TCTree.TCRootTree;
import com.tscript.compiler.impl.utils.TCTree.TCStatementTree;
import com.tscript.compiler.impl.utils.TreeMaker;
import com.tscript.compiler.source.utils.CompileException;
import com.tscript.library.LibraryException;
import com.tscript.library.TscriptLibraries;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Resolves the {@code include "file";} directives of the reference implementation: the
 * declarations and statements of an included file are inserted in front of the ones of
 * the including file, as if they had been written there. A file is included at most once
 * (also if several files include it), and included files may include further files.
 * <p>
 * Relative file names are resolved against the directory of the including file (or the
 * working directory if the source file is unknown); the extension {@code .tscript} may be left
 * out. Files that are not found there are searched in the library roots
 * ({@code TSCRIPT_HOME}, {@code TSCRIPT_PATH}, see {@link TscriptLibraries#findInclude}).
 */
public final class IncludeResolver {

    /**
     * Supplies the text of included files instead of the file system, e.g. the unsaved
     * editor contents of an IDE (null: read the file). Set for the current thread by
     * {@link #withSources(Function, Supplier)}.
     */
    private static final ThreadLocal<Function<Path, String>> SOURCES = new ThreadLocal<>();

    /** Runs the action (a compilation) with the given texts of included files. */
    public static <T> T withSources(Function<Path, String> sources, Supplier<T> action) {
        Function<Path, String> previous = SOURCES.get();
        SOURCES.set(sources);
        try {
            return action.get();
        }
        finally {
            if (previous == null) SOURCES.remove();
            else SOURCES.set(previous);
        }
    }

    /**
     * The result of resolving the includes of a file.
     * @param tree the root with all included declarations and statements
     * @param includedFiles the included files (also indirectly included ones) in the order they were included
     */
    public record Result(TCRootTree tree, List<Path> includedFiles) {
    }

    private final TreeMaker F = new TreeMaker();
    private TscriptLibraries libraries = TscriptLibraries.fromEnvironment();
    private final Set<Path> included = new HashSet<>();
    private final List<Path> includedFiles = new ArrayList<>();
    private final List<TCTree> imports = new ArrayList<>();
    private final List<TCDefinitionTree> definitions = new ArrayList<>();
    private final List<TCStatementTree> statements = new ArrayList<>();

    private IncludeResolver() {
    }

    /**
     * @param root the parsed file
     * @param sourceFile the path of the parsed file or null if unknown
     * @return the root with all included declarations and statements
     */
    public static TCRootTree resolve(TCRootTree root, String sourceFile) {
        return resolveWithFiles(root, sourceFile).tree();
    }

    /**
     * Like {@link #resolve(TCRootTree, String)}, also returns which files were included.
     */
    public static Result resolveWithFiles(TCRootTree root, String sourceFile) {
        if (root.includes.isEmpty()) return new Result(root, List.of());
        IncludeResolver resolver = new IncludeResolver();
        Path source = sourceFile != null ? Path.of(sourceFile).toAbsolutePath().normalize() : null;
        // the packages of the project of the file, too
        if (source != null) resolver.libraries = TscriptLibraries.forSource(source);
        if (source != null) resolver.included.add(source);
        resolver.includeAll(root, source, null);
        resolver.imports.addAll(root.imports);
        resolver.definitions.addAll(root.definitions);
        resolver.statements.addAll(root.statements);
        TCRootTree merged = resolver.F.RootTree(root.getLocation(), root.moduleName,
                resolver.imports, resolver.definitions, resolver.statements);
        return new Result(merged, List.copyOf(resolver.includedFiles));
    }

    private void includeAll(TCRootTree tree, Path file, String displayName) {
        Path directory = file != null && file.getParent() != null
                ? file.getParent()
                : Path.of("").toAbsolutePath();
        for (TCRootTree.Include include : tree.includes) {
            Function<Path, String> sources = SOURCES.get();
            Path path = find(directory, include, sources, displayName);
            if (!included.add(path)) continue;
            includedFiles.add(path);
            String text = sources == null ? null : sources.apply(path);

            TCRootTree includedTree;
            try (InputStream in = text != null
                    ? new java.io.ByteArrayInputStream(text.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                    : Files.newInputStream(path)) {
                includedTree = TscriptParser.getDefaultSetup(in, path.toString()).parseProgram();
            }
            catch (CompileException e) {
                throw e.file != null ? e : new CompileException(e.message, e.location, e.phase, path.toString());
            }
            catch (IOException e) {
                throw new CompileException("can not read included file '" + include.file() + "': " + e.getMessage(), include.location(), Phase.PARSING, displayName);
            }

            includeAll(includedTree, path, path.toString());
            imports.addAll(includedTree.imports);
            definitions.addAll(includedTree.definitions);
            statements.addAll(includedTree.statements);
        }
    }

    /**
     * The file of an include: relative to the directory of the including file (with or
     * without the extension), else in the library roots.
     */
    private Path find(Path directory, TCRootTree.Include include, Function<Path, String> sources, String displayName) {
        String name = include.file();
        Path path = directory.resolve(name).toAbsolutePath().normalize();
        if (exists(path, sources)) return path;
        if (!name.endsWith(TscriptLibraries.EXTENSION)) {
            Path withExtension = directory.resolve(name + TscriptLibraries.EXTENSION).toAbsolutePath().normalize();
            if (exists(withExtension, sources)) return withExtension;
        }
        try {
            Path library = libraries.findInclude(name.replace('\\', '/'));
            if (library != null) return library;
        }
        catch (LibraryException e) {
            throw new CompileException(e.getMessage(), include.location(), Phase.PARSING, displayName);
        }
        String searched = libraries.isEmpty() ? "" : " (searched " + directory + " and the library roots " + libraries.roots() + ")";
        throw new CompileException("included file '" + name + "' not found" + searched, include.location(), Phase.PARSING, displayName);
    }

    private static boolean exists(Path path, Function<Path, String> sources) {
        return (sources != null && sources.apply(path) != null) || Files.isRegularFile(path);
    }
}
