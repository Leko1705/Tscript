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
            String declaredModule = lower.getModuleName();
            applyModuleName(lower, declaredModule, args);
            applySourceFile(lower, args);
            applyLibraryModule(lower, declaredModule, args);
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
     * Stores the source file ({@code --source}) and, if the file has no {@code module}
     * declaration, names the module after the file.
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
     * The name the location of a project's source file gives its module ({@code --module-name <name>}):
     * its path in the source directory, e.g. {@code src/games/tetris.tscript} is {@code games.tetris}.
     */
    static String moduleNameArgument(String[] args) {
        if (args == null) return null;
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].equals("--module-name")) return args[i + 1];
        }
        return null;
    }

    /**
     * Names a module without a {@code module} declaration after its location ({@code --module-name}).
     * A declaration that names another module is kept: the project runner warns about it.
     */
    static void applyModuleName(CompiledFile file, String declared, String[] args) {
        String name = moduleNameArgument(args);
        if (name == null || name.isEmpty()) return;
        if (declared == null || declared.isEmpty()) file.setModuleName(name);
    }

    /**
     * The name a module of a library root must have ({@code --library-module <name>}): its
     * path in the root, e.g. {@code regex/foo.tscript} is module {@code regex.foo}.
     */
    static String libraryModule(String[] args) {
        if (args == null) return null;
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].equals("--library-module")) return args[i + 1];
        }
        return null;
    }

    /**
     * Names a module of a library root after its path, or checks that its {@code module}
     * declaration agrees with the path.
     */
    static void applyLibraryModule(CompiledFile file, String declared, String[] args) {
        String expected = libraryModule(args);
        if (expected == null) return;
        if (declared != null && !declared.isEmpty() && !declared.equals(expected)) {
            throw new CompileException("the module is declared as '" + declared + "' but its location in the library makes it module '"
                    + expected + "'; declare it as 'module " + expected + ";'", new Location(0, 0, 1), Phase.CHECKING, sourceFile(args));
        }
        file.setModuleName(expected);
    }

    /**
     * The name of the module of a source file without a {@code module} declaration: the file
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
        PostSyntaxChecker.check(tree);
        ScopeChecker.check(tree);
        TypeChecker.check(tree);
        SymbolResolver.resolve(tree);
        HierarchyResolver.resolve(tree, new DottetClassNameFormatter());
        UsageApplier.apply(tree);
    }

}
