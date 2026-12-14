package com.tscript.intellij.inspections;

import com.intellij.codeInsight.daemon.impl.quickfix.RenameElementFix;
import com.intellij.codeInspection.*;
import com.intellij.codeInspection.options.OptPane;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.application.options.CodeStyle;
import com.intellij.psi.codeStyle.CodeStyleManager;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.annotator.TscriptCompilerAnnotator;
import com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static com.intellij.codeInspection.options.OptPane.checkbox;

/**
 * Code that does not follow the code style, as weak warnings with the quick fix "Reformat file".
 * <p>
 * The formatting problems are the differences between the file and the file reformatted with
 * the code style settings (Settings | Editor | Code Style | Tscript): a warning is shown exactly
 * where "Reformat file" changes something, so the fix always removes all of them. The names are
 * checked as by the style guide of the reference implementation (the compiler's checkstyle):
 * classes start with a capital letter, variables, functions and namespaces do not.
 * <p>
 * In a project with {@code checkstyle on} the compiler rejects wrong indentation and names: these
 * are warnings then.
 */
public class TscriptCodeStyleInspection extends LocalInspectionTool {

    /** Files larger than this are not reformatted for the check. */
    private static final int MAX_LENGTH = 200_000;

    public boolean CHECK_NAMES = true;

    @Override
    public @NotNull OptPane getOptionsPane() {
        return OptPane.pane(checkbox("CHECK_NAMES",
                "Report names that do not follow the capitalization of the style guide"));
    }

    @Override
    public ProblemDescriptor @Nullable [] checkFile(@NotNull PsiFile file, @NotNull InspectionManager manager, boolean isOnTheFly) {
        if (!(file instanceof TscriptFile tscriptFile) || TscriptBuiltins.isBuiltinsFile(file)
                || TscriptDebuggerEditorsProvider.isDebuggerFragment(file)) {
            return null;
        }
        boolean checkstyle = TscriptCompilerAnnotator.isCheckstyleEnabled(tscriptFile);
        List<ProblemDescriptor> problems = new ArrayList<>();
        // the formatter can not format code with syntax errors reliably
        if (!PsiTreeUtil.hasErrorElements(file) && file.getTextLength() <= MAX_LENGTH) {
            checkFormatting(file, manager, isOnTheFly, checkstyle, problems);
        }
        if (CHECK_NAMES) checkNames(file, manager, isOnTheFly, checkstyle, problems);
        return problems.toArray(ProblemDescriptor.EMPTY_ARRAY);
    }

    // ------------------------------------------------------------------------------------------ formatting

    /** A whitespace of the file that the formatter changes. */
    private record Mismatch(int start, int end, String found, String expected) {
    }

    /**
     * The whitespace that the formatter changes, null if the formatter changes more than
     * whitespace (it should not).
     */
    static @Nullable List<Mismatch> mismatches(PsiFile file) {
        String original = file.getText();
        PsiFile copy = (PsiFile) file.copy();
        CodeStyleManager.getInstance(file.getProject()).reformat(copy);
        String formatted = copy.getText();

        List<Mismatch> result = new ArrayList<>();
        int i = 0, j = 0;
        int n = original.length(), m = formatted.length();
        while (true) {
            int is = i, js = j;
            while (i < n && Character.isWhitespace(original.charAt(i))) i++;
            while (j < m && Character.isWhitespace(formatted.charAt(j))) j++;
            String found = original.substring(is, i);
            String expected = formatted.substring(js, j);
            if (!found.equals(expected)) result.add(new Mismatch(is, i, found, expected));
            if (i >= n || j >= m) return i >= n && j >= m ? result : null;
            if (original.charAt(i) != formatted.charAt(j)) return null;
            i++;
            j++;
        }
    }

    private enum Side { BEFORE, AFTER }

    private enum Kind { MISSING, UNEXPECTED, WRONG }

