package com.tscript.intellij.annotator;

import com.intellij.lang.annotation.AnnotationHolder;
import com.intellij.lang.annotation.Annotator;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.highlighting.TscriptColors;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import com.tscript.intellij.resolve.TscriptCallUtil;
import com.tscript.intellij.resolve.TscriptResolveUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Semantic highlighting (functions, classes, parameters, fields, ...) and checks that the
 * compiler does as well, but which can be reported for the whole file at once here.
 */
public class TscriptAnnotator implements Annotator {

    @Override
    public void annotate(@NotNull PsiElement element, @NotNull AnnotationHolder holder) {
        IElementType type = element.getNode().getElementType();

        if (type == TscriptTokenTypes.STRING) {
            annotateString(element, holder);
            return;
        }
        if (type == TscriptTokenTypes.BLOCK_COMMENT && !element.getText().endsWith("*#")) {
            holder.newAnnotation(HighlightSeverity.ERROR, "Unclosed comment")
                    .range(TextRange.from(element.getTextRange().getEndOffset(), 0)).afterEndOfLine().create();
            return;
        }
        if (type == TscriptTokenTypes.IN) {
            // 'in' is a weak keyword: lexed as identifier, it is a keyword only in for loops (where the parser marks it)
            highlight(holder, element, TscriptColors.KEYWORD);
            return;
        }
        if (type == TscriptElementTypes.VISIBILITY_LABEL) {
            highlight(holder, element.getFirstChild(), TscriptColors.VISIBILITY_LABEL);
            return;
        }

        if (element instanceof TscriptModuleDeclaration) {
            holder.newAnnotation(HighlightSeverity.ERROR, "Module declarations were removed: a module is named after its path in the "
                            + "source directory (src/games/tetris.tscript is the module games.tetris)")
                    .range(element)
                    .withFix(new com.tscript.intellij.inspections.RemoveModuleDeclarationFix())
                    .create();
            return;
        }
        if (element instanceof TscriptIncludeStatement include) {
            checkIncludeCollisions(include, holder);
            return;
        }
        if (element instanceof TscriptNamedElementImpl named) {
            highlight(holder, named.getNameIdentifier(), declarationColorOf(named));
            checkDuplicate(named, holder);
            if (element instanceof TscriptFunctionDeclaration function) checkFunction(function, holder);
            return;
        }
        if (element instanceof TscriptImportSegment segment) {
            if (!DumbService.isDumb(element.getProject())) {
                PsiReference ref = segment.getReference();
                PsiElement target = ref == null ? null : ref.resolve();
                highlight(holder, segment, usageColorOf(target, false));
            }
            return;
        }
        if (element instanceof TscriptReferenceExpression || element instanceof TscriptSuperExpression) {
            // web-tscript: an unquoted key is a string (colored by the web mode annotator)
            if (com.tscript.intellij.web.TscriptWebModeSettings.isWebDictionaryKey(element)) return;
            annotateReference((TscriptPsiElement) element, holder);
            return;
        }
        if (element instanceof TscriptNamedArgument argument) {
            // 'y =' in f(y = 3): the name and its '=' share the color, as in Kotlin
            PsiElement name = argument.getNameElement();
            var assign = argument.getNode().findChildByType(TscriptTokenTypes.EQ_ASSIGN);
            if (name != null) {
                int end = assign != null ? assign.getTextRange().getEndOffset() : name.getTextRange().getEndOffset();
                holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                        .range(TextRange.create(name.getTextRange().getStartOffset(), end))
                        .textAttributes(TscriptColors.NAMED_ARGUMENT).create();
            }
            return;
        }
        if (element instanceof TscriptCallExpression call) {
            checkCall(call, holder);
            return;
        }

        if (type == TscriptElementTypes.BREAK_STMT) {
            if (!isInLoop(element, true)) error(holder, element, "'break' outside of a loop or switch");
        }
        else if (type == TscriptElementTypes.CONTINUE_STMT) {
            if (!isInLoop(element, false)) error(holder, element, "'continue' outside of a loop");
        }
        else if (type == TscriptElementTypes.RETURN_STMT) {
            if (!isInFunction(element)) error(holder, element, "'return' outside of a function");
        }
        else if (type == TscriptElementTypes.ASSIGN_EXPR) {
            checkAssignment(element, holder);
        }
    }

