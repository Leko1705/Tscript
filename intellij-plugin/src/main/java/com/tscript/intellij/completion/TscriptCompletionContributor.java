package com.tscript.intellij.completion;

import com.intellij.codeInsight.completion.*;
import com.intellij.codeInsight.completion.util.ParenthesesInsertHandler;
import com.intellij.codeInsight.lookup.LookupElement;
import com.intellij.codeInsight.lookup.LookupElementBuilder;
import com.intellij.openapi.project.DumbService;
import com.intellij.patterns.PlatformPatterns;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.ProcessingContext;
import com.tscript.intellij.index.TscriptModuleIndex;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.lang.TscriptLanguage;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import com.tscript.intellij.resolve.TscriptCallUtil;
import com.tscript.intellij.resolve.TscriptResolveUtil;
import com.tscript.intellij.tdk.TscriptLibraryRoots;
import com.tscript.intellij.tdk.TscriptTdkLibraryProvider;
import com.tscript.library.TscriptLibraries;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileVisitor;
import org.jetbrains.annotations.NotNull;

import java.util.*;

public class TscriptCompletionContributor extends CompletionContributor {

    private static final List<String> STATEMENT_KEYWORDS = List.of(
            "var", "const", "function", "class", "abstract", "enum", "namespace", "native", "if", "while", "do", "for",
            "switch", "break", "continue", "return", "try", "throw", "use", "from");
    private static final List<String> EXPRESSION_KEYWORDS = List.of(
            "this", "super", "true", "false", "null", "not", "typeof", "function");
    private static final List<String> INFIX_KEYWORDS = List.of(
            "then", "do", "in", "and", "or", "xor", "typeof", "else", "catch", "while", "import", "use");
    private static final List<String> MEMBER_KEYWORDS = List.of(
            "public", "private", "protected", "static", "overridden", "var", "const", "function", "constructor",
            "class", "enum", "namespace", "native", "abstract", "operator");
    /** The keywords that continue an expression. */
    private static final List<String> OPERATOR_KEYWORDS = List.of("and", "or", "xor", "typeof");
    private static final List<String> FILE_START_KEYWORDS = List.of("import", "from", "include");

    private static final TokenSet EXPRESSION_END = TokenSet.create(
            TscriptTokenTypes.IDENTIFIER, TscriptTokenTypes.INTEGER, TscriptTokenTypes.FLOAT, TscriptTokenTypes.STRING,
            TscriptTokenTypes.TRUE, TscriptTokenTypes.FALSE, TscriptTokenTypes.NULL, TscriptTokenTypes.THIS,
            TscriptTokenTypes.RPAREN, TscriptTokenTypes.RBRACKET, TscriptTokenTypes.RBRACE, TscriptTokenTypes.SEMI);

    public TscriptCompletionContributor() {
        extend(CompletionType.BASIC, PlatformPatterns.psiElement().withLanguage(TscriptLanguage.INSTANCE), new CompletionProvider<>() {
            @Override
            protected void addCompletions(@NotNull CompletionParameters parameters, @NotNull ProcessingContext context,
                                          @NotNull CompletionResultSet result) {
                complete(parameters, result);
            }
        });
    }