    private static void checkFormatting(PsiFile file, InspectionManager manager, boolean isOnTheFly, boolean checkstyle,
                                        List<ProblemDescriptor> problems) {
        List<Mismatch> mismatches = mismatches(file);
        if (mismatches == null) return;
        LocalQuickFix[] fixes = {new ReformatFileFix(), new ReformatLinesFix()};
        int tabSize = CodeStyle.getIndentOptions(file).TAB_SIZE;

        // the spacing problems of a token (before and after it), in the order of the file
        Map<PsiElement, EnumMap<Side, Kind>> spacing = new LinkedHashMap<>();
        for (Mismatch mismatch : mismatches) {
            String found = mismatch.found();
            String expected = mismatch.expected();
            int start = mismatch.start();
            if (found.contains("\n") || expected.contains("\n")) {
                // trailing whitespace: before the first line break
                int foundBreak = found.indexOf('\n');
                int expectedBreak = expected.indexOf('\n');
                if (foundBreak > 0 && expectedBreak == 0) {
                    PsiElement at = file.findElementAt(start);
                    if (at != null) {
                        problems.add(manager.createProblemDescriptor(file, new TextRange(start, start + foundBreak),
                                "Trailing whitespace", ProblemHighlightType.GENERIC_ERROR_OR_WARNING, isOnTheFly, fixes));
                    }
                    found = found.substring(foundBreak);
                    start += foundBreak;
                    expected = expected.substring(expectedBreak);
                    if (found.equals(expected)) continue;
                }
                PsiElement next = file.findElementAt(mismatch.end());
                if (next == null) continue;
                long foundLines = found.chars().filter(c -> c == '\n').count();
                long expectedLines = expected.chars().filter(c -> c == '\n').count();
                String message;
                boolean indentation = false;
                if (foundLines > expectedLines && expectedLines > 0) message = "Too many blank lines";
                else if (foundLines != expectedLines) message = foundLines > expectedLines ? "Unexpected line break" : "Line break expected";
                else {
                    int foundIndent = columns(found.substring(found.lastIndexOf('\n') + 1), tabSize);
                    int expectedIndent = columns(expected.substring(expected.lastIndexOf('\n') + 1), tabSize);
                    if (foundIndent == expectedIndent) message = "Indentation with tabs and spaces does not match the code style";
                    else message = "Wrong indentation: " + expectedIndent + " spaces expected, " + foundIndent + " found";
                    indentation = true;
                }
                ProblemHighlightType type = indentation && checkstyle
                        ? ProblemHighlightType.WARNING : ProblemHighlightType.GENERIC_ERROR_OR_WARNING;
                problems.add(manager.createProblemDescriptor(next, next, message, type, isOnTheFly, fixes));
                continue;
            }

            Kind kind = found.isEmpty() ? Kind.MISSING : expected.isEmpty() ? Kind.UNEXPECTED : Kind.WRONG;
            PsiElement before = mismatch.start() > 0 ? file.findElementAt(mismatch.start() - 1) : null;
            PsiElement after = file.findElementAt(mismatch.end());
            Side side;
            PsiElement subject;
            if (isKeyword(before)) { subject = before; side = Side.AFTER; }
            else if (isKeyword(after)) { subject = after; side = Side.BEFORE; }
            else if (isOperator(before)) { subject = before; side = Side.AFTER; }
            else if (isOperator(after)) { subject = after; side = Side.BEFORE; }
            else if (isOpening(before)) { subject = before; side = Side.AFTER; }
            else if (isPunctuation(after)) { subject = after; side = Side.BEFORE; }
            else { subject = before != null ? before : after; side = before != null ? Side.AFTER : Side.BEFORE; }
            if (subject == null) continue;
            spacing.computeIfAbsent(subject, k -> new EnumMap<>(Side.class)).put(side, kind);
        }

        for (var entry : spacing.entrySet()) {
            problems.add(manager.createProblemDescriptor(entry.getKey(), entry.getKey(), spacingMessage(entry.getKey(), entry.getValue()),
                    ProblemHighlightType.GENERIC_ERROR_OR_WARNING, isOnTheFly, fixes));
        }
    }

