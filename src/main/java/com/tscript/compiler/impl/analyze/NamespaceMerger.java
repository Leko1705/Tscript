package com.tscript.compiler.impl.analyze;

import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.TCTree.*;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Merges namespaces declared more than once in the same scope, as in the reference
 * implementation: {@code namespace N { var a; } namespace N { var b; }} declares one namespace
 * {@code N} with the members {@code a} and {@code b}.
 */
public final class NamespaceMerger {

    private NamespaceMerger() {
    }

    public static void merge(TCTree tree) {
        if (tree instanceof TCRootTree root) mergeAll(root.definitions);
    }

    @SuppressWarnings("unchecked")
    private static void mergeAll(List<? extends TCTree> definitions) {
        Map<String, TCNamespaceTree> first = new HashMap<>();
        Iterator<? extends TCTree> it = definitions.iterator();
        while (it.hasNext()) {
            if (!(it.next() instanceof TCNamespaceTree namespace)) continue;
            TCNamespaceTree opened = first.putIfAbsent(namespace.name, namespace);
            if (opened != null) {
                ((List<TCTree>) opened.definitions).addAll(namespace.definitions);
                ((List<TCStatementTree>) opened.statements).addAll(namespace.statements);
                it.remove();
            }
        }
        for (TCTree definition : definitions) {
            if (definition instanceof TCNamespaceTree namespace) mergeAll(namespace.definitions);
            else if (definition instanceof TCClassTree cls) mergeAll(cls.members);
        }
    }
}
