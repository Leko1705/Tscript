package com.tscript.intellij.resolve;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Name resolution for Tscript. The scoping rules follow the compiler ({@code UsageApplier}):
 * blocks and functions see their enclosing scopes, lambdas only see their closures, parameters
 * and the global scope, classes see their (inherited) members.
 */
public final class TscriptResolveUtil {

    private static final int MAX_INFERENCE_DEPTH = 8;

    private TscriptResolveUtil() {
    }

    // ------------------------------------------------------------------------------------- unqualified

    /** Processes all declarations visible at {@code place}, innermost scopes first. */
    public static boolean processUnqualified(@NotNull PsiElement place, @NotNull TscriptScopeProcessor processor) {
        int placeOffset = place.getTextRange().getStartOffset();
        PsiElement prev = place;
        PsiElement current = place.getParent();
        while (current != null) {
            if (current instanceof TscriptFile file) {
                if (!processFile(file, processor, true)) return false;
                return processBuiltins(place, processor);
            }
            if (current instanceof PsiFile) return true;

            IElementType type = current.getNode().getElementType();
            if (type == TscriptElementTypes.BLOCK) {
                if (!processBlock(current, placeOffset, processor)) return false;
            }
            else if (type == TscriptElementTypes.FUNCTION_DECL || type == TscriptElementTypes.CONSTRUCTOR_DECL) {
                if (!processParameters(((TscriptParametersOwner) current).getParameters(), processor)) return false;
            }
            else if (type == TscriptElementTypes.LAMBDA_EXPR) {
                TscriptLambdaExpression lambda = (TscriptLambdaExpression) current;
                // closure initializers are evaluated in the enclosing scope
                if (prev != lambda.getClosureList()) {
                    if (!processParameters(lambda.getClosures(), processor)) return false;
                    if (!processParameters(lambda.getParameters(), processor)) return false;
                    PsiFile file = current.getContainingFile();
                    if (file instanceof TscriptFile tscriptFile) {
                        if (!processFile(tscriptFile, processor, true)) return false;
                    }
                    return processBuiltins(place, processor);
                }
            }
            else if (type == TscriptElementTypes.FOR_STMT || type == TscriptElementTypes.TRY_STMT) {
                TscriptVariable variable = PsiTreeUtil.getChildOfType(current, TscriptVariable.class);
                if (variable != null && prev.getTextRange().getStartOffset() > variable.getTextRange().getStartOffset()) {
                    if (!processDeclaration(variable, processor)) return false;
                }
            }
            else if (type == TscriptElementTypes.CLASS_BODY) {
                if (!processMembers(current.getParent(), processor, new HashSet<>(), true)) return false;
            }
            else if (type == TscriptElementTypes.NAMESPACE_BODY || type == TscriptElementTypes.ENUM_BODY) {
                if (!processMembers(current.getParent(), processor, new HashSet<>(), false)) return false;
            }
            prev = current;
            current = current.getParent();
        }
        return true;
    }

    private static boolean processBlock(PsiElement block, int placeOffset, TscriptScopeProcessor processor) {
        List<TscriptNamedElement> declarations = new ArrayList<>();
        for (PsiElement child = block.getFirstChild(); child != null; child = child.getNextSibling()) {
            boolean isVariable = TscriptPsiUtil.isOfType(child, TscriptElementTypes.VAR_DECL_STMT);
            // variables are visible after their declaration, functions and classes everywhere in the block
            if (isVariable && child.getTextRange().getStartOffset() >= placeOffset) continue;
            TscriptPsiUtil.collectDeclarations(child, declarations);
        }
        for (TscriptNamedElement declaration : declarations) {
            if (!processDeclaration(declaration, processor)) return false;
        }
        // names of use directives in the block (before the place)
        for (PsiElement child = block.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (TscriptPsiUtil.isOfType(child, TscriptElementTypes.USE_STMT)
                    && child.getTextRange().getEndOffset() <= placeOffset) {
                if (!processUse(child, processor)) return false;
            }
        }
        return true;
    }

    /** The use items that are currently resolved (use directives may refer to each other). */
    private static final ThreadLocal<Set<PsiElement>> RESOLVING_USES = ThreadLocal.withInitial(HashSet::new);