    private static int columns(String indent, int tabSize) {
        int columns = 0;
        for (char c : indent.toCharArray()) columns = c == '\t' ? (columns / tabSize + 1) * tabSize : columns + 1;
        return columns;
    }

    /** E.g. "Missing spaces around '=' in named argument", "Unexpected space after unary '-'". */
    static String spacingMessage(PsiElement token, Map<Side, Kind> sides) {
        String where;
        Kind kind;
        if (sides.size() == 2) {
            kind = sides.get(Side.BEFORE) == sides.get(Side.AFTER) ? sides.get(Side.BEFORE) : Kind.WRONG;
            where = " around ";
        }
        else {
            Side side = sides.keySet().iterator().next();
            kind = sides.get(side);
            where = side == Side.BEFORE ? " before " : " after ";
        }
        String spaces = sides.size() == 2 ? "spaces" : "space";
        String start = switch (kind) {
            case MISSING -> "Missing " + spaces;
            case UNEXPECTED -> "Unexpected " + spaces;
            case WRONG -> "Wrong spacing";
        };
        return start + where + describe(token);
    }

    /** The token in quotes, with the construct it belongs to where that matters. */
    private static String describe(PsiElement token) {
        IElementType type = token.getNode().getElementType();
        IElementType parent = token.getParent() == null ? null : token.getParent().getNode().getElementType();
        String text = "'" + token.getText() + "'";
        if (type == TscriptTokenTypes.EQ_ASSIGN) {
            if (parent == TscriptElementTypes.NAMED_ARGUMENT) return text + " in named argument";
            if (parent == TscriptElementTypes.PARAMETER) return text + " of default value";
            if (parent == TscriptElementTypes.CLOSURE) return text + " in closure";
        }
        if (type == TscriptTokenTypes.COLON) {
            if (parent == TscriptElementTypes.RANGE_EXPR) return text + " in range";
            if (parent == TscriptElementTypes.TYPE_HINT) return text + " of type hint";
            if (parent == TscriptElementTypes.DICT_ENTRY) return text + " in dictionary entry";
        }
        if ((type == TscriptTokenTypes.MINUS || type == TscriptTokenTypes.PLUS) && parent == TscriptElementTypes.PREFIX_EXPR) {
            return "unary " + text;
        }
        return text;
    }

    private static final TokenSet OPERATOR_TOKENS = TokenSet.orSet(TscriptTokenTypes.OPERATORS,
            TokenSet.create(TscriptTokenTypes.COLON, TscriptTokenTypes.BAR));

    private static final TokenSet OPENING = TokenSet.create(TscriptTokenTypes.LPAREN, TscriptTokenTypes.LBRACKET,
            TscriptTokenTypes.LBRACE, TscriptTokenTypes.COMMA);

    private static boolean isKeyword(@Nullable PsiElement element) {
        return element != null && TscriptTokenTypes.KEYWORDS.contains(element.getNode().getElementType())
                && !TscriptTokenTypes.LITERAL_KEYWORDS.contains(element.getNode().getElementType());
    }

    private static boolean isOperator(@Nullable PsiElement element) {
        return element != null && OPERATOR_TOKENS.contains(element.getNode().getElementType());
    }

    private static boolean isOpening(@Nullable PsiElement element) {
        return element != null && OPENING.contains(element.getNode().getElementType());
    }

    /** Not a word (identifier or literal), whitespace or comment. */
    private static boolean isPunctuation(@Nullable PsiElement element) {
        if (element == null) return false;
        IElementType type = element.getNode().getElementType();
        return type != TscriptTokenTypes.IDENTIFIER && !TscriptTokenTypes.COMMENTS.contains(type)
                && !Character.isLetterOrDigit(element.getText().isEmpty() ? ' ' : element.getText().charAt(0))
                && element.getText().charAt(0) != '"';
    }

