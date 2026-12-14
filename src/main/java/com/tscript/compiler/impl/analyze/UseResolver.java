package com.tscript.compiler.impl.analyze;

import com.tscript.compiler.impl.utils.*;
import com.tscript.compiler.impl.utils.Symbol.AliasSymbol;
import com.tscript.compiler.impl.utils.TCTree.*;
import com.tscript.compiler.source.tree.Modifier;
import com.tscript.compiler.source.utils.Location;
import com.tscript.runtime.core.Builtins;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Declares the names imported by use directives: every name becomes an {@link AliasSymbol} in the
 * aliases of the scope of its directive. {@code use namespace N;} declares an alias for every
 * (non-private) member of {@code N}, which must be a namespace whose members are known at compile
 * time (a namespace of the program or a builtin namespace).
 * <p>
 * Reports a name that is imported into a scope that declares the same name, a name imported twice
 * into a scope for different entities (the same entity on different paths is tolerated, as in the
 * reference implementation), and (on the top level) a name of a builtin. The names themselves are
 * resolved by the {@link UsageApplier}, super class names that are imported names by the
 * {@link HierarchyResolver} (which runs after this class).
 * <p>
 * A directive on the top level of a module or in a namespace is marked
 * ({@link TCUseTree#moduleLevel}): where its names are used in code that may run before it, the
 * UsageApplier gives the directive statement a flag (a global, see {@link TCUseTree#flagAddress})
 * that is set when it is executed and checked where the names are used.
 */
public class UseResolver {

    public static void resolve(TCTree tree) {
        tree.accept(new Resolver(), null);
    }

    /**
     * The result of following a path statically: a symbol, a builtin, or a value whose members are
     * not known at compile time ({@code imported} if it belongs to an imported module).
     * @param path the path with the names imported by use directives replaced by their paths (its
     *             root is a declared name or a builtin)
     * @param root the symbol of the root of the path, null if it is a builtin or was not found
     */
    record Target(Symbol sym, String builtin, boolean imported, List<String> path, Symbol root) {

        /** A member of this target. */
        Target member(Symbol memberSym, boolean memberImported, String name) {
            List<String> memberPath = new ArrayList<>(path);
            memberPath.add(name);
            return new Target(memberSym, null, memberImported, List.copyOf(memberPath), root);
        }

        /** Whether both targets are known to be the same entity. */
        boolean sameEntity(Target other) {
            if (sym != null || other.sym != null) return sym == other.sym;
            if (builtin != null || other.builtin != null) return java.util.Objects.equals(builtin, other.builtin);
            // a member that is only known at runtime: the same if it is reached on the same path
            // from the same root
            boolean sameRoot = root != null ? root == other.root
                    : other.root == null && Builtins.indexOf(path.get(0)) != -1;
            return sameRoot && path.equals(other.path);
        }
    }

    /**
     * The target of an alias: its path followed through the namespaces and classes known at compile
     * time, the names imported by use directives replaced by their paths. Used for super class names
     * that are imported by use directives.
     */
    static Target targetOf(AliasSymbol alias, Location location) {
        return new Resolver().follow(alias.path, alias.scope, alias.order, location, false);
    }

    private static class Resolver extends TCTreeScanner<Scope, Void> {

        /** the number of directives visited (in the source order) */
        private int order = 0;

        @Override
        public Void visitRoot(TCRootTree node, Scope unused) {
            int base = 0;
            for (Symbol sym : node.scope.symbols.values()) {
                if (sym.address != Symbol.NO_ADDRESS) base = Math.max(base, sym.address + 1);
            }
            node.useFlagBase = base;
            return super.visitRoot(node, node.scope);
        }

        @Override
        public Void visitClass(TCClassTree node, Scope scope) {
            return super.visitClass(node, node.sym.subScope);
        }

        @Override
        public Void visitNamespace(TCNamespaceTree node, Scope scope) {
            return super.visitNamespace(node, node.sym.subScope);
        }

        @Override
        public Void visitFunction(TCFunctionTree node, Scope scope) {
            return super.visitFunction(node, node.sym.subScope);
        }

        @Override
        public Void visitConstructor(TCConstructorTree node, Scope scope) {
            return super.visitConstructor(node, node.scope);
        }

        @Override
        public Void visitLambda(TCLambdaTree node, Scope scope) {
            for (TCClosureTree closure : node.closures)
                scan(closure.initializer, scope);
            scan(node.parameters, node.scope);
            scan(node.body, node.scope);
            return null;
        }

        @Override
        public Void visitBlock(TCBlockTree node, Scope scope) {
            return super.visitBlock(node, node.scope);
        }

        @Override
        public Void visitIfElse(TCIfElseTree node, Scope scope) {
            scan(node.condition, scope);
            scan(node.thenStatement, node.thenScope);
            scan(node.elseStatement, node.elseScope);
            return null;
        }

        @Override
        public Void visitWhileDoLoop(TCWhileDoTree node, Scope scope) {
            scan(node.condition, scope);
            scan(node.statement, node.scope);
            return null;
        }

        @Override
        public Void visitDoWhileLoop(TCDoWhileTree node, Scope scope) {
            scan(node.statement, node.scope);
            scan(node.condition, scope);
            return null;
        }

        @Override
        public Void visitForLoop(TCForLoopTree node, Scope scope) {
            return super.visitForLoop(node, node.scope);
        }

        @Override
        public Void visitTryCatch(TCTryCatchTree node, Scope scope) {
            scan(node.tryStatement, node.tryScope);
            scan(node.exceptionVar, node.exceptionVar.sym.owner);
            scan(node.catchStatement, node.exceptionVar.sym.owner);
            return null;
        }

        @Override
        public Void visitUse(TCUseTree node, Scope scope) {
            List<String> path = pathOf(node.used);
            int directiveOrder = order++;
            List<AliasSymbol> aliases = new ArrayList<>();

            if (node.name != null) {
                // validates the members of namespaces and classes on the path
                follow(path, scope, directiveOrder, node.location, false);
                declare(node, scope, node.name, path, directiveOrder, aliases);
            }
            else {
                for (String member : namespaceMembers(path, scope, directiveOrder, node.location)) {
                    List<String> memberPath = new ArrayList<>(path);
                    memberPath.add(member);
                    declare(node, scope, member, memberPath, directiveOrder, aliases);
                }
            }

            node.aliases = List.copyOf(aliases);
            boolean importsNames = false;
            for (AliasSymbol alias : aliases) {
                if (!isSelfAlias(alias.name, alias.path)) importsNames = true;
            }
            node.moduleLevel = importsNames && isModuleLevel(scope);
            return null;
        }

        private void declare(TCUseTree node, Scope scope, String name, List<String> path, int directiveOrder,
                             List<AliasSymbol> aliases) {
            boolean self = isSelfAlias(name, path);
            Symbol declared = declaredIn(scope, name);
            if (declared != null) {
                // 'use x;' after the declaration of x in the scope: nothing to do (x is x); before
                // it, x refers to an outer x, which conflicts with the declaration
                if (self && !declaredAfter(declared, node)) return;
                throw Errors.useConflictsWithDeclaration(name, node.location);
            }
            AliasSymbol existing = scope.aliases.get(name);
            if (existing != null) {
                // the same entity imported twice is tolerated (as in the reference implementation),
                // also if it is reached on different paths (e.g. 'use A.B; use A.B.x; use B.x;')
                if (existing.path.equals(path)) return;
                Target previous = follow(existing.path, existing.scope, existing.order, node.location, false);
                Target current = follow(path, scope, directiveOrder, node.location, false);
                if (previous.sameEntity(current)) return;
                throw Errors.useConflictsWithUse(name, node.location);
            }
            if (!self && scope.kind == Scope.Kind.GLOBAL && Builtins.indexOf(name) != -1)
                throw Errors.useConflictsWithBuiltin(name, node.location);

            AliasSymbol alias = new AliasSymbol(name, path, node, scope, directiveOrder);
            scope.aliases.put(name, alias);
            aliases.add(alias);
        }

        /** The names imported by {@code use namespace path;}. */
        private List<String> namespaceMembers(List<String> path, Scope scope, int directiveOrder, Location location) {
            String fullName = String.join(".", path);
            Target target = follow(path, scope, directiveOrder, location, true);

            if (target.sym instanceof Symbol.ClassSymbol cls && cls.isNamespace) {
                TreeSet<String> names = new TreeSet<>();
                for (Symbol member : cls.subScope.symbols.values()) {
                    if (!member.isPrivate()) names.add(member.name);
                }
                return new ArrayList<>(names);
            }
            if (target.builtin != null && Builtins.isNamespace(target.builtin))
                return Builtins.namespaceMembers(target.builtin);
            if (target.imported)
                throw Errors.canNotUseNamespaceOfImport(fullName, location);
            throw Errors.notANamespace(fullName, location);
        }

        /**
         * Follows a path through the namespaces and classes known at compile time.
         * @param strict if the root must be found (else a root that is not found statically, e.g. an
         *               inherited member, is left to the UsageApplier)
         */
        private Target follow(List<String> path, Scope scope, int directiveOrder, Location location, boolean strict) {
            Target target = root(path.get(0), scope, directiveOrder, location, strict);
            for (int i = 1; i < path.size(); i++) {
                String member = path.get(i);
                if (target.sym instanceof Symbol.ClassSymbol cls) {
                    Symbol sym = cls.subScope.symbols.get(member);
                    if (sym == null) {
                        // inherited static members are looked up at runtime (the super classes are
                        // not resolved yet: they may be names imported by use directives)
                        if (!cls.isNamespace && cls.declaresSuperClass) {
                            target = target.member(null, false, member);
                            continue;
                        }
                        throw Errors.noSuchMemberFound(location, String.join(".", path.subList(0, i)), member);
                    }
                    if (sym.isPrivate() && !isInside(scope, cls.subScope))
                        throw Errors.memberIsNotVisible(location, Modifier.PRIVATE, member);
                    target = target.member(sym, false, member);
                }
                else if (target.sym != null && target.sym.kind == Symbol.Kind.IMPORTED || target.imported) {
                    target = target.member(null, true, member);
                }
                else {
                    target = target.member(null, false, member);
                }
            }
            return target;
        }

        private Target root(String name, Scope scope, int directiveOrder, Location location, boolean strict) {
            for (Scope s = scope; s != null; s = s.enclosing) {
                AliasSymbol alias = s.aliases.get(name);
                if (alias != null && visibleForRoot(alias, s, scope, directiveOrder))
                    return follow(alias.path, alias.scope, alias.order, location, strict);
                Symbol sym = s.symbols.get(name);
                if (sym != null) return new Target(sym, null, false, List.of(name), sym);
            }
            if (Builtins.indexOf(name) != -1) return new Target(null, name, false, List.of(name), null);
            if (strict) throw Errors.canNotFindSymbol(name, location);
            return new Target(null, null, false, List.of(name), null);
        }

    }

    /**
     * While the root of the path of a directive is looked up: whether an alias declared in the
     * given scope is visible. The aliases of the scope of the directive and of enclosing blocks and
     * functions are visible if their directive is before it in the source order, the aliases of
     * enclosing namespaces and of the top level are always visible.
     */
    static boolean visibleForRoot(AliasSymbol alias, Scope declaringScope, Scope directiveScope, int directiveOrder) {
        if (declaringScope == directiveScope || isLocal(declaringScope))
            return alias.order < directiveOrder;
        return true;
    }

    /** {@code use x;}: an alias of the name itself. */
    static boolean isSelfAlias(String name, List<String> path) {
        return path.size() == 1 && path.get(0).equals(name);
    }

    /** Whether the scope is a block, function or lambda (code that runs in the order of the source). */
    static boolean isLocal(Scope scope) {
        return scope.kind == Scope.Kind.LOCAL || scope.kind == Scope.Kind.FUNCTION || scope.kind == Scope.Kind.LAMBDA;
    }

    /** The top level of a module or a namespace. */
    static boolean isModuleLevel(Scope scope) {
        return scope.kind == Scope.Kind.GLOBAL
                || (scope.kind == Scope.Kind.CLASS && ((Scope.ClassScope) scope).sym.isNamespace);
    }

    /** The symbol of the name declared in the scope (for a function body: also its parameters), or null. */
    static Symbol declaredIn(Scope scope, String name) {
        Symbol sym = scope.symbols.get(name);
        if (sym != null) return sym;
        if (scope.kind == Scope.Kind.LOCAL
                && (scope.enclosing.kind == Scope.Kind.FUNCTION || scope.enclosing.kind == Scope.Kind.LAMBDA))
            return scope.enclosing.symbols.get(name);
        return null;
    }

    /** Whether the symbol is declared after the directive in the source (in the same file). */
    private static boolean declaredAfter(Symbol sym, TCUseTree directive) {
        Location declaration = sym.location;
        return declaration != null && java.util.Objects.equals(declaration.file(), directive.location.file())
                && declaration.startPos() > directive.location.startPos();
    }

    private static boolean isInside(Scope scope, Scope outer) {
        for (Scope s = scope; s != null; s = s.enclosing) {
            if (s == outer) return true;
        }
        return false;
    }

    /** The names of {@code a.b.c} (the parser only allows such paths in use directives). */
    static List<String> pathOf(TCExpressionTree used) {
        List<String> path = new ArrayList<>();
        TCExpressionTree e = used;
        while (e instanceof TCMemberAccessTree access) {
            path.add(0, access.memberName);
            e = access.expression;
        }
        path.add(0, ((TCVariableTree) e).name);
        return path;
    }

}
