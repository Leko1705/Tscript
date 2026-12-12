package com.tscript.compiler.impl.generation.gen;

import com.tscript.compiler.impl.generation.compiled.instruction.Import;
import com.tscript.compiler.impl.generation.compiled.instruction.LoadExternal;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.TCTreeScanner;

import java.util.Iterator;

public class ImportGenerator extends TCTreeScanner<FunctionGenerator, Void> {

    private final Context context;

    public ImportGenerator(Context context) {
        this.context = context;
    }

    @Override
    public Void visitImport(TCTree.TCImportTree node, FunctionGenerator generator) {
        generator.newLine(node);

        // the whole chain: the runtime imports the longest prefix that is a module (e.g. the
        // module regex.foo) and loads the rest as members of it (e.g. threading.Thread)
        String name = node.accessChain.get(node.accessChain.size() - 1);
        generator.func.getInstructions().add(new Import(PoolPutter.putUtf8(context, String.join(".", node.accessChain))));
        generator.stackGrows();

        TCTree.TCVariableTree var = new TCTree.TCVariableTree(node.location, name);
        var.sym = node.sym;

        new AssignGenerator(generator, context, generator.func).visitVariable(var, null);

        return null;
    }

    @Override
    public Void visitFromImport(TCTree.TCFromImportTree node, FunctionGenerator generator) {
        generator.newLine(node);

        // as for 'import': 'from regex import foo' may import the module regex.foo
        java.util.List<String> chain = new java.util.ArrayList<>(node.fromChain);
        chain.addAll(node.importChain);
        String name = chain.get(chain.size() - 1);
        generator.func.getInstructions().add(new Import(PoolPutter.putUtf8(context, String.join(".", chain))));
        generator.stackGrows();

        TCTree.TCVariableTree var = new TCTree.TCVariableTree(node.location, name);
        var.sym = node.sym;

        new AssignGenerator(generator, context, generator.func).visitVariable(var, null);

        return null;
    }
}