    // ------------------------------------------------------------------------------------------ highlighting

    private static void highlight(AnnotationHolder holder, @Nullable PsiElement element, @Nullable TextAttributesKey key) {
        if (element == null || key == null) return;
        holder.newSilentAnnotation(HighlightSeverity.INFORMATION).range(element).textAttributes(key).create();
    }

    private static void error(AnnotationHolder holder, PsiElement element, String message) {
        holder.newAnnotation(HighlightSeverity.ERROR, message).range(element).create();
    }

    /** The color of a declaration's own name: unlike usages, static method declarations are not italic. */
    public static @Nullable TextAttributesKey declarationColorOf(PsiElement declaration) {
        if (declaration instanceof TscriptFunctionDeclaration function && function.isMethod() && function.isStatic()) {
            return TscriptColors.STATIC_METHOD_DECLARATION;
        }
        return colorOf(declaration, false);
    }

    /**
     * The color of a usage of a declaration (a reference or an import). Usages of standalone
     * functions are plain like calls, also where they are not called ({@code from m import f;},
     * {@code var g = f;}), as in Python: only their declaration has the declaration color.
     */
    public static @Nullable TextAttributesKey usageColorOf(@Nullable PsiElement target, boolean called) {
        boolean standalone = target instanceof TscriptFunctionDeclaration function && !function.isMethod();
        return colorOf(target, called || standalone);
    }

    public static @Nullable TextAttributesKey colorOf(@Nullable PsiElement target, boolean called) {
        if (target == null) return null;
        boolean builtin = TscriptBuiltins.isBuiltinsFile(target.getContainingFile());
        if (target instanceof TscriptFunctionDeclaration function) {
            if (isOperatorFunctionName(function.getName())) return TscriptColors.OPERATOR_FUNCTION;
            // only the functions on the top level of the prelude are builtins (print, but not math.sqrt)
            if (builtin && function.getParent() instanceof PsiFile) return TscriptColors.BUILTIN_FUNCTION;
            if (function.isMethod()) {
                if (function.isStatic()) return TscriptColors.STATIC_METHOD;
                return called ? TscriptColors.METHOD_CALL : TscriptColors.METHOD_DECLARATION;
            }
            return called ? TscriptColors.FUNCTION_CALL : TscriptColors.FUNCTION_DECLARATION;
        }
        if (target instanceof TscriptClassDeclaration || target instanceof TscriptEnumDeclaration) {
            return builtin ? TscriptColors.BUILTIN_TYPE : TscriptColors.CLASS_NAME;
        }
        if (target instanceof TscriptNamespaceDeclaration) return TscriptColors.NAMESPACE;
        if (target instanceof TscriptFile) return TscriptColors.MODULE;
        if (target instanceof TscriptEnumConstant) return TscriptColors.ENUM_CONSTANT;
        if (target instanceof TscriptParameter) return TscriptColors.PARAMETER;
        if (target instanceof TscriptVariable variable) {
            if (variable.isField()) {
                if (variable.isConstant()) return TscriptColors.CONSTANT;
                return variable.isStatic() ? TscriptColors.STATIC_FIELD : TscriptColors.FIELD;
            }
            if (variable.isConstant()) return TscriptColors.CONSTANT;
            if (variable.isGlobal()) return TscriptColors.GLOBAL_VARIABLE;
            return TscriptColors.LOCAL_VARIABLE;
        }
        return null;
    }

    private static void annotateReference(TscriptPsiElement element, AnnotationHolder holder) {
        if (DumbService.isDumb(element.getProject())) return;
        if (element instanceof TscriptSuperExpression sup) {
            TscriptClassDeclaration cls = TscriptMember.getContainingClass(sup);
            if (cls == null) error(holder, sup.getFirstChild(), "'super' outside of a class");
            else if (cls.getSuperClassReference() == null) error(holder, sup.getFirstChild(), "Class '" + cls.getName() + "' has no super class");
        }
        PsiReference ref = element.getReference();
        if (ref == null) return;
        PsiElement target = ref.resolve();
        PsiElement nameElement = element instanceof TscriptReferenceExpression r ? r.getReferenceNameElement()
                : ((TscriptSuperExpression) element).getReferenceNameElement();
        boolean called = element.getParent() instanceof TscriptCallExpression call && call.getCallee() == element;
        TextAttributesKey color = usageColorOf(target, called);
        // operator functions are colored also where they can not be resolved (x.__str__() with an unknown x)
        if (target == null && nameElement != null && isOperatorFunctionName(nameElement.getText())) color = TscriptColors.OPERATOR_FUNCTION;
        if (target == null && nameElement != null && TscriptTypeHint.ANY.equals(nameElement.getText()) && TscriptTypeHint.isInTypeHint(element))
            color = TscriptColors.BUILTIN_TYPE;
        highlight(holder, nameElement, color);
    }

