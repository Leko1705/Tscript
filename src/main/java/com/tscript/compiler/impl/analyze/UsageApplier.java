package com.tscript.compiler.impl.analyze;

import com.tscript.compiler.impl.utils.*;
import com.tscript.compiler.source.tree.Modifier;
import com.tscript.compiler.source.tree.ThisTree;
import com.tscript.compiler.source.utils.Location;
import com.tscript.runtime.core.Builtins;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

public class UsageApplier {

    public static void apply(TCTree tree){
        tree.accept(new Checker());
    }

    private static class Checker extends TCTreeScanner<Scope, Void> {

        private boolean inStaticContext = false;
        private boolean inSuperConstructorParams = false;
        
        /** The use directives in blocks, functions and lambdas that were passed (in source order). */
        private final Set<Symbol.AliasSymbol> passedAliases = new HashSet<>();

        /**
         * The use directives on the top level or in a namespace that are executed before the code
         * that is checked (code of the same function, after the directive).
         */
        private Set<TCTree.TCUseTree> executedDirectives = new HashSet<>();

        /** The directive statements (their first trees) that are checked somewhere, in source order. */
        private final Set<TCTree.TCUseTree> checkedDirectives = new LinkedHashSet<>();

        /** While the root of the path of an alias is resolved: the alias. */
        private Symbol.AliasSymbol resolvingRootOf = null;

        /**
         * Whether the root of the path of an alias is resolved where the alias is used (the check
         * for variables used before their declaration was done where the directive is).
         */
        private boolean skipEarlyUseCheck = false;

        /** The variables whose declaration was not reached yet (in the order of the source code). */
        private final Set<Symbol> undeclared = new HashSet<>();

        /** The variables whose initializer is checked. */
        private final Set<Symbol> initializing = new HashSet<>();

        @Override
        public Void visitRoot(TCTree.TCRootTree node, Scope unused) {
            node.accept(new TCTreeScanner<Void, Void>() {
                @Override
                public Void visitVarDef(TCTree.TCVarDefTree def, Void unused) {
                    if (isCheckedForEarlyUse(def.sym)) undeclared.add(def.sym);
                    return super.visitVarDef(def, unused);
                }
            }, null);
            scan(node.imports, node.scope);
            scan(node.definitions, node.scope);
            scan(node.statements, node.scope);

            // only the directives that are checked somewhere need a flag
            int flag = node.useFlagBase;
            for (TCTree.TCUseTree directive : checkedDirectives)
                directive.flagAddress = flag++;
            node.useFlagCount = flag - node.useFlagBase;
            return null;
        }

        @Override
        public Void visitClass(TCTree.TCClassTree node, Scope scope) {
            Set<TCTree.TCUseTree> prevExecuted = executedDirectives;
            executedDirectives = new HashSet<>();
            super.visitClass(node, node.sym.subScope);
            executedDirectives = prevExecuted;
            return null;
        }

        @Override
        public Void visitFunction(TCTree.TCFunctionTree node, Scope unused) {
            Set<TCTree.TCUseTree> prevExecuted = executedDirectives;
            executedDirectives = new HashSet<>();
            boolean prev = inStaticContext;
            inStaticContext = node.modifiers.flags.contains(Modifier.STATIC);
            super.visitFunction(node, node.sym.subScope);
            inStaticContext = prev;
            executedDirectives = prevExecuted;
            return null;
        }

        @Override
        public Void visitConstructor(TCTree.TCConstructorTree node, Scope scope) {
            Set<TCTree.TCUseTree> prevExecuted = executedDirectives;
            executedDirectives = new HashSet<>();
            scan(node.modifiers, node.scope);
            scan(node.parameters, node.scope);
            boolean prevStat = inStaticContext;
            inStaticContext = false;
            inSuperConstructorParams = true;
            scan(node.superArgs, node.scope);
            inStaticContext = prevStat;
            inSuperConstructorParams = false;
            scan(node.body, scope);
            executedDirectives = prevExecuted;
            return null;
        }

