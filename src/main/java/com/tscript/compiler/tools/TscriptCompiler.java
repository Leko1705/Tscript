package com.tscript.compiler.tools;

import com.tscript.compiler.impl.analyze.*;
import com.tscript.compiler.impl.generation.Generator;
import com.tscript.compiler.impl.generation.compiled.CompiledFile;
import com.tscript.compiler.impl.generation.target.Target;
import com.tscript.compiler.impl.generation.target.TscriptBytecode;
import com.tscript.compiler.impl.parse.IncludeResolver;
import com.tscript.compiler.impl.parse.TscriptParser;
import com.tscript.compiler.impl.utils.DottetClassNameFormatter;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.Phase;
import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.source.utils.Location;
import com.tscript.compiler.source.utils.InternalToolException;

import java.io.InputStream;
import java.io.OutputStream;

public class TscriptCompiler implements Compiler {

    @Override
    public void run(InputStream in, OutputStream out, String[] args) {

        try {
            if (hasFlag(args, "--checkstyle")) {
                // the style checker needs the source text
                byte[] source = in.readAllBytes();
                StyleChecker.check(new String(source, java.nio.charset.StandardCharsets.UTF_8));
                in = new java.io.ByteArrayInputStream(source);
            }
            TscriptParser parser = TscriptParser.getDefaultSetup(in);
            TCTree tree = IncludeResolver.resolve((TCTree.TCRootTree) parser.parseProgram(), sourceFile(args));

            check(tree);

            CompiledFile lower = Generator.generate(tree);
            applyModuleName(lower, args);
            applySourceFile(lower, args);
            Target target = new TscriptBytecode(out);
            target.write(lower);
        }
        catch (CompileException e){
            // rethrow the exception in order to hide
            // core compiler logic
            throw new CompileException(e.message, e.location, e.phase, e.file);
        }
        catch (Exception e) {
            throw new InternalToolException(e);
        }

    }

    static boolean hasFlag(String[] args, String flag) {
        if (args == null) return false;
        for (String arg : args) if (flag.equals(arg)) return true;
        return false;
    }

    /**
     * The source file named by {@code --source <path>}: it is stored in the module as
     * debug info, so that debuggers can find the source of running code.
     */
    static String sourceFile(String[] args) {
        if (args == null) return null;
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].equals("--source")) return args[i + 1];
        }
        return null;
    }

    /**
     * Stores the source file ({@code --source}) and, if the module has no name yet (no
     * {@code --module-name}), names it after the file.
     */
    static void applySourceFile(CompiledFile file, String[] args) {
        String source = sourceFile(args);
        if (source == null) return;
        file.setSourceFile(source);
        if (file.getModuleName() == null || file.getModuleName().isEmpty()) {
            String name = defaultModuleName(source);
            if (name != null) file.setModuleName(name);
        }
    }

    /**
     * The name the location of a source file gives its module ({@code --module-name <name>}): its path in the source
     * directory or library root, e.g. {@code src/games/tetris.tscript} is {@code games.tetris}.
     * {@code --library-module <name>} is the same (the name of a module of a library root).
     */
    static String moduleNameArgument(String[] args) {
        if (args == null) return null;
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].equals("--module-name") || args[i].equals("--library-module")) return args[i + 1];
        }
        return null;
    }

    /**
     * Names the module after its location ({@code --module-name}); without one, {@link #applySourceFile} names it after
     * the file.
     */
    static void applyModuleName(CompiledFile file, String[] args) {
        String name = moduleNameArgument(args);
        if (name != null && !name.isEmpty()) file.setModuleName(name);
    }

    /**
     * The name of the module of a source file that is in no source directory: the file
     * name without its extension ({@code src/main.tscript} is module {@code main}), or
     * {@code null} if that is no valid identifier (letters and '_', no keyword).
     */
    public static String defaultModuleName(String sourcePath) {
        if (sourcePath == null) return null;
        String name = java.nio.file.Path.of(sourcePath).getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        if (name.isEmpty()) return null;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            // letters, '_' and (not as first character) digits, as for identifiers
            if (!Character.isLetter(c) && c != '_' && (i == 0 || !Character.isDigit(c))) return null;
        }
        if (com.tscript.compiler.impl.parse.TscriptTokenType.fromLexeme(name) != com.tscript.compiler.impl.parse.TscriptTokenType.IDENTIFIER) {
            return null;
        }
        return name;
    }

    private static void check(TCTree tree){
        NamespaceMerger.merge(tree);
        PostSyntaxChecker.check(tree);
        ScopeChecker.check(tree);
        TypeChecker.check(tree);
        SymbolResolver.resolve(tree);
        // super class names may be names imported by use directives
        UseResolver.resolve(tree);
        HierarchyResolver.resolve(tree, new DottetClassNameFormatter());
        UsageApplier.apply(tree);
    }

}
