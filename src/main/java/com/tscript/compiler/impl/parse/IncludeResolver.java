package com.tscript.compiler.impl.parse;

import com.tscript.compiler.impl.utils.Phase;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.TCTree.TCDefinitionTree;
import com.tscript.compiler.impl.utils.TCTree.TCRootTree;
import com.tscript.compiler.impl.utils.TCTree.TCStatementTree;
import com.tscript.compiler.impl.utils.TreeMaker;
import com.tscript.compiler.source.utils.CompileException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Resolves the {@code include "file";} directives of the reference implementation: the
 * declarations and statements of an included file are inserted in front of the ones of
 * the including file, as if they had been written there. A file is included at most once
 * (also if several files include it), and included files may include further files.
 * <p>
 * Relative file names are resolved against the directory of the including file (or the
 * working directory if the source file is unknown).
 */
public final class IncludeResolver {

    private final TreeMaker F = new TreeMaker();
    private final Set<Path> included = new HashSet<>();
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
        if (root.includes.isEmpty()) return root;
        IncludeResolver resolver = new IncludeResolver();
        Path source = sourceFile != null ? Path.of(sourceFile).toAbsolutePath().normalize() : null;
        if (source != null) resolver.included.add(source);
        resolver.includeAll(root, source, null);
        resolver.imports.addAll(root.imports);
        resolver.definitions.addAll(root.definitions);
        resolver.statements.addAll(root.statements);
        return resolver.F.RootTree(root.getLocation(), root.moduleName,
                resolver.imports, resolver.definitions, resolver.statements);
    }

    private void includeAll(TCRootTree tree, Path file, String displayName) {
        Path directory = file != null && file.getParent() != null
                ? file.getParent()
                : Path.of("").toAbsolutePath();
        for (TCRootTree.Include include : tree.includes) {
            Path path = directory.resolve(include.file()).toAbsolutePath().normalize();
            if (!included.add(path)) continue;
            if (!Files.isRegularFile(path))
                throw new CompileException("included file '" + include.file() + "' not found", include.location(), Phase.PARSING, displayName);

            TCRootTree includedTree;
            try (InputStream in = Files.newInputStream(path)) {
                includedTree = TscriptParser.getDefaultSetup(in).parseProgram();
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
}