        @Override
        public Void visitLambda(TCTree.TCLambdaTree node, Scope scope) {
            Set<TCTree.TCUseTree> prevExecuted = executedDirectives;
            executedDirectives = new HashSet<>();
            // the initializers of the closures are evaluated where the lambda is created
            for (TCTree.TCClosureTree closure : node.closures)
                scan(closure.initializer, scope);
            scan(node.parameters, node.scope);
            scan(node.body, node.scope);
            executedDirectives = prevExecuted;
            return null;
        }

        @Override
        public Void visitNamespace(TCTree.TCNamespaceTree node, Scope unused) {
            Set<TCTree.TCUseTree> prevExecuted = executedDirectives;
            executedDirectives = new HashSet<>();
            super.visitNamespace(node, node.sym.subScope);
            executedDirectives = prevExecuted;
            return null;
        }

        @Override
        public Void visitBlock(TCTree.TCBlockTree node, Scope unused) {
            super.visitBlock(node, node.scope);
            return null;
        }

        @Override
        public Void visitIfElse(TCTree.TCIfElseTree node, Scope scope) {
            scan(node.condition, scope);
            scan(node.thenStatement, node.thenScope);
            scan(node.elseStatement, node.elseScope);
            return null;
        }

        @Override
        public Void visitWhileDoLoop(TCTree.TCWhileDoTree node, Scope scope) {
            scan(node.condition, scope);
            scan(node.statement, node.scope);
            return null;
        }

        @Override
        public Void visitDoWhileLoop(TCTree.TCDoWhileTree node, Scope scope) {
            scan(node.statement, node.scope);
            scan(node.condition, scope);
            return null;
        }

        @Override
        public Void visitForLoop(TCTree.TCForLoopTree node, Scope scope) {
            super.visitForLoop(node, node.scope);
            return null;
        }

        @Override
        public Void visitTryCatch(TCTree.TCTryCatchTree node, Scope scope) {
            scan(node.tryStatement, node.tryScope);
            scan(node.exceptionVar, node.exceptionVar.sym.owner);
            scan(node.catchStatement, node.exceptionVar.sym.owner);
            return null;
        }

        @Override
        public Void visitVarDef(TCTree.TCVarDefTree node, Scope scope) {
            initializing.add(node.sym);
            super.visitVarDef(node, scope);
            initializing.remove(node.sym);
            undeclared.remove(node.sym);
            return null;
        }

        /**
         * Whether a variable can be used above its declaration by mistake: the variables of the
         * code of the global scope, of functions and of namespaces (not the fields of classes).
         */
        private static boolean isCheckedForEarlyUse(Symbol sym) {
            if (sym == null || sym.kind != Symbol.Kind.VARIABLE || sym.owner == null) return false;
            if (sym.owner instanceof Scope.ClassScope cls) return cls.sym.isNamespace;
            return true;
        }

        /**
         * Whether the code at the scope of a use runs with the code that declares the symbol
         * (and not later, e.g. in a function or a lambda declared there).
         */
        private static boolean inDeclaringCode(Scope use, Scope owner) {
            for (Scope s = use; s != null; s = s.enclosing) {
                if (s == owner) return true;
                if (s.kind == Scope.Kind.FUNCTION || s.kind == Scope.Kind.LAMBDA || s.kind == Scope.Kind.CLASS)
                    return false;
            }
            return false;
        }

        /**
         * A variable used above its declaration (in the same code) is the variable of the same
         * name outside of the block, as in the reference implementation; without one it is an error.
         */
        private Void checkEarlyUse(TCTree.TCVariableTree node, Symbol sym) {
            if (initializing.contains(sym))
                throw Errors.canNotUseVariableInItsInitializer(node.name, node.location);
            Scope outside = sym.owner.kind == Scope.Kind.LOCAL ? sym.owner.enclosing : null;
            if (outside != null && outside.accept(new SimpleSymbolResolver(node.name)) != null)
                return visitVariable(node, outside);
            throw Errors.canNotUseVariableBeforeDeclaration(node.name, node.location);
        }