    /** Names of operator functions (and other "dunder" names): __str__. */
    public static boolean isOperatorFunctionName(@Nullable String name) {
        return name != null && name.length() > 4 && name.startsWith("__") && name.endsWith("__");
    }

    private static void annotateString(PsiElement element, AnnotationHolder holder) {
        String text = element.getText();
        int start = element.getTextRange().getStartOffset();
        int end = text.length();
        boolean terminated = text.length() >= 2 && text.endsWith("\"") && !isEscaped(text, text.length() - 1);
        if (!terminated) {
            holder.newAnnotation(HighlightSeverity.ERROR, "Missing closing quote")
                    .range(TextRange.from(element.getTextRange().getEndOffset(), 0)).afterEndOfLine().create();
        }
        else end = text.length() - 1;
        for (int i = 1; i < end; i++) {
            if (text.charAt(i) != '\\') continue;
            if (i + 1 >= text.length()) break;
            char c = text.charAt(i + 1);
            TextRange range = TextRange.from(start + i, 2);
            if (c == 'u') {
                // \\uXXXX with four hexadecimal digits
                int digits = 0;
                while (digits < 4 && i + 2 + digits < end && Character.digit(text.charAt(i + 2 + digits), 16) >= 0) digits++;
                range = TextRange.from(start + i, 2 + digits);
                if (digits == 4) {
                    holder.newSilentAnnotation(HighlightSeverity.INFORMATION).range(range).textAttributes(TscriptColors.VALID_ESCAPE).create();
                }
                else {
                    holder.newAnnotation(HighlightSeverity.ERROR, "Invalid unicode escape sequence: \\u must be followed by four hexadecimal digits")
                            .range(range).textAttributes(TscriptColors.INVALID_ESCAPE).create();
                }
                i += 1 + digits;
                continue;
            }
            if (c == 'n' || c == 'b' || c == 't' || c == 'r' || c == 'f' || c == '/' || c == '\\' || c == '"') {
                holder.newSilentAnnotation(HighlightSeverity.INFORMATION).range(range).textAttributes(TscriptColors.VALID_ESCAPE).create();
            }
            else {
                holder.newAnnotation(HighlightSeverity.ERROR, "Invalid escape sequence (valid are \\\\, \\\", \\/, \\b, \\f, \\n, \\r, \\t and \\uXXXX)")
                        .range(range).textAttributes(TscriptColors.INVALID_ESCAPE).create();
            }
            i++;
        }
    }

    private static boolean isEscaped(String text, int index) {
        int backslashes = 0;
        for (int i = index - 1; i >= 0 && text.charAt(i) == '\\'; i--) backslashes++;
        return backslashes % 2 == 1;
    }

    // ------------------------------------------------------------------------------------------ checks

    private static boolean isInLoop(PsiElement element, boolean allowSwitch) {
        for (PsiElement parent = element.getParent(); parent != null && !(parent instanceof PsiFile); parent = parent.getParent()) {
            IElementType type = parent.getNode().getElementType();
            if (TscriptElementTypes.LOOPS.contains(type)) return true;
            if (allowSwitch && type == TscriptElementTypes.SWITCH_STMT) return true;
            if (type == TscriptElementTypes.FUNCTION_DECL || type == TscriptElementTypes.LAMBDA_EXPR
                    || type == TscriptElementTypes.CONSTRUCTOR_DECL || type == TscriptElementTypes.CLASS_DECL) {
                return false;
            }
        }
        return false;
    }

    private static boolean isInFunction(PsiElement element) {
        for (PsiElement parent = element.getParent(); parent != null && !(parent instanceof PsiFile); parent = parent.getParent()) {
            IElementType type = parent.getNode().getElementType();
            if (type == TscriptElementTypes.FUNCTION_DECL || type == TscriptElementTypes.LAMBDA_EXPR
                    || type == TscriptElementTypes.CONSTRUCTOR_DECL) {
                return true;
            }
        }
        return false;
    }

