package com.tscript.compiler.impl.analyze;

import com.tscript.compiler.impl.utils.*;
import com.tscript.compiler.impl.utils.TCTree.*;
import com.tscript.compiler.source.utils.ClassNameFormatter;

import java.util.*;

public class HierarchyResolver {

    public static void resolve(TCTree tree, ClassNameFormatter fmt){
        Collector collector = new Collector();
        tree.accept(collector);

        final Hierarchy globalHierarchy = collector.globals;
        final Queue<CheckTask> laterTasks = collector.laterTasks;

        // apply inheritance to the symbols
        // and check for invalid inheritance, e.g.
        // super class not found or super is not a class
        for (CheckTask task : laterTasks) {

            // is the super class a name imported by a use directive before the class?
            Symbol.AliasSymbol alias = findAlias(task.tree);
            if (alias != null) {
                resolveImported(task, alias, fmt);
                continue;
            }

            // is the super class in the current defined local scope?
            Symbol sym = task.owner.resolve(task.superName.iterator());

            if (sym == null){
                // is the super class in the global scope?
                sym = globalHierarchy.resolve(task.superName.iterator());
            }

            if (sym != null
                    && (sym.kind == Symbol.Kind.CLASS
                        || sym.kind == Symbol.Kind.IMPORTED)){
                task.tree.sym.superClass = sym;
            }
            else {
                throwSuperClassNotFound(task, fmt);
            }

        }

        // check for infinite inheritance cycle
        Set<Symbol.ClassSymbol> done = new HashSet<>();
        for (Symbol.ClassSymbol clazz : collector.allClasses){
            if (done.contains(clazz))
                continue;
            traverseInheritancePath(clazz, done, new HashSet<>());
        }
    }

    /**
     * The alias (a name imported by a use directive) the first name of the super class name of the
     * class refers to, or null. As in the reference implementation, only the directives before the
     * class (in the source order) are considered; the innermost scope that declares or imports the
     * name wins.
     */
    private static Symbol.AliasSymbol findAlias(TCClassTree tree) {
        String name = tree.superName.get(0);
        for (Scope s = tree.sym.owner; s != null; s = s.enclosing) {
            if (UseResolver.declaredIn(s, name) != null) return null;
            Symbol.AliasSymbol alias = s.aliases.get(name);
            if (alias != null && isBefore(alias.directive, tree)) return alias;
        }
        return null;
    }

    /**
     * Whether the directive is before the class in the source: in the same file (a directive of
     * another file, e.g. an included one, is not considered).
     */
    private static boolean isBefore(TCUseTree directive, TCClassTree tree) {
        return Objects.equals(directive.location.file(), tree.location.file())
                && directive.location.startPos() < tree.location.startPos();
    }

    /** Resolves a super class name whose first name is imported by a use directive. */
    private static void resolveImported(CheckTask task, Symbol.AliasSymbol alias, ClassNameFormatter fmt) {
        TCClassTree tree = task.tree;
        UseResolver.Target target = UseResolver.targetOf(alias, tree.location);
        List<String> rest = tree.superName.subList(1, tree.superName.size());
        Symbol sym = target.sym();
        boolean imported = target.imported() || (sym != null && sym.kind == Symbol.Kind.IMPORTED);
        for (String member : rest) {
            // the members of an imported module are known at runtime only
            if (imported) continue;
            if (!(sym instanceof Symbol.ClassSymbol cls)) throwSuperClassNotFound(task, fmt);
            else sym = cls.subScope.symbols.get(member);
        }

        List<String> path = new ArrayList<>(target.path());
        path.addAll(rest);
        if (imported && target.root() != null && target.root().kind == Symbol.Kind.IMPORTED) {
            // loaded from the import at runtime
            tree.sym.superClass = target.root();
            tree.superPath = List.copyOf(path);
        }
        else if (sym instanceof Symbol.ClassSymbol cls && !cls.isNamespace) {
            tree.sym.superClass = cls;
            tree.superPath = List.copyOf(path);
        }
        else {
            throwSuperClassNotFound(task, fmt);
        }
    }

    private static void traverseInheritancePath(
            Symbol.ClassSymbol curr,
            Set<Symbol.ClassSymbol> done,
            Set<Symbol.ClassSymbol> visited) {

        if (visited.contains(curr))
            throw Errors.hasInfiniteInheritance(curr.location);

        done.add(curr);
        visited.add(curr);

        if (curr.superClass == null || curr.superClass.kind != Symbol.Kind.CLASS)
            return;

        traverseInheritancePath((Symbol.ClassSymbol) curr.superClass, done, visited);
    }

    private static void throwSuperClassNotFound(CheckTask task, ClassNameFormatter fmt){
        throw Errors.canNotFindClass(fmt.format(task.superName), task.tree.location);
    }
    
    private static class Hierarchy {
        private final Map<String, Hierarchy> children = new HashMap<>();
        private final Symbol symbol;
        public Hierarchy(Symbol symbol) {
            this.symbol = symbol;
        }
        public Hierarchy(){
            this(null);
        }

        public Symbol resolve(Iterator<String> itr) {
            if (!itr.hasNext()) return symbol;
            String className = itr.next();
            Hierarchy next = children.get(className);
            if (next == null) return null;
            return next.resolve(itr);
        }

    }

    
    private record CheckTask(TCClassTree tree, List<String> superName, Hierarchy owner) {
    }


    private static class Collector extends TCTreeScanner<Hierarchy, Void> {
        
        Hierarchy globals = new Hierarchy();
        Queue<CheckTask> laterTasks = new LinkedList<>();
        List<Symbol.ClassSymbol> allClasses = new ArrayList<>();

        @Override
        public Void visitRoot(TCRootTree node, Hierarchy unused) {
            scan(node.imports, globals);
            return super.visitRoot(node, globals);
        }

        @Override
        public Void visitClass(TCClassTree node, Hierarchy hierarchy) {
            Hierarchy classHierarchy = new Hierarchy(node.sym);
            hierarchy.children.put(node.getName(), classHierarchy);
            allClasses.add(node.sym);

            if (hasSuperClass(node))
                laterTasks.add(new CheckTask(node, node.superName, hierarchy));
            
            return super.visitClass(node, classHierarchy);
        }

        @Override
        public Void visitNamespace(TCNamespaceTree node, Hierarchy hierarchy) {
            Hierarchy namespaceHierarchy = new Hierarchy(node.sym);
            hierarchy.children.put(node.getName(), namespaceHierarchy);
            return super.visitNamespace(node, namespaceHierarchy);
        }

        @Override
        public Void visitImport(TCImportTree node, Hierarchy hierarchy) {
            String name = node.accessChain.get(node.accessChain.size()-1);
            Hierarchy unknownImportHierarchy = new Hierarchy(node.sym);
            hierarchy.children.put(name, unknownImportHierarchy);
            return null;
        }

        @Override
        public Void visitFromImport(TCFromImportTree node, Hierarchy hierarchy) {
            String name = node.importChain.get(node.importChain.size()-1);
            hierarchy.children.put(name, new Hierarchy(node.sym));
            return null;
        }

        @Override
        public Void visitFunction(TCFunctionTree node, Hierarchy hierarchy) {
            hierarchy = new Hierarchy(node.sym);
            return super.visitFunction(node, hierarchy);
        }

        @Override
        public Void visitLambda(TCLambdaTree node, Hierarchy hierarchy) {
            hierarchy = new Hierarchy();
            return super.visitLambda(node, hierarchy);
        }

        private static boolean hasSuperClass(TCClassTree node) {
            return node.superName != null && !node.superName.isEmpty();
        }
    }

}