        @Override
        public Void visitVariable(TCTree.TCVariableTree node, Scope scope) {
            
            Symbol.AliasSymbol alias = findAlias(scope, node.name);
            if (alias != null) {
                if (UseResolver.isLocal(alias.scope) && !passedAliases.contains(alias))
                    throw Errors.usedBeforeUseDirective(node.name, node.location);
                node.sym = alias;
                node.alias = resolveAlias(alias, scope, node.location, true);
                if (alias.isChecked() && !executedDirectives.contains(alias.directive.group)) {
                    node.useCheck = alias.directive.group;
                    checkedDirectives.add(node.useCheck);
                }
                return null;
            }

            boolean hasSuperClass = hasSuperClass(scope);
            boolean superClassIsImported = hasSuperClass && superClassIsImported(scope);

            Symbol sym = scope.accept(new SimpleSymbolResolver(node.getName()));
            if (sym == null && hasSuperClass && !superClassIsImported){
                if (scope.owner.sym.superClass.kind == Symbol.Kind.CLASS){
                    Symbol.ClassSymbol superSym = (Symbol.ClassSymbol) scope.owner.sym.superClass;
                    sym = superSym.subScope.accept(new SuperSymbolResolver(node.getName()));
                    if (sym != null){
                        if (sym.modifiers.contains(Modifier.PRIVATE)) {
                            // a class nested in its superclass sees the private static members
                            Symbol outer = findInEnclosingClasses(scope.owner, node.name);
                            if (outer == null || !outer.isStatic())
                                throw Errors.memberIsNotVisible(node.location, Modifier.PRIVATE, node.name);
                            node.sym = outer;
                            node.inEnclosingClass = true;
                            return null;
                        }
                        if (inSuperConstructorParams)
                            throw Errors.canNotUseBeforeConstructorCalled(node.location, node.name);
                        sym = sym.clone();
                        sym.inSuperClass = true;
                    }
                }

            }

            if (sym == null || sym.owner == null || sym.owner.kind == Scope.Kind.GLOBAL) {
                // the static members of the enclosing classes of a nested class
                Symbol outer = findInEnclosingClasses(scope.owner, node.name);
                if (outer != null) {
                    if (!outer.isStatic())
                        throw Errors.canNotAccessInstanceMemberOfEnclosingClass(node.name, node.location);
                    node.sym = outer;
                    node.inEnclosingClass = true;
                    return null;
                }
            }

            if (sym == null && hasSuperClass && superClassIsImported) {
                node.sym = new Symbol.UnknownSymbol(node.name, node.location);
                return null;
            }

            if (scope.owner != null && scope.owner.sym.name.equals(node.name)){
                node.sym = scope.owner.sym;
                return null;
            }

            if (sym == null) {
                if (Builtins.indexOf(node.name) != -1){
                    node.sym = new Symbol.Builtin(node.name, node.location);
                    return null;
                }
                else if (findInaccessibleOuterLocal(scope, node.name) != null) {
                    throw Errors.canNotAccessOuterLocal(node.getName(), node.location);
                }
                else {
                    throw Errors.canNotFindSymbol(node.getName(), node.location);
                }
            }

            if (!skipEarlyUseCheck && undeclared.contains(sym) && inDeclaringCode(scope, sym.owner))
                return checkEarlyUse(node, sym);

            node.sym = sym;

            if (sym.owner == scope.enclosing){
                // in current class (static members exist before the object is constructed)
                if (inSuperConstructorParams && !sym.modifiers.contains(Modifier.STATIC))
                    throw Errors.canNotUseBeforeConstructorCalled(node.location, node.name);
            }
            if (inStaticContext
                    && sym.owner.kind == Scope.Kind.CLASS
                    && !sym.modifiers.contains(Modifier.STATIC)){
                throw Errors.canNotAccessFromStaticContext(node.location);
            }

            return null;
        }