    private static void complete(CompletionParameters parameters, CompletionResultSet result) {
        PsiElement position = parameters.getPosition();
        IElementType type = position.getNode().getElementType();
        if (type == TscriptTokenTypes.STRING && position.getParent() instanceof TscriptIncludeStatement include) {
            completeIncludedFiles(parameters, include, result);
            return;
        }
        if (TscriptTokenTypes.COMMENTS.contains(type) || type == TscriptTokenTypes.STRING) return;
        if (TscriptTokenTypes.NUMBERS.contains(type)) return;
        PsiElement parent = position.getParent();
        boolean dumb = DumbService.isDumb(position.getProject());

        if (parent instanceof TscriptImportSegment segment) {
            if (!dumb) completeImport(segment, result);
            return;
        }
        if (afterFromModule(position)) {
            // 'from a.b <caret>': only 'import' (or 'use') can follow
            addKeywordList(List.of("import"), result, 2);
            addKeywordList(List.of("use"), result, 1);
            return;
        }
        if (parent instanceof TscriptNamedArgument) {
            completeNamedArguments(position, result);
            return;
        }
        if (inSwitchBody(position)) {
            // 'switch x then { <caret> }': only a new clause can start here
            addKeywordList(List.of("case"), result, 2);
            if (!hasDefaultClause(parent.getParent())) addKeywordList(List.of("default"), result, 1);
            return;
        }
        List<String> follow = followKeywords(position);
        if (!follow.isEmpty()) {
            // 'switch x <caret>', 'case 1 <caret>', 'if x <caret>', ...: the keyword that ends the
            // expression, or an operator that continues it
            addKeywordList(follow, result, 10);
            addKeywordList(OPERATOR_KEYWORDS, result, 0);
            return;
        }
        if (parent instanceof TscriptReferenceExpression ref) {
            if (ref.getQualifier() != null) {
                completeMembers(ref, result, dumb);
                return;
            }
            if (!dumb) addDeclarations(TscriptResolveUtil.collectVariants(ref), result);
            if (ref.getParent() instanceof TscriptArgumentList) completeNamedArguments(position, result);
            if (ref.getParent() instanceof TscriptUseItem item) {
                // 'use <caret>', 'use a, <caret>', 'from x use <caret>': a name or 'namespace'
                if (!item.isNamespace()) addKeywordList(List.of("namespace"), result, 1);
                return;
            }
            addKeywords(position, ref, result);
            return;
        }
        if (parent instanceof TscriptSuperExpression sup) {
            // super.x: the public and protected members of the super class
            if (!dumb) addDeclarations(accessible(TscriptResolveUtil.collectVariants(sup), TscriptVisibility.PROTECTED), result);
            return;
        }
        // declarations, e.g. a class body or the beginning of a file
        if (parent instanceof PsiErrorElement || parent instanceof PsiFile || parent instanceof TscriptPsiElement) {
            PsiElement container = parent instanceof PsiErrorElement ? parent.getParent() : parent;
            IElementType containerType = container == null ? null : container.getNode().getElementType();
            if (containerType == TscriptElementTypes.CLASS_BODY || containerType == TscriptElementTypes.NAMESPACE_BODY) {
                addKeywordList(MEMBER_KEYWORDS, result, 0);
                // a namespace can contain statements, too
                if (containerType == TscriptElementTypes.NAMESPACE_BODY) {
                    addKeywordList(STATEMENT_KEYWORDS.stream().filter(k -> !MEMBER_KEYWORDS.contains(k)).toList(), result, -1);
                }
            }
            else if (container instanceof PsiFile || PsiTreeUtil.getParentOfType(position, TscriptNamedElementImpl.class) == null) {
                addKeywords(position, null, result);
            }
        }
    }

    // ------------------------------------------------------------------------------------------ keywords

    private static void addKeywords(PsiElement position, TscriptReferenceExpression ref, CompletionResultSet result) {
        PsiElement prev = PsiTreeUtil.prevVisibleLeaf(position);
        IElementType prevType = prev == null ? null : prev.getNode().getElementType();

        boolean statementStart = ref == null || isStatementStart(ref);
        if (statementStart) {
            addKeywordList(STATEMENT_KEYWORDS, result, -1);
            if (isAtFileStart(position)) addKeywordList(FILE_START_KEYWORDS, result, 0);
            // a statement of a namespace: its member declarations start there, too
            if (ref != null && ref.getParent().getParent() != null
                    && ref.getParent().getParent().getNode().getElementType() == TscriptElementTypes.NAMESPACE_BODY) {
                addKeywordList(MEMBER_KEYWORDS.stream().filter(k -> !STATEMENT_KEYWORDS.contains(k)).toList(), result, 0);
            }
        }
        if (prevType != null && EXPRESSION_END.contains(prevType) && prevType != TscriptTokenTypes.SEMI
                && prevType != TscriptTokenTypes.RBRACE) {
            addKeywordList(INFIX_KEYWORDS, result, 1);
        }
        if (prevType == TscriptTokenTypes.RBRACE || prevType == TscriptTokenTypes.SEMI) {
            addKeywordList(List.of("else", "catch", "while"), result, -1);
        }
        addKeywordList(EXPRESSION_KEYWORDS, result, -1);
    }

    /**
     * Whether the position starts a clause of a switch body (not the statement of a clause),
     * where the parser has turned the unexpected word into an error.
     */
    private static boolean inSwitchBody(PsiElement position) {
        PsiElement parent = position.getParent();
        return parent instanceof PsiErrorElement && parent.getParent() != null
                && parent.getParent().getNode().getElementType() == TscriptElementTypes.SWITCH_BODY
                && PsiTreeUtil.prevVisibleLeaf(position) != null;
    }

