package com.tscript.compiler.tools;

import com.tscript.compiler.impl.parse.IncludeResolver;
import com.tscript.compiler.impl.parse.TscriptParser;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.source.utils.CompileException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Reads what a source file depends on: the modules it imports and the files it includes. */
public final class SourceScanner {

    private SourceScanner() {
    }

    /**
     * @param imports the imported names, e.g. {@code threading.Thread} for {@code import threading.Thread;}
     *                and {@code regex.foo} for {@code from regex import foo;} (a module or a
     *                prefix of it is a module), also the imports of included files
     * @param includedFiles the included files, also indirectly included ones
     */
    public record SourceInfo(List<String> imports, List<Path> includedFiles) {
    }

    /**
     * @throws CompileException if the file can not be parsed or an included file is missing
     */
    public static SourceInfo scan(Path file) throws IOException {
        TCTree.TCRootTree root;
        try (InputStream in = Files.newInputStream(file)) {
            root = TscriptParser.getDefaultSetup(in, file.toString()).parseProgram();
        }
        IncludeResolver.Result resolved = IncludeResolver.resolveWithFiles(root, file.toString());
        List<String> imports = new ArrayList<>();
        for (TCTree tree : resolved.tree().imports) {
            if (tree instanceof TCTree.TCImportTree imp) {
                imports.add(String.join(".", imp.accessChain));
            }
            else if (tree instanceof TCTree.TCFromImportTree fromImport) {
                List<String> chain = new ArrayList<>(fromImport.fromChain);
                chain.addAll(fromImport.importChain);
                imports.add(String.join(".", chain));
            }
        }
        return new SourceInfo(imports, resolved.includedFiles());
    }
}
