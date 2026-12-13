package com.tscript.compiler.impl.generation.gen;

import com.tscript.compiler.impl.generation.compiled.GlobalVariable;
import com.tscript.compiler.impl.generation.compiled.instruction.*;
import com.tscript.compiler.impl.generation.gen.adapter.NamespaceClass;
import com.tscript.compiler.impl.generation.gen.adapter.ScriptMainFunc;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.Visibility;
import com.tscript.compiler.impl.utils.TCTreeScanner;
import com.tscript.compiler.source.tree.DefinitionTree;
import com.tscript.compiler.source.tree.Modifier;
import com.tscript.compiler.source.tree.StatementTree;
import com.tscript.compiler.source.tree.Tree;

import java.util.ArrayList;
import java.util.List;

public class FileGenerator extends TCTreeScanner<Void, Void> {

    private final CompFile file = new CompFile();
    private final Context context = new Context(file);

    private final List<Instruction> preloadInstructions = new ArrayList<>();

    private TCTree.TCFunctionTree mainFunction = null;

    public CompFile getCompiled(){
        return file;
    }

    @Override
    public Void visitRoot(TCTree.TCRootTree node, Void unused) {
        file.moduleName = node.moduleName;
        if (file.moduleName == null)
            file.moduleName = "";


        registerGlobalVariables(node, file.getGlobalVariables());
        registerUseFlags(node, file.getGlobalVariables());

        for (TCTree.TCDefinitionTree def : node.definitions)
            def.accept(this, null);


        FunctionGenerator generator;
        if (mainFunction != null) {
            generator = new FunctionGenerator(context, mainFunction);
        }
        else {
            TCTree.TCFunctionTree mainFunc = new ScriptMainFunc(node.statements);
            generator = new FunctionGenerator(context, mainFunc);
        }
        generator.stackGrows();
        generator.stackShrinks();

        ImportGenerator importGenerator = new ImportGenerator(context);
        for (TCTree imp : node.imports)
            importGenerator.scan(imp, generator);

        file.entryPoint = generator.addInstructions(preloadInstructions).genBody().genReturn(null).complete();
        return null;
    }


    private void registerGlobalVariables(TCTree.TCRootTree node, List<GlobalVariable> globals){
        GlobalRegistry reg = new GlobalRegistry();

        for (Tree importTree : node.getImports())
            importTree.accept(reg, globals);

        for (DefinitionTree definitionTree : node.getDefinitions())
            definitionTree.accept(reg, globals);

        for (StatementTree statement : node.getStatements())
            statement.accept(reg, globals);
    }


    /** The flags of the use directives on the top level and in namespaces (see TCUseTree#flagAddress). */
    private void registerUseFlags(TCTree.TCRootTree node, List<GlobalVariable> globals) {
        if (node.useFlagCount == 0) return;
        if (globals.size() != node.useFlagBase)
            throw new IllegalStateException("the flags of the use directives do not follow the globals");
        for (int i = 0; i < node.useFlagCount; i++)
            globals.add(new GlobalVariable("use#" + i, true, Visibility.PRIVATE));
    }

    @Override
    public Void visitFunction(TCTree.TCFunctionTree node, Void unused) {
        if (node.getName().equals("__main__")){
            // handle main function at the end when all
            // global loadings are detected and generated
            mainFunction = node;
            return null;
        }

        if (node.getModifiers().getFlags().contains(Modifier.NATIVE)){
            preloadInstructions.add(new LoadNative(GenUtils.registerNative(context, node)));
        }
        else {
            FunctionGenerator generator = new FunctionGenerator(context, node);
            int index = generator.genParams().genBody().genReturn(null).complete();
            preloadInstructions.add(new LoadVirtual(index));
        }
        preloadInstructions.add(new StoreGlobal(node.sym.address));
        return null;
    }

    @Override
    public Void visitClass(TCTree.TCClassTree node, Void unused) {
        ClassGenerator generator = new ClassGenerator(context, node);
        int index = generator.generate();
        preloadInstructions.addAll(GenUtils.genTypeLoading(context, node, index));
        preloadInstructions.add(new StoreGlobal(node.sym.address));
        return null;
    }

    @Override
    public Void visitNamespace(TCTree.TCNamespaceTree node, Void unused) {
        return visitClass(new NamespaceClass(node), null);
    }

}