        @Override
        public Void visitSuper(TCTree.TCSuperTree node, Scope scope) {
            if (inSuperConstructorParams)
                throw Errors.canNotUseBeforeConstructorCalled(node.location, "super");

            Scope.ClassScope currClass = scope.owner;

            if (!hasSuperClass(scope)){
                throw Errors.invalidSuperAccessFound(node.location, currClass.sym.name);
            }

            if (superClassIsImported(scope))
                return null;

            // has at least a super class
            Symbol sym = null;
            if (currClass.sym.superClass.kind == Symbol.Kind.CLASS){
                Symbol.ClassSymbol superSym = (Symbol.ClassSymbol) currClass.sym.superClass;
                sym = superSym.subScope.accept(new SuperSymbolResolver(node.getName()));
            }

            if (sym != null){
                if (sym.modifiers.contains(Modifier.PRIVATE)){
                    throw Errors.memberIsNotVisible(node.location, Modifier.PRIVATE, node.name);
                }
                sym = sym.clone();
                sym.inSuperClass = true;
            }
            else {
                throw Errors.noSuchMemberFound(node.location, currClass.sym.superClass.name, node.name);
            }

            return null;
        }

        /**
         * Searches the classes (not namespaces) a nested class is declared in, from the inside out.
         */
        private static Symbol findInEnclosingClasses(Scope.ClassScope cls, String name) {
            while (cls != null && cls.enclosing != null && cls.enclosing.kind == Scope.Kind.CLASS) {
                Scope.ClassScope enclosing = (Scope.ClassScope) cls.enclosing;
                if (!enclosing.sym.isNamespace) {
                    Symbol sym = enclosing.symbols.get(name);
                    if (sym != null) return sym;
                }
                cls = enclosing;
            }
            return null;
        }

        private static boolean hasSuperClass(Scope scope){
            if (scope.owner == null || scope.owner.kind != Scope.Kind.CLASS)
                return false;
            Scope.ClassScope clsScope = scope.owner;
            return clsScope.sym.superClass != null;
        }

        private static boolean superClassIsImported(Scope scope){
            while (scope.owner.sym.superClass != null){
                if (scope.owner.sym.superClass.kind == Symbol.Kind.IMPORTED)
                    return true;
                scope = ((Symbol.ClassSymbol)scope.owner.sym.superClass).subScope;
            }
            return false;
        }

        @Override
        public Void visitMemberAccess(TCTree.TCMemberAccessTree node, Scope scope) {
            super.visitMemberAccess(node, scope);
            if (node.expression instanceof ThisTree){
                Scope.ClassScope clsScope = scope.owner;
                // in a lambda 'this' is the lambda itself (as in the reference
                // implementation): the member is looked up at runtime
                if (clsScope == null)
                    return null;
                node.sym = clsScope.symbols.get(node.memberName);
                if (node.sym == null && hasSuperClass(scope)) {
                    // like in the reference implementation, 'this.x' also finds the
                    // (non-private) members inherited from the super classes
                    if (superClassIsImported(scope))
                        return null; // resolved dynamically at runtime
                    Symbol.ClassSymbol superSym = (Symbol.ClassSymbol) clsScope.sym.superClass;
                    Symbol sym = superSym.subScope.accept(new SuperSymbolResolver(node.memberName));
                    if (sym != null) {
                        if (sym.modifiers.contains(Modifier.PRIVATE))
                            throw Errors.memberIsNotVisible(node.location, Modifier.PRIVATE, node.memberName);
                        sym = sym.clone();
                        sym.inSuperClass = true;
                        node.sym = sym;
                    }
                }
                if (node.sym == null)
                    throw Errors.noSuchMemberFound(node.location, clsScope.sym.name, node.memberName);
            }
            return null;
        }

        @Override
        public Void visitAssign(TCTree.TCAssignTree node, Scope scope) {
            super.visitAssign(node, scope);
            if (node.left instanceof TCTree.TCVariableTree variable) {
                // a name imported by a use directive is assigned like its path
                TCTree.TCExpressionTree target = variable;
                while (target instanceof TCTree.TCVariableTree v && v.alias != null) target = v.alias;
                if (target instanceof TCTree.TCVariableTree v
                        && v.sym != null && v.sym.kind == Symbol.Kind.BUILTIN) {
                    throw Errors.canNotAssignToBuiltin(variable.name, variable.location);
                }
            }
            return null;
        }