    private static boolean hasDefaultClause(PsiElement switchBody) {
        for (PsiElement child = switchBody.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNode().getElementType() == TscriptElementTypes.DEFAULT_CLAUSE) return true;
        }
        return false;
    }

    /**
     * The keywords that must follow the head of a control statement when the position comes right
     * after it: 'then' after the value of 'switch' or the condition of 'if', 'do' after the value of
     * 'case', the condition of 'while', the range of 'for' and the variable of 'catch', 'in' after
     * the variable of 'for'. Empty if the position does not follow such a head.
     */
    private static List<String> followKeywords(PsiElement position) {
        PsiElement prev = PsiTreeUtil.prevVisibleLeaf(position);
        if (prev == null) return List.of();
        for (PsiElement child = prev; child.getParent() != null && !(child.getParent() instanceof PsiFile);
             child = child.getParent()) {
            PsiElement statement = child.getParent();
            if (PsiTreeUtil.getDeepestVisibleLast(child) != prev) return List.of();
            if (PsiTreeUtil.isAncestor(child, position, false)) return List.of();
            IElementType type = statement.getNode().getElementType();
            IElementType childType = child.getNode().getElementType();
            boolean expression = TscriptElementTypes.EXPRESSIONS.contains(childType);
            boolean head = expression && firstChildOf(statement, TscriptElementTypes.EXPRESSIONS) == child;
            if (type == TscriptElementTypes.SWITCH_STMT || type == TscriptElementTypes.IF_STMT) {
                if (head) return List.of("then");
            }
            else if (type == TscriptElementTypes.CASE_CLAUSE || type == TscriptElementTypes.WHILE_STMT) {
                if (head) return List.of("do");
            }
            else if (type == TscriptElementTypes.FOR_STMT) {
                if (statement.getNode().findChildByType(TscriptTokenTypes.DO) != null) continue;
                boolean afterIn = statement.getNode().findChildByType(TscriptTokenTypes.IN) != null;
                if (childType == TscriptElementTypes.VAR_DEF) return List.of("in");
                if (expression) return afterIn ? List.of("do") : List.of("in", "do");
            }
            else if (type == TscriptElementTypes.TRY_STMT) {
                if (childType == TscriptElementTypes.VAR_DEF) return List.of("do");
            }
        }
        return List.of();
    }

    private static PsiElement firstChildOf(PsiElement parent, TokenSet types) {
        for (PsiElement child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (types.contains(child.getNode().getElementType())) return child;
        }
        return null;
    }

    private static boolean isStatementStart(TscriptReferenceExpression ref) {
        PsiElement parent = ref.getParent();
        return parent != null && parent.getNode().getElementType() == TscriptElementTypes.EXPR_STMT && parent.getFirstChild() == ref;
    }

    private static boolean isAtFileStart(PsiElement position) {
        PsiFile file = position.getContainingFile();
        for (PsiElement child = file.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getTextRange().getEndOffset() > position.getTextRange().getStartOffset()) return true;
            if (!(child instanceof TscriptImportStatement) && !(child instanceof TscriptModuleDeclaration)
                    && !(child instanceof TscriptIncludeStatement)
                    && !TscriptTokenTypes.COMMENTS.contains(child.getNode().getElementType())
                    && child.getNode().getElementType() != TscriptTokenTypes.WHITE_SPACE) {
                return false;
            }
        }
        return true;
    }

    /**
     * The Tscript files that can be included: the paths relative to the directory of the
     * including file (also in sub directories), {@code include "<caret>";}.
     */
    private static void completeIncludedFiles(CompletionParameters parameters, TscriptIncludeStatement include,
                                              CompletionResultSet result) {
        PsiElement string = parameters.getPosition();
        int start = string.getTextRange().getStartOffset() + 1;
        int caret = parameters.getOffset();
        if (caret < start) return;
        String prefix = string.getText().substring(1, Math.min(string.getTextLength(), caret - string.getTextRange().getStartOffset()));
        VirtualFile original = parameters.getOriginalFile().getVirtualFile();
        if (original == null || original.getParent() == null) return;
        VirtualFile directory = original.getParent();
        CompletionResultSet files = result.withPrefixMatcher(prefix);
        Set<String> proposed = new HashSet<>();
        visitIncludableFiles(directory, 4, original, path -> {
            if (proposed.add(path)) files.addElement(PrioritizedLookupElement.withPriority(
                    LookupElementBuilder.create(path).withIcon(TscriptIcons.FILE), 1));
        });
        // as the compiler, files that are not next to the including file are searched in the
        // library roots (TSCRIPT_HOME, TSCRIPT_PATH) and the standard library (the tdk)
        List<VirtualFile> libraryRoots = TscriptLibraryRoots.virtualRoots();
        for (VirtualFile root : TscriptLibraryRoots.includeRoots(original)) {
            String library = libraryName(root, libraryRoots);
            visitIncludableFiles(root, 6, original, path -> {
                // a package can be included by its directory: 'regex' for regex/__init__.tscript
                String init = "/" + TscriptLibraries.INIT + TscriptLibraries.EXTENSION;
                List<String> names = path.endsWith(init) ? List.of(path, path.substring(0, path.length() - init.length())) : List.of(path);
                for (String name : names) {
                    if (proposed.add(name)) files.addElement(PrioritizedLookupElement.withPriority(
                            LookupElementBuilder.create(name).withIcon(TscriptIcons.FILE).withTypeText(library, true), 0));
                }
            });
        }
        result.stopHere();
    }

    /** The '.tscript' files under a directory (without hidden directories and 'out'), relative to it. */
    private static void visitIncludableFiles(VirtualFile directory, int depth, VirtualFile including,
                                             java.util.function.Consumer<String> consumer) {
        VfsUtilCore.visitChildrenRecursively(directory, new VirtualFileVisitor<Void>(VirtualFileVisitor.limit(depth)) {
            @Override
            public boolean visitFile(@NotNull VirtualFile file) {
                if (file.isDirectory()) return file.equals(directory)
                        || (!file.getName().startsWith(".") && !file.getName().equals("out"));
                if (!"tscript".equalsIgnoreCase(file.getExtension()) || file.equals(including)) return true;
                String path = VfsUtilCore.getRelativePath(file, directory, '/');
                if (path != null) consumer.accept(path);
                return true;
            }
        });
    }

    /** The name of a root of {@link TscriptLibraryRoots#includeRoots()} as shown under External Libraries. */
    private static String libraryName(VirtualFile root, List<VirtualFile> libraryRoots) {
        return libraryRoots.contains(root) ? TscriptTdkLibraryProvider.LIBRARY_ROOTS_NAME : TscriptTdkLibraryProvider.LIBRARY_NAME;
    }

    private static void addKeywordList(List<String> keywords, CompletionResultSet result, double priority) {
        for (String keyword : keywords) {
            LookupElement element = LookupElementBuilder.create(keyword).bold()
                    .withInsertHandler(KeywordInsertHandler.INSTANCE);
            result.addElement(PrioritizedLookupElement.withPriority(element, priority));
        }
    }

    // ------------------------------------------------------------------------------------------ declarations

    private static void addDeclarations(Map<String, PsiElement> variants, CompletionResultSet result) {
        for (Map.Entry<String, PsiElement> entry : variants.entrySet()) {
            result.addElement(createLookup(entry.getKey(), entry.getValue()));
        }
    }

    static LookupElement createLookup(String name, PsiElement declaration) {
        PsiElement target = declaration;
        if (declaration instanceof TscriptImportSegment) {
            PsiElement resolved = TscriptResolveUtil.followImports(declaration);
            if (resolved != null) target = resolved;
        }
        LookupElementBuilder builder = LookupElementBuilder.create(target, name);
        boolean builtin = TscriptBuiltins.isBuiltinsFile(target.getContainingFile());
        double priority = builtin ? 0 : 1;

        if (target instanceof TscriptNamedElementImpl named) builder = builder.withIcon(named.getElementIcon());
        else if (target instanceof TscriptFile file) builder = builder.withIcon(TscriptIcons.moduleIcon(file));

        if (target instanceof TscriptFunctionDeclaration function) {
            if (function.getParameterList() != null) {
                builder = builder.withTailText("(" + TscriptPsiUtil.parameterText(function.getParameters()) + ")", true);
            }
            builder = builder.withInsertHandler(function.getParameters().isEmpty() && function.getParameterList() != null
                    ? ParenthesesInsertHandler.NO_PARAMETERS : ParenthesesInsertHandler.WITH_PARAMETERS);
        }
        else if (target instanceof TscriptClassDeclaration cls) {
            List<TscriptParameter> params = TscriptCallUtil.getParameters(cls);
            builder = builder.withTailText("(" + TscriptPsiUtil.parameterText(params) + ")", true);
        }
        else if (target instanceof TscriptParameter) {
            priority += 2;
        }
        else if (target instanceof TscriptVariable variable && !variable.isGlobal() && !variable.isField()) {
            priority += 2;
        }

        String typeText = null;
        TscriptTypeDeclaration owner = target instanceof TscriptNamedElement ? TscriptMember.getContainingType(target) : null;
        if (owner != null) typeText = owner.getName();
        else if (target instanceof TscriptNamedElement named && !(target instanceof TscriptParameter)
                && TscriptPsiUtil.getLocalScopeOwner(target) == null) {
            PsiFile file = target.getContainingFile();
            if (builtin) typeText = "builtin";
            else if (file instanceof TscriptFile tscriptFile && tscriptFile.getModuleName() != null) typeText = tscriptFile.getModuleName();
            else typeText = named.getKindName();
        }
        if (typeText != null) builder = builder.withTypeText(typeText, true);
        return PrioritizedLookupElement.withPriority(builder, priority);
    }

    /**
     * The members that can be used after the qualifier, as at runtime: all after {@code this.},
     * only public ones after any other expression ({@code x.}, {@code Type.}).
     */
    private static TscriptVisibility minimumVisibility(TscriptReferenceExpression ref) {
        PsiElement qualifier = ref.getQualifier();
        if (qualifier != null && qualifier.getNode().getElementType() == TscriptElementTypes.THIS_EXPR) return TscriptVisibility.PRIVATE;
        return TscriptVisibility.PUBLIC;
    }

    /** The variants without the members that are less visible than {@code minimum}. */
    private static Map<String, PsiElement> accessible(Map<String, PsiElement> variants, TscriptVisibility minimum) {
        Map<String, PsiElement> result = new LinkedHashMap<>();
        for (Map.Entry<String, PsiElement> entry : variants.entrySet()) {
            if (isAccessible(entry.getValue(), minimum)) result.put(entry.getKey(), entry.getValue());
        }
        return result;
    }

    private static boolean isAccessible(PsiElement member, TscriptVisibility minimum) {
        TscriptVisibility visibility = TscriptMember.getVisibility(member);
        return visibility == null || visibility.ordinal() <= minimum.ordinal();
    }

    private static void completeMembers(TscriptReferenceExpression ref, CompletionResultSet result, boolean dumb) {
        if (dumb) return;
        TscriptVisibility minimum = minimumVisibility(ref);
        Map<String, PsiElement> variants = accessible(TscriptResolveUtil.collectVariants(ref), minimum);
        if (!variants.isEmpty()) {
            addDeclarations(variants, result);
            return;
        }
        // unknown type: suggest the members of all classes of this file and of the builtin types
        Map<String, PsiElement> guesses = new LinkedHashMap<>();
        List<TscriptFile> files = new ArrayList<>();
        if (ref.getContainingFile() instanceof TscriptFile file) files.add(file);
        TscriptFile builtins = TscriptBuiltins.getFile(ref.getProject());
        if (builtins != null) files.add(builtins);
        for (TscriptFile file : files) {
            for (TscriptNamedElement declaration : file.getDeclarations()) {
                if (declaration instanceof TscriptClassDeclaration cls) {
                    for (TscriptNamedElement member : cls.getMembers()) {
                        if (member.getName() != null && !TscriptMember.isStatic(member) && isAccessible(member, minimum)) {
                            guesses.putIfAbsent(member.getName(), member);
                        }
                    }
                }
            }
        }
        for (Map.Entry<String, PsiElement> entry : guesses.entrySet()) {
            result.addElement(PrioritizedLookupElement.withPriority(createLookup(entry.getKey(), entry.getValue()), -1));
        }
    }

    private static void completeNamedArguments(PsiElement position, CompletionResultSet result) {
        for (TscriptParameter parameter : TscriptCallUtil.getCalledParameters(position)) {
            String name = parameter.getName();
            if (name == null) continue;
            LookupElement element = LookupElementBuilder.create(parameter, name + " = ")
                    .withPresentableText(name + " =")
                    .withIcon(TscriptIcons.PARAMETER)
                    .withTypeText("named argument", true);
            result.addElement(PrioritizedLookupElement.withPriority(element, 5));
        }
    }

    private static void completeImport(TscriptImportSegment segment, CompletionResultSet result) {
        List<TscriptImportSegment> path = segment.getPath();
        int index = path.indexOf(segment);
        StringBuilder prefix = new StringBuilder();
        for (int i = 0; i < index; i++) prefix.append(path.get(i).getName()).append('.');

        // the next segments: modules (the Tscript icon), packages (their own module is an __init__.tscript) and
        // folders that only hold modules (both with the package icon)
        Map<String, Boolean> nextSegments = new LinkedHashMap<>();
        for (String module : TscriptModuleIndex.getAllModuleNames(segment.getProject())) {
            if (!module.startsWith(prefix.toString())) continue;
            String rest = module.substring(prefix.length());
            int dot = rest.indexOf('.');
            String next = dot < 0 ? rest : rest.substring(0, dot);
            if (!next.isEmpty()) nextSegments.merge(next, dot < 0, Boolean::logicalOr);
        }
        for (Map.Entry<String, Boolean> next : nextSegments.entrySet()) {
            boolean isPackage = !next.getValue() || isPackageModule(segment.getProject(), prefix + next.getKey());
            result.addElement(LookupElementBuilder.create(next.getKey())
                    .withIcon(isPackage ? TscriptIcons.PACKAGE : TscriptIcons.MODULE)
                    .withTypeText(isPackage ? "package" : "module", true));
        }
        Set<String> added = new HashSet<>(nextSegments.keySet());
        // the module of 'from <module> import ...' has no members to complete
        TscriptImportStatement statement = segment.getImportStatement();
        boolean fromModule = statement != null && statement.isFromImport()
                && !statement.getPaths().isEmpty() && statement.getPaths().get(0) == segment.getParent();
        if (index > 0 && !fromModule) {
            PsiReference previous = path.get(index - 1).getReference();
            PsiElement container = previous == null ? null : previous.resolve();
            if (container != null) {
                Map<String, PsiElement> members = new LinkedHashMap<>();
                TscriptResolveUtil.processMembers(container, (name, declaration) -> {
                    members.putIfAbsent(name, declaration);
                    return true;
                }, new HashSet<>(), true);
                for (Map.Entry<String, PsiElement> entry : members.entrySet()) {
                    if (added.add(entry.getKey())) {
                        LookupElementBuilder builder = LookupElementBuilder.create(entry.getValue(), entry.getKey());
                        if (entry.getValue() instanceof TscriptNamedElementImpl named) builder = builder.withIcon(named.getElementIcon());
                        result.addElement(builder);
                    }
                }
            }
        }
    }

    /** Whether the position directly follows the module of an unfinished {@code from a.b} (without 'import'). */
    private static boolean afterFromModule(PsiElement position) {
        PsiElement prev = PsiTreeUtil.prevVisibleLeaf(position);
        if (prev == null || !(prev.getParent() instanceof TscriptImportSegment segment)) return false;
        TscriptImportStatement statement = segment.getImportStatement();
        if (statement == null || !statement.isFromImport() || statement.getPaths().size() != 1) return false;
        if (statement.getNode().findChildByType(TscriptTokenTypes.IMPORT) != null) return false;
        return statement.getPaths().get(0) == segment.getParent() && !PsiTreeUtil.isAncestor(statement, position, false);
    }

    /** Whether the module of the name is a package: its file is an {@code __init__.tscript}. */
    private static boolean isPackageModule(com.intellij.openapi.project.Project project, String name) {
        for (PsiElement module : TscriptModuleIndex.findModules(project, name)) {
            if (TscriptIcons.moduleIcon(module.getContainingFile()) == TscriptIcons.PACKAGE) return true;
        }
        return false;
    }

    private static final class KeywordInsertHandler implements com.intellij.codeInsight.completion.InsertHandler<LookupElement> {
        static final KeywordInsertHandler INSTANCE = new KeywordInsertHandler();
        private static final Set<String> NO_SPACE = Set.of("this", "super", "true", "false", "null", "break", "continue",
                "constructor");

        @Override
        public void handleInsert(@NotNull InsertionContext context, @NotNull LookupElement item) {
            String keyword = item.getLookupString();
            if (keyword.equals("public") || keyword.equals("private") || keyword.equals("protected")) {
                insertIfAbsent(context, ":");
                return;
            }
            if (NO_SPACE.contains(keyword)) return;
            insertIfAbsent(context, " ");
        }

        private static void insertIfAbsent(InsertionContext context, String text) {
            int tail = context.getTailOffset();
            CharSequence chars = context.getDocument().getCharsSequence();
            if (tail < chars.length() && chars.subSequence(tail, Math.min(chars.length(), tail + text.length())).toString().equals(text)) {
                context.getEditor().getCaretModel().moveToOffset(tail + text.length());
                return;
            }
            context.getDocument().insertString(tail, text);
            context.getEditor().getCaretModel().moveToOffset(tail + text.length());
        }
    }
}