    private static void checkDuplicate(TscriptNamedElementImpl named, AnnotationHolder holder) {
        String name = named.getName();
        PsiElement id = named.getNameIdentifier();
        if (name == null || id == null) return;
        List<? extends PsiElement> siblings = sameScopeDeclarations(named);
        for (PsiElement other : siblings) {
            if (other == named) return; // only later declarations are reported
            if (other instanceof TscriptNamedElement otherNamed && name.equals(otherNamed.getName())) {
                holder.newAnnotation(HighlightSeverity.ERROR, "'" + name + "' is already defined in this scope").range(id).create();
                return;
            }
        }
    }

    private static List<? extends PsiElement> sameScopeDeclarations(TscriptNamedElementImpl named) {
        if (named instanceof TscriptParameter parameter) {
            PsiElement owner = parameter.getParent() == null ? null : parameter.getParent().getParent();
            if (owner instanceof TscriptLambdaExpression lambda) {
                List<TscriptParameter> all = new ArrayList<>(lambda.getClosures());
                all.addAll(lambda.getParameters());
                return all;
            }
            if (owner instanceof TscriptParametersOwner parametersOwner) return parametersOwner.getParameters();
            return List.of();
        }
        if (named instanceof TscriptVariable variable && (variable.isLoopVariable() || variable.isCatchVariable())) {
            return List.of();
        }
        PsiElement statement = named instanceof TscriptVariable ? named.getParent() : named;
        PsiElement container = statement == null ? null : statement.getParent();
        if (container == null) return List.of();
        List<TscriptNamedElement> result = new ArrayList<>();
        for (PsiElement child = container.getFirstChild(); child != null; child = child.getNextSibling()) {
            TscriptPsiUtil.collectDeclarations(child, result);
        }
        return result;
    }

    private static void checkFunction(TscriptFunctionDeclaration function, AnnotationHolder holder) {
        PsiElement id = function.getNameIdentifier();
        if (id == null) return;
        TscriptTypeDeclaration owner = TscriptMember.getContainingType(function);
        if (function.isAbstract() && owner instanceof TscriptClassDeclaration cls && !cls.isAbstract()) {
            holder.newAnnotation(HighlightSeverity.ERROR, "Abstract method in non-abstract class '" + cls.getName() + "'")
                    .range(id).create();
        }
        if (function.isAbstract() && function.getBody() != null && owner != null) {
            holder.newAnnotation(HighlightSeverity.ERROR, "Abstract methods can not have a body").range(id).create();
        }
        if (function.isOverridden() && owner instanceof TscriptClassDeclaration cls && !DumbService.isDumb(function.getProject())) {
            if (cls.getSuperClassReference() == null) {
                holder.newAnnotation(HighlightSeverity.ERROR, "Method does not override anything: class '" + cls.getName()
                        + "' has no super class").range(id).create();
            }
            else {
                TscriptClassDeclaration superClass = cls.getSuperClass();
                if (superClass != null && !TscriptBuiltins.isBuiltinsFile(superClass.getContainingFile())
                        && findInherited(superClass, function.getName()) == null) {
                    holder.newAnnotation(HighlightSeverity.WARNING, "Method does not override a method of a super class")
                            .range(id).create();
                }
            }
        }
    }

    private static @Nullable PsiElement findInherited(TscriptClassDeclaration cls, String name) {
        PsiElement[] found = new PsiElement[1];
        TscriptResolveUtil.processMembers(cls, (declared, declaration) -> {
            if (declared.equals(name)) {
                found[0] = declaration;
                return false;
            }
            return true;
        }, new HashSet<>(), true);
        return found[0];
    }

    private static void checkAssignment(PsiElement assignment, AnnotationHolder holder) {
        PsiElement lhs = assignment.getFirstChild();
        if (lhs instanceof TscriptReferenceExpression ref && !DumbService.isDumb(assignment.getProject())) {
            PsiElement target = ref.resolveDeep();
            boolean constant = target instanceof TscriptVariable variable && variable.isConstant()
                    || target instanceof TscriptParameter parameter && parameter.isConstant()
                    || target instanceof TscriptEnumConstant;
            if (constant) {
                holder.newAnnotation(HighlightSeverity.ERROR, "Can not assign a value to constant '" + ref.getReferenceName() + "'")
                        .range(lhs).create();
            }
            else if (target instanceof TscriptFunctionDeclaration || target instanceof TscriptTypeDeclaration) {
                holder.newAnnotation(HighlightSeverity.ERROR, "Can not assign a value to " + ((TscriptNamedElement) target).getKindName()
                        + " '" + ref.getReferenceName() + "'").range(lhs).create();
            }
        }
        else if (lhs instanceof TscriptCallExpression) {
            holder.newAnnotation(HighlightSeverity.ERROR, "Can not assign a value to a call result").range(lhs).create();
        }
    }