        @Override
        public Void visitThis(TCTree.TCThisTree node, Scope scope) {
            if (inSuperConstructorParams)
                throw Errors.canNotUseBeforeConstructorCalled(node.location, "this");
            return null;
        }

        @Override
        public Void visitUse(TCTree.TCUseTree node, Scope scope) {
            // the paths are resolved where the directive is (reports names that can not be found
            // also if the imported names are not used)
            for (Symbol.AliasSymbol alias : node.aliases)
                resolveAlias(alias, scope, node.location, false);
            for (Symbol.AliasSymbol alias : node.aliases)
                passedAliases.add(alias);
            if (node.moduleLevel)
                executedDirectives.add(node.group);
            return null;
        }

        /**
         * Finds the alias (a name imported by a use directive) the name refers to in the scope:
         * the innermost scope that declares or imports the name wins.
         */
        private Symbol.AliasSymbol findAlias(Scope scope, String name) {
            Symbol declared = scope.accept(new SimpleSymbolResolver(name));
            for (Scope s = scope; s != null; s = s.enclosing) {
                if (declared != null && declared.owner == s) return null;
                Symbol.AliasSymbol alias = s.aliases.get(name);
                if (alias != null && (resolvingRootOf == null
                        || UseResolver.visibleForRoot(alias, s, resolvingRootOf.scope, resolvingRootOf.order)))
                    return alias;
                if (s instanceof Scope.ClassScope cls && !cls.sym.isNamespace
                        && cls.sym.superClass instanceof Symbol.ClassSymbol superSym
                        && superSym.subScope.accept(new SuperSymbolResolver(name)) != null)
                    return null; // an inherited member (the class is the inner scope)
            }
            return null;
        }

        /**
         * The expression an alias stands for: its path, whose root is resolved in the scope of the
         * directive (among the names declared and imported before the directive).
         * @param occurrence true where the alias is used, false where the directive is
         */
        private TCTree.TCExpressionTree resolveAlias(Symbol.AliasSymbol alias, Scope scope, Location location,
                                                    boolean occurrence) {
            TCTree.TCVariableTree root = new TCTree.TCVariableTree(location, alias.path.get(0));
            Symbol.AliasSymbol prevResolving = resolvingRootOf;
            boolean prevSkip = skipEarlyUseCheck;
            resolvingRootOf = alias;
            skipEarlyUseCheck = occurrence;
            try {
                visitVariable(root, alias.scope);
            }
            finally {
                resolvingRootOf = prevResolving;
                skipEarlyUseCheck = prevSkip;
            }

            if (dependsOnLocal(root) && functionOf(alias.scope) != functionOf(scope))
                throw Errors.canNotAccessOuterLocal(alias.name, location);

            TCTree.TCExpressionTree expression = root;
            for (int i = 1; i < alias.path.size(); i++)
                expression = new TCTree.TCMemberAccessTree(location, expression, alias.path.get(i));
            return expression;
        }

        /** Whether the root of the (resolved) variable is a local variable (also through aliases). */
        private static boolean dependsOnLocal(TCTree.TCVariableTree variable) {
            if (variable.alias != null) return dependsOnLocal(rootOf(variable.alias));
            Symbol sym = variable.sym;
            if (sym == null) return false;
            if (sym.kind == Symbol.Kind.CLOSURE) return true;
            return sym.owner != null && UseResolver.isLocal(sym.owner)
                    && sym.kind != Symbol.Kind.ALIAS && sym.kind != Symbol.Kind.BUILTIN;
        }

        private static TCTree.TCVariableTree rootOf(TCTree.TCExpressionTree expression) {
            while (expression instanceof TCTree.TCMemberAccessTree access) expression = access.expression;
            return (TCTree.TCVariableTree) expression;
        }

        /** The function, lambda, class (namespace) or top level the code of the scope belongs to. */
        private static Scope functionOf(Scope scope) {
            Scope s = scope;
            while (s.kind == Scope.Kind.LOCAL) s = s.enclosing;
            return s;
        }

    }