    /**
     * Processes the names of a use directive: {@code use a.b} makes {@code b} accessible,
     * {@code use a.b as c} makes it accessible as {@code c} and {@code use namespace a} makes
     * all members of {@code a} accessible.
     */
    private static boolean processUse(PsiElement useStatement, TscriptScopeProcessor processor) {
        for (PsiElement child = useStatement.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof TscriptUseItem item)) continue;
            Set<PsiElement> resolving = RESOLVING_USES.get();
            if (!resolving.add(item)) continue;
            try {
                TscriptReferenceExpression used = item.getUsedExpression();
                if (used == null) continue;
                if (item.isNamespace()) {
                    PsiElement container = inferContainer(used, 0);
                    if (!processMembers(container, processor, new HashSet<>(), false)) return false;
                }
                else {
                    String name = item.getImportedName();
                    if (name == null) continue;
                    PsiElement target = used.resolveDeep();
                    if (!processor.process(name, target != null ? target : item)) return false;
                }
            }
            finally {
                resolving.remove(item);
            }
        }
        return true;
    }

    private static boolean processParameters(List<TscriptParameter> parameters, TscriptScopeProcessor processor) {
        for (TscriptParameter parameter : parameters) {
            if (!processDeclaration(parameter, processor)) return false;
        }
        return true;
    }

    private static boolean processDeclaration(TscriptNamedElement declaration, TscriptScopeProcessor processor) {
        String name = declaration.getName();
        return name == null || processor.process(name, declaration);
    }

    /** Processes the top level declarations of a file and, optionally, the names it imports. */
    public static boolean processFile(@NotNull TscriptFile file, @NotNull TscriptScopeProcessor processor, boolean includeImports) {
        return processFile(file, processor, includeImports, new HashSet<>());
    }

    private static boolean processFile(@NotNull TscriptFile file, @NotNull TscriptScopeProcessor processor,
                                       boolean includeImports, Set<PsiFile> visited) {
        if (!visited.add(file)) return true;
        for (TscriptNamedElement declaration : file.getDeclarations()) {
            if (!processDeclaration(declaration, processor)) return false;
        }
        // the declarations of included files belong to the file
        for (TscriptIncludeStatement include : file.getIncludes()) {
            TscriptFile included = include.resolveFile();
            if (included != null && !processFile(included, processor, includeImports, visited)) return false;
        }
        if (includeImports) {
            for (TscriptImportStatement statement : file.getImports()) {
                TscriptImportSegment segment = statement.getImportedSegment();
                if (segment != null && !processor.process(segment.getName(), segment)) return false;
            }
            // a use directive on the top level applies to the whole file
            for (PsiElement child = file.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (TscriptPsiUtil.isOfType(child, TscriptElementTypes.USE_STMT) && !processUse(child, processor)) return false;
            }
        }
        return true;
    }

    private static boolean processBuiltins(PsiElement place, TscriptScopeProcessor processor) {
        TscriptFile builtins = TscriptBuiltins.getFile(place.getProject());
        if (builtins == null || builtins == place.getContainingFile()) return true;
        for (TscriptNamedElement declaration : builtins.getDeclarations()) {
            // the top level namespace 'internal' of the prelude holds internal types, the other
            // namespaces (math, canvas, turtle, audio) are builtins
            if (declaration instanceof TscriptNamespaceDeclaration && com.tscript.runtime.tni.Prelude.INTERNAL.equals(declaration.getName())) continue;
            if (!processDeclaration(declaration, processor)) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------------------------- members

    /**
     * Processes the members of a class, enum, namespace or module.
     *
     * @param inherited also process the members of super classes
     */
    public static boolean processMembers(@Nullable PsiElement container, @NotNull TscriptScopeProcessor processor,
                                         @NotNull Set<PsiElement> visited, boolean inherited) {
        if (container == null || !visited.add(container)) return true;
        if (container instanceof TscriptModuleDeclaration module) {
            container = module.getContainingFile();
        }
        if (container instanceof TscriptFile file) {
            return processFile(file, processor, false);
        }
        if (container instanceof TscriptTypeDeclaration type) {
            for (TscriptNamedElement member : type.getMembers()) {
                if (!processDeclaration(member, processor)) return false;
            }
            if (inherited && type instanceof TscriptClassDeclaration cls) {
                return processMembers(cls.getSuperClass(), processor, visited, true);
            }
        }
        return true;
    }

    /** True if a super class in the hierarchy of the class can not be resolved. */
    public static boolean hasIncompleteHierarchy(@NotNull TscriptClassDeclaration cls) {
        Set<TscriptClassDeclaration> visited = new HashSet<>();
        for (TscriptClassDeclaration current = cls; current != null && visited.add(current); ) {
            if (current.getSuperClassReference() == null) return false;
            TscriptClassDeclaration superClass = current.getSuperClass();
            if (superClass == null) return true;
            current = superClass;
        }
        return false;
    }

    /** Processes the candidates for a qualified reference {@code qualifier.name}. */
    public static boolean processQualified(@NotNull PsiElement qualifier, @NotNull TscriptScopeProcessor processor) {
        PsiElement container = inferContainer(qualifier, 0);
        return processMembers(container, processor, new HashSet<>(), true);
    }

    /** Processes the members visible through {@code super.} at the given place. */
    public static boolean processSuperMembers(@NotNull PsiElement place, @NotNull TscriptScopeProcessor processor) {
        TscriptClassDeclaration cls = TscriptMember.getContainingClass(place);
        if (cls == null) return true;
        return processMembers(cls.getSuperClass(), processor, new HashSet<>(), true);
    }

    /**
     * Infers the class, enum, namespace or module whose members are accessible through the given
     * expression, e.g. the class of {@code this}, the class of a constructor call, the builtin
     * {@code String} type for string literals, ...
     */
    public static @Nullable PsiElement inferContainer(@Nullable PsiElement expression, int depth) {
        if (expression == null || depth > MAX_INFERENCE_DEPTH) return null;
        IElementType type = expression.getNode().getElementType();
        if (type == TscriptElementTypes.THIS_EXPR) {
            return TscriptMember.getContainingClass(expression);
        }
        if (type == TscriptElementTypes.PAREN_EXPR) {
            for (PsiElement child = expression.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (TscriptElementTypes.EXPRESSIONS.contains(child.getNode().getElementType())) return inferContainer(child, depth + 1);
            }
            return null;
        }
        if (type == TscriptElementTypes.LITERAL_EXPR) {
            IElementType literal = expression.getFirstChild().getNode().getElementType();
            if (literal == TscriptTokenTypes.STRING) return builtinType(expression, "String");
            if (literal == TscriptTokenTypes.INTEGER) return builtinType(expression, "Integer");
            if (literal == TscriptTokenTypes.FLOAT) return builtinType(expression, "Real");
            if (literal == TscriptTokenTypes.TRUE || literal == TscriptTokenTypes.FALSE) return builtinType(expression, "Boolean");
            return null;
        }
        if (type == TscriptElementTypes.ARRAY_LITERAL) return builtinType(expression, "Array");
        if (type == TscriptElementTypes.DICT_LITERAL) return builtinType(expression, "Dictionary");
        if (type == TscriptElementTypes.RANGE_EXPR) return builtinType(expression, "Range");
        if (type == TscriptElementTypes.LAMBDA_EXPR) return builtinType(expression, "Function");
        if (expression instanceof TscriptReferenceExpression ref) {
            PsiElement target = ref.resolveDeep();
            if (target instanceof TscriptTypeDeclaration || target instanceof TscriptModuleDeclaration
                    || target instanceof TscriptFile) {
                return target;
            }
            if (target instanceof TscriptVariable variable && !variable.isLoopVariable() && !variable.isCatchVariable()
                    && variable.getTypeHint() == null) {
                PsiElement container = inferContainer(variable.getInitializer(), depth + 1);
                if (container != null) return container;
            }
        }
        if (expression instanceof TscriptCallExpression call) {
            PsiElement callee = call.getCallee();
            if (callee instanceof TscriptReferenceExpression ref && ref.resolveDeep() instanceof TscriptClassDeclaration cls) {
                return cls;
            }
        }
        // type hints and inferred result types (a union with null, e.g. 'String | Null', counts as String)
        var inferred = com.tscript.intellij.types.TscriptTypeInference.typeOf(expression);
        TscriptTypeDeclaration single = inferred.single();
        if (single == null && inferred.getAlternatives().size() == 2) {
            TscriptTypeDeclaration nullType = com.tscript.intellij.types.TscriptTypeInference.builtin(expression, "Null").single();
            if (nullType != null && inferred.contains(nullType)) single = inferred.without(nullType).single();
        }
        return single;
    }

    private static @Nullable PsiElement builtinType(PsiElement context, String name) {
        TscriptFile builtins = TscriptBuiltins.getFile(context.getProject());
        if (builtins == null) return null;
        for (TscriptNamedElement declaration : builtins.getDeclarations()) {
            if (declaration instanceof TscriptClassDeclaration && name.equals(declaration.getName())) return declaration;
        }
        return null;
    }

    // ------------------------------------------------------------------------------------- resolving

    /** Resolves the given reference element (reference expression or super expression). */
    public static @Nullable PsiElement resolve(@NotNull TscriptPsiElement element) {
        String name;
        Finder finder;
        if (element instanceof TscriptReferenceExpression ref) {
            name = ref.getReferenceName();
            if (name == null) return null;
            finder = new Finder(name);
            PsiElement qualifier = ref.getQualifier();
            if (qualifier != null) processQualified(qualifier, finder);
            else if (isSuperClassReference(ref)) processFromClassDeclaration(ref, finder);
            else if (useFromExpression(ref) != null) processQualified(useFromExpression(ref), finder);
            else processUnqualified(ref, finder);
        }
        else if (element instanceof TscriptSuperExpression sup) {
            name = sup.getReferenceName();
            if (name == null) return null;
            finder = new Finder(name);
            processSuperMembers(sup, finder);
        }
        else return null;
        return followImports(finder.result);
    }

    /**
     * In {@code from x use a.b;} the name {@code a} is a member of {@code x}: returns {@code x}
     * for the leftmost name of a used expression, else null.
     */
    private static @Nullable PsiElement useFromExpression(TscriptReferenceExpression ref) {
        PsiElement current = ref;
        while (current.getParent() instanceof TscriptReferenceExpression parent && parent.getQualifier() == current) {
            current = parent;
        }
        if (current.getParent() instanceof TscriptUseItem item && item.getUsedExpression() == current) {
            return item.getFromExpression();
        }
        return null;
    }

    /** The super class reference of {@code class A : B} must not see the members of A. */
    private static boolean isSuperClassReference(TscriptReferenceExpression ref) {
        return ref.getParent() instanceof TscriptClassDeclaration;
    }

    private static void processFromClassDeclaration(TscriptReferenceExpression ref, TscriptScopeProcessor processor) {
        processUnqualified(ref.getParent(), processor);
    }

    /** Follows import segments to the imported declaration. Unresolved imports resolve to themselves. */
    public static @Nullable PsiElement followImports(@Nullable PsiElement element) {
        for (int i = 0; i < 16 && element instanceof TscriptImportSegment segment; i++) {
            PsiReference reference = segment.getReference();
            PsiElement target = reference == null ? null : reference.resolve();
            if (target == null || target == element) return element;
            element = target;
        }
        return element;
    }

    /** All declarations visible for completion at a reference, by name (innermost declaration wins). */
    public static @NotNull Map<String, PsiElement> collectVariants(@NotNull TscriptPsiElement element) {
        Map<String, PsiElement> result = new LinkedHashMap<>();
        TscriptScopeProcessor collector = (name, declaration) -> {
            result.putIfAbsent(name, declaration);
            return true;
        };
        if (element instanceof TscriptReferenceExpression ref) {
            PsiElement qualifier = ref.getQualifier();
            if (qualifier != null) processQualified(qualifier, collector);
            else if (useFromExpression(ref) != null) processQualified(useFromExpression(ref), collector);
            else processUnqualified(ref, collector);
        }
        else if (element instanceof TscriptSuperExpression) {
            processSuperMembers(element, collector);
        }
        return result;
    }

    private static final class Finder implements TscriptScopeProcessor {
        private final String name;
        private PsiElement result;

        Finder(String name) {
            this.name = name;
        }

        @Override
        public boolean process(@NotNull String declaredName, @NotNull PsiElement declaration) {
            if (name.equals(declaredName)) {
                result = declaration;
                return false;
            }
            return true;
        }
    }
}