    private static void checkCall(TscriptCallExpression call, AnnotationHolder holder) {
        if (DumbService.isDumb(call.getProject())) return;
        TscriptArgumentList arguments = call.getArgumentList();
        if (arguments == null) return;
        PsiElement callee = call.getCallee();
        if (!(callee instanceof TscriptReferenceExpression ref)) return;
        PsiElement target = ref.resolveDeep();

        if (target instanceof TscriptClassDeclaration cls && cls.isAbstract()) {
            holder.newAnnotation(HighlightSeverity.ERROR, "Abstract class '" + cls.getName() + "' can not be instantiated")
                    .range(callee).create();
            return;
        }

        List<TscriptParameter> parameters = knownParameters(target);
        if (parameters == null) return;

        List<PsiElement> args = arguments.getArguments();
        Set<String> named = new HashSet<>();
        int positional = 0;
        for (PsiElement arg : args) {
            if (arg instanceof TscriptNamedArgument namedArgument) {
                if (namedArgument.getArgumentName() != null) named.add(namedArgument.getArgumentName());
            }
            else positional++;
        }
        if (positional > parameters.size()) {
            PsiElement extra = null;
            int index = 0;
            for (PsiElement arg : args) {
                if (arg instanceof TscriptNamedArgument) continue;
                if (index++ == parameters.size()) {
                    extra = arg;
                    break;
                }
            }
            holder.newAnnotation(HighlightSeverity.ERROR, "Too many arguments: expected at most " + parameters.size()
                    + " but got " + positional).range(extra != null ? extra : arguments).create();
            return;
        }
        for (int i = positional; i < parameters.size(); i++) {
            TscriptParameter parameter = parameters.get(i);
            if (parameter.getDefaultValue() == null && !named.contains(parameter.getName())) {
                PsiElement closing = arguments.getLastChild();
                holder.newAnnotation(HighlightSeverity.ERROR, "Missing argument for parameter '" + parameter.getName() + "'")
                        .range(closing != null && closing.getNode().getElementType() == TscriptTokenTypes.RPAREN ? closing : arguments)
                        .create();
                return;
            }
        }
    }

    /** The parameters of a called function or class, or null if they are not known statically. */
    private static @Nullable List<TscriptParameter> knownParameters(@Nullable PsiElement target) {
        if (target instanceof TscriptFunctionDeclaration function) {
            if (function.getParameterList() == null) return null; // native/abstract declarations
            return function.getParameters();
        }
        if (target instanceof TscriptClassDeclaration cls) {
            Set<TscriptClassDeclaration> visited = new HashSet<>();
            for (TscriptClassDeclaration c = cls; c != null && visited.add(c); ) {
                TscriptConstructorDeclaration constructor = c.getConstructor();
                if (constructor != null) return constructor.getParameters();
                if (c.getSuperClassReference() == null) return List.of();
                TscriptClassDeclaration superClass = c.getSuperClass();
                if (superClass == null) return null;
                c = superClass;
            }
            return null;
        }
        return null;
    }

    /**
     * Two includes must not declare the same name: the compiler inserts the included declarations
     * into this file ('already defined'). Both includes are marked.
     */
    private static void checkIncludeCollisions(TscriptIncludeStatement include, AnnotationHolder holder) {
        if (DumbService.isDumb(include.getProject())) return;
        for (var entry : TscriptIncludeCollisions.of(include).entrySet()) {
            String names = String.join(", ", entry.getValue().stream().map(n -> "'" + n + "'").toList());
            String other = entry.getKey().getFileName();
            holder.newAnnotation(HighlightSeverity.ERROR, "Name collision with include \"" + other + "\": " + names
                            + (entry.getValue().size() == 1 ? " is" : " are") + " declared in both")
                    .range(include).create();
        }
    }
}