    private record SimpleSymbolResolver(String name) implements Scope.Visitor<Symbol> {

        @Override
        public Symbol visitGlobal(Scope.GlobalScope scope) {
            return scope.symbols.get(name);
        }

        @Override
        public Symbol visitLocal(Scope.LocalScope scope) {
            Symbol sym = scope.symbols.get(name);
            if (sym != null) return sym;
            return scope.enclosing.accept(this);
        }

        @Override
        public Symbol visitFunction(Scope.FunctionScope scope) {
            Symbol sym = scope.symbols.get(name);
            if (sym != null) return sym;
            // the local variables of enclosing functions are not accessible:
            // continue with the next class, namespace or global scope
            return skipEnclosingFunctionScopes(scope.enclosing).accept(this);
        }

        @Override
        public Symbol visitLambda(Scope.LambdaScope scope) {
            Symbol sym = scope.symbols.get(name);
            if (sym != null) return sym;
            return scope.topLevel.accept(this);
        }

        @Override
        public Symbol visitClass(Scope.ClassScope scope) {
            Symbol sym = scope.symbols.get(name);
            if (sym != null) return sym;
            if (scope.sym.modifiers.contains(Modifier.STATIC)) {
                if (scope.enclosing.kind == Scope.Kind.CLASS){
                    Scope.ClassScope encl = (Scope.ClassScope) scope.enclosing;
                    if (encl.sym.isNamespace) {
                        sym = scope.enclosing.accept(this);
                        if (sym != null) return sym;
                    }
                }
                return scope.topLevel.accept(this);
            }
            else
                return scope.enclosing.accept(this);
        }

    }


    /**
     * Returns the first scope, starting at the given one, that does not belong to a function
     * (local scopes of functions, function scopes and lambda scopes are skipped).
     */
    static Scope skipEnclosingFunctionScopes(Scope scope){
        // the variables of enclosing blocks are local variables (also on the top level of
        // a module, e.g. the variable of a for loop): only globals, class and namespace
        // members can be accessed
        while (scope != null && (scope.kind == Scope.Kind.LOCAL
                || scope.kind == Scope.Kind.FUNCTION || scope.kind == Scope.Kind.LAMBDA))
            scope = scope.enclosing;
        return scope;
    }

    /**
     * Finds a symbol that is declared in an enclosing function of the given function scope,
     * i.e. a local variable that can not be accessed by the given function.
     */
    private static Symbol findInaccessibleOuterLocal(Scope scope, String name){
        Scope s = scope;
        boolean inNestedFunction = false;
        for (; s != null && s.kind != Scope.Kind.CLASS && s.kind != Scope.Kind.GLOBAL; s = s.enclosing){
            if (inNestedFunction && s.symbols.containsKey(name))
                return s.symbols.get(name);
            if (s.kind == Scope.Kind.FUNCTION || s.kind == Scope.Kind.LAMBDA)
                inNestedFunction = true;
        }
        return null;
    }

    private record SuperSymbolResolver(String name) implements Scope.Visitor<Symbol> {

        @Override
        public Symbol visitGlobal(Scope.GlobalScope scope) {
            return null;
        }

        @Override
        public Symbol visitLocal(Scope.LocalScope scope) {
            if (scope.owner == null) return null;
            return scope.owner.accept(this);
        }

        @Override
        public Symbol visitFunction(Scope.FunctionScope scope) {
            if (scope.owner == null) return null;
            return scope.owner.accept(this);
        }

        @Override
        public Symbol visitLambda(Scope.LambdaScope scope) {
            return null;
        }

        @Override
        public Symbol visitClass(Scope.ClassScope scope) {
            Symbol sym = scope.symbols.get(name);
            if (sym != null) return sym;
            if (scope.sym.superClass == null) return null;
            if (scope.sym.superClass.kind == Symbol.Kind.CLASS){
                return ((Symbol.ClassSymbol)scope.sym.superClass).subScope.accept(this);
            }
            return null;
        }

    }

}
