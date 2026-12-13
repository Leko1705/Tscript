package com.tscript.compiler.impl.generation.gen.adapter;

import com.tscript.compiler.impl.utils.TCTree;

import java.util.List;
import java.util.Set;

public class LambdaFunction extends TCTree.TCFunctionTree {

    /** The captured values: members 0..n-1 of the lambda, copied into the locals 0..n-1 when it is called. */
    public final List<? extends TCClosureTree> closures;

    public LambdaFunction(TCLambdaTree tree, String name) {
        super(
                tree.getLocation(),
                name,
                new TCModifiersTree(tree.getLocation(), Set.of()),
                tree.parameters,
                tree.body);
        this.closures = tree.closures;
    }
}