    // ------------------------------------------------------------------------------------------ names

    private static void checkNames(PsiFile file, InspectionManager manager, boolean isOnTheFly, boolean checkstyle,
                                   List<ProblemDescriptor> problems) {
        ProblemHighlightType type = checkstyle ? ProblemHighlightType.WARNING : ProblemHighlightType.GENERIC_ERROR_OR_WARNING;
        for (TscriptNamedElement element : PsiTreeUtil.findChildrenOfType(file, TscriptNamedElement.class)) {
            String kind = kindOf(element);
            String name = element.getName();
            PsiElement id = element.getNameIdentifier();
            if (kind == null || name == null || name.isEmpty() || id == null) continue;
            boolean isClass = element instanceof TscriptClassDeclaration;
            String message;
            String suggestion;
            if (isClass && !Character.isUpperCase(name.charAt(0))) {
                message = "Class name '" + name + "' should start with a capital letter";
                suggestion = Character.toUpperCase(name.charAt(0)) + name.substring(1);
            }
            else if (!isClass && Character.isUpperCase(name.charAt(0))) {
                message = capitalize(kind) + " name '" + name + "' should start with a lower case letter or '_'";
                suggestion = Character.toLowerCase(name.charAt(0)) + name.substring(1);
            }
            else continue;
            LocalQuickFix[] fixes = Character.isLetter(suggestion.charAt(0)) && !suggestion.equals(name)
                    ? new LocalQuickFix[]{new RenameElementFix(element, suggestion)} : LocalQuickFix.EMPTY_ARRAY;
            problems.add(manager.createProblemDescriptor(id, id, message, type, isOnTheFly, fixes));
        }
    }

    /** The kind of names the style guide checks: classes, variables, functions and namespaces. */
    private static @Nullable String kindOf(TscriptNamedElement element) {
        if (element instanceof TscriptClassDeclaration) return "class";
        if (element instanceof TscriptNamespaceDeclaration) return "namespace";
        if (element instanceof TscriptFunctionDeclaration) return "function";
        if (element instanceof TscriptVariable) return "variable";
        return null;
    }

    private static String capitalize(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------------------------------ fixes

    /** Reformats the file. */
    static final class ReformatFileFix implements LocalQuickFix {

        @Override
        public @NotNull String getFamilyName() {
            return "Reformat file";
        }

        @Override
        public void applyFix(@NotNull com.intellij.openapi.project.Project project, @NotNull ProblemDescriptor descriptor) {
            PsiElement element = descriptor.getPsiElement();
            if (element == null) return;
            CodeStyleManager.getInstance(project).reformat(element.getContainingFile());
        }
    }

    /** Reformats the lines of the problem. */
    static final class ReformatLinesFix implements LocalQuickFix {

        @Override
        public @NotNull String getFamilyName() {
            return "Reformat this line";
        }

        @Override
        public void applyFix(@NotNull com.intellij.openapi.project.Project project, @NotNull ProblemDescriptor descriptor) {
            PsiElement element = descriptor.getPsiElement();
            if (element == null) return;
            PsiFile file = element.getContainingFile();
            var document = com.intellij.psi.PsiDocumentManager.getInstance(project).getDocument(file);
            if (document == null) return;
            TextRange range = descriptor.getTextRangeInElement() != null
                    ? descriptor.getTextRangeInElement().shiftRight(element.getTextRange().getStartOffset())
                    : element.getTextRange();
            int start = document.getLineStartOffset(document.getLineNumber(range.getStartOffset()));
            int end = document.getLineEndOffset(document.getLineNumber(range.getEndOffset()));
            CodeStyleManager.getInstance(project).reformatText(file, start, end);
        }
    }
}
