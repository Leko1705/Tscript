package com.tscript.compiler.tools;

import com.tscript.compiler.impl.parse.Parser;
import com.tscript.compiler.impl.parse.TscriptParser;
import com.tscript.compiler.impl.utils.DottetClassNameFormatter;
import com.tscript.compiler.source.tree.*;
import com.tscript.compiler.source.utils.ClassNameFormatter;
import com.tscript.compiler.source.utils.TreeScanner;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Iterator;

/**
 * A Transpiler transpiling the tree format to tscript code.
 * The transpiler can be specified for the web version.
 * (<a href=https://tglas.github.io/tscript/>web version</a>)
 *
 * @since 1.0
 * @author Lennart Köhler
 */
public class TscriptTranspiler extends TreeScanner<StringBuilder, Void> implements Transpiler {

    private static final ClassNameFormatter FMT = new DottetClassNameFormatter();

    private final boolean webVersion;

    /**
     * The function that replaces {@code >>>} in the web version, which has no unsigned shift: the
     * value of {@code x} as an unsigned 32-bit number divided by {@code 2^n}, computed with
     * Integers only (no intermediate result leaves the Integer range). Like the shift, it uses the
     * lowest 5 bits of {@code n}.
     */
    static final String WEB_UNSIGNED_SHIFT = "tscript_unsignedShiftRight";

    private static final String WEB_UNSIGNED_SHIFT_FUNCTION = """
            function tscript_unsignedShiftRight(x, n) {
                var k = n % 32;
                if k == 0 then return x;
                var shifted = x // 2^(k - 1) // 2;
                if x >= 0 then return shifted;
                return shifted + 2^(31 - k) + 2^(31 - k);
            }
            """;

    /** Whether the program uses {@code >>>}, which the web version gets as a function. */
    private boolean usesUnsignedShift;

    /**
     * Creates a new tscript transpiler instance.
     * @param webVersion true if this transpiler targets the web version, else false
     */
    public TscriptTranspiler(boolean webVersion) {
        this.webVersion = webVersion;
    }

    public TscriptTranspiler() {
        this(false);
    }

    @Override
    public void run(InputStream in, OutputStream out, String[] args) {
        StringBuilder s = new StringBuilder();
        Parser parser = TscriptParser.getDefaultSetup(in);
        Tree tree = parser.parseProgram();
        tree.accept(this, s);
        try {
            out.write(s.toString().getBytes());
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public Void visitArgument(ArgumentTree node, StringBuilder stringBuilder) {
        if (node.getName() != null){
            stringBuilder.append(node.getName());
            stringBuilder.append("=");
        }
        scan(node.getExpression(), stringBuilder);
        return null;
    }

    @Override
    public Void visitArray(ArrayTree node, StringBuilder stringBuilder) {
        stringBuilder.append("[");
        Iterator<? extends ExpressionTree> itr = node.getContents().iterator();

        if (itr.hasNext()){
            scan(itr.next(), stringBuilder);
            while (itr.hasNext()){
                stringBuilder.append(", ");
                scan(itr.next(), stringBuilder);
            }
        }
        stringBuilder.append("]");
        return null;
    }

    @Override
    public Void visitAssign(AssignTree node, StringBuilder stringBuilder) {
        Operation operation = node.getOperationType();
        scan(node.getLeftOperand(), stringBuilder);
        if (operation == null) {
            stringBuilder.append(" = ");
            scan(node.getRightOperand(), stringBuilder);
        }
        else if (webVersion && operation == Operation.SHIFT_AL) {
            // the web version has no shifts: x <<= n is x *= 2^n (the target is evaluated once)
            stringBuilder.append(" *= (2^");
            scan(node.getRightOperand(), stringBuilder);
            stringBuilder.append(")");
        }
        else if (webVersion && operation == Operation.SHIFT_AR) {
            // x >>= n is x //= 2^n
            stringBuilder.append(" //= (2^");
            scan(node.getRightOperand(), stringBuilder);
            stringBuilder.append(")");
        }
        else if (webVersion && operation == Operation.SHIFT_LR) {
            // only for targets without side effects, see visitExpressionStatement: x = shift(x, n)
            stringBuilder.append(" = ");
            writeOperation(operation, node.getLeftOperand(), node.getRightOperand(), stringBuilder);
        }
        else {
            stringBuilder.append(" ").append(operation.encoding).append("= ");
            scan(node.getRightOperand(), stringBuilder);
        }
        return null;
    }

    @Override
    public Void visitBinaryOperation(BinaryOperationTree node, StringBuilder stringBuilder) {
        writeOperation(node.getOperationType(), node.getLeftOperand(), node.getRightOperand(), stringBuilder);
        return null;
    }

    private void writeOperation(Operation operation, ExpressionTree left, ExpressionTree right, StringBuilder stringBuilder) {
        stringBuilder.append("(");

        switch (operation){
            case SHIFT_AR -> {
                if (webVersion) {
                    scan(left, stringBuilder);
                    stringBuilder.append(" // (2^");
                    scan(right, stringBuilder);
                    stringBuilder.append(")");
                }
                else {
                    scan(left, stringBuilder);
                    stringBuilder.append(" ").append(operation.encoding).append(" ");
                    scan(right, stringBuilder);
                }
            }
            case SHIFT_LR -> {
                if (webVersion) {
                    usesUnsignedShift = true;
                    stringBuilder.append(WEB_UNSIGNED_SHIFT).append("(");
                    scan(left, stringBuilder);
                    stringBuilder.append(", ");
                    scan(right, stringBuilder);
                    stringBuilder.append(")");
                }
                else {
                    scan(left, stringBuilder);
                    stringBuilder.append(" ").append(operation.encoding).append(" ");
                    scan(right, stringBuilder);
                }
            }
            case SHIFT_AL -> {
                if (webVersion) {
                    scan(left, stringBuilder);
                    stringBuilder.append(" * (2^");
                    scan(right, stringBuilder);
                    stringBuilder.append(")");
                }
                else {
                    scan(left, stringBuilder);
                    stringBuilder.append(" ").append(operation.encoding).append(" ");
                    scan(right, stringBuilder);
                }
            }
            default -> {
                scan(left, stringBuilder);
                stringBuilder.append(" ").append(operation.encoding).append(" ");
                scan(right, stringBuilder);
            }
        }
        stringBuilder.append(")");
    }

    @Override
    public Void visitBlock(BlockTree node, StringBuilder stringBuilder) {
        stringBuilder.append("{");
        for (StatementTree statement : node.getStatements()) {
            statement.accept(this, stringBuilder);
        }
        stringBuilder.append("}");
        return null;
    }

    @Override
    public Void visitBoolean(BooleanTree node, StringBuilder stringBuilder) {
        stringBuilder.append(node.get());
        return null;
    }

    @Override
    public Void visitBreak(BreakTree node, StringBuilder stringBuilder) {
        stringBuilder.append("break;");
        return null;
    }

    @Override
    public Void visitCall(CallTree node, StringBuilder stringBuilder) {
        scan(node.getCalled(), stringBuilder);
        stringBuilder.append("(");
        Iterator<? extends ArgumentTree> argItr = node.getArguments().iterator();
        if (argItr.hasNext()){
            scan(argItr.next(), stringBuilder);
            while (argItr.hasNext()){
                stringBuilder.append(", ");
                scan(argItr.next(), stringBuilder);
            }
        }
        stringBuilder.append(")");
        return null;
    }

    @Override
    public Void visitClass(ClassTree node, StringBuilder stringBuilder) {
        writeVisibilityAndAbstract(node.getModifiers(), stringBuilder);
        stringBuilder.append("class ").append(node.getName());

        if (node.getSuper() != null && !node.getSuper().isEmpty()) {
            String superName = FMT.format(node.getSuper());
            stringBuilder.append(": ").append(superName);
        }
        stringBuilder.append("{");

        boolean outerNamespace = inNamespace;
        inNamespace = false;
        for (Tree member : node.getMembers()) {
            scan(member, stringBuilder);
        }
        inNamespace = outerNamespace;

        stringBuilder.append("} ");
        return null;
    }

    @Override
    public Void visitClosure(ClosureTree node, StringBuilder stringBuilder) {
        stringBuilder.append(node.getName());
        if (node.getInitializer() != null){
            stringBuilder.append("=");
            scan(node.getInitializer(), stringBuilder);
        }
        return null;
    }

    @Override
    public Void visitConstructor(ConstructorTree node, StringBuilder stringBuilder) {
        scan(node.getModifiers(), stringBuilder);
        stringBuilder.append(" constructor(");
        Iterator<? extends ParameterTree> paramItr = node.getParameters().iterator();
        if (paramItr.hasNext()){
            scan(paramItr.next(), stringBuilder);
            while (paramItr.hasNext()){
                stringBuilder.append(", ");
                scan(paramItr.next(), stringBuilder);
            }
        }
        stringBuilder.append(")");
        if (!node.getSuperArguments().isEmpty()){
            stringBuilder.append(" : super(");
            Iterator<? extends ArgumentTree> superItr = node.getSuperArguments().iterator();
            if (superItr.hasNext()){
                scan(superItr.next(), stringBuilder);
                while (superItr.hasNext()){
                    stringBuilder.append(", ");
                    scan(superItr.next(), stringBuilder);
                }
            }
            stringBuilder.append(")");
        }

        scan(node.getBody(), stringBuilder);
        return null;
    }

    @Override
    public Void visitContainerAccess(ContainerAccessTree node, StringBuilder stringBuilder) {
        scan(node.getContainer(), stringBuilder);
        stringBuilder.append("[");
        scan(node.getKey(), stringBuilder);
        stringBuilder.append("]");
        return null;
    }

    @Override
    public Void visitContinue(ContinueTree node, StringBuilder stringBuilder) {
        stringBuilder.append("continue;");
        return null;
    }

    @Override
    public Void visitDictionary(DictionaryTree node, StringBuilder stringBuilder) {
        Iterator<? extends ExpressionTree> keyItr = node.getKeys().iterator();
        Iterator<? extends ExpressionTree> valItr = node.getValues().iterator();

        stringBuilder.append("{");

        if (keyItr.hasNext()){
            scan(keyItr.next(), stringBuilder);
            stringBuilder.append(": ");
            scan(valItr.next(), stringBuilder);

            while (keyItr.hasNext()){
                stringBuilder.append(", ");
                scan(keyItr.next(), stringBuilder);
                stringBuilder.append(": ");
                scan(valItr.next(), stringBuilder);
            }
        }

        stringBuilder.append("}");
        return null;
    }

    @Override
    public Void visitDoWhileLoop(DoWhileTree node, StringBuilder stringBuilder) {
        stringBuilder.append("do ");
        scan(node.getStatement(), stringBuilder);
        stringBuilder.append(" while ");
        scan(node.getCondition(), stringBuilder);
        stringBuilder.append(";");
        return null;
    }

    @Override
    public Void visitExpressionStatement(ExpressionStatementTree node, StringBuilder stringBuilder) {
        if (webVersion && node.getExpression() instanceof AssignTree assign
                && assign.getOperationType() == Operation.SHIFT_LR) {
            writeWebUnsignedShiftAssign(assign, stringBuilder);
            return null;
        }
        scan(node.getExpression(), stringBuilder);
        stringBuilder.append(";");
        return null;
    }

    /**
     * The web version has neither {@code >>>} nor {@code >>>=}, and the replacing function needs
     * the old value of the target. So the value and the parts of the target are stored in
     * temporaries first, which evaluates them once and in the order of an assignment:
     * {@code a[f()] >>>= n} becomes
     * <pre>{ var t1 = n; var t2 = a; var t3 = f(); t2[t3] = tscript_unsignedShiftRight(t2[t3], t1); }</pre>
     * An assignment is always a whole statement, so a block can take its place.
     */
    private void writeWebUnsignedShiftAssign(AssignTree assign, StringBuilder stringBuilder) {
        ExpressionTree target = assign.getLeftOperand();
        if (!(target instanceof ContainerAccessTree)
                && !(target instanceof MemberAccessTree member && !(member.getExpression() instanceof ThisTree))) {
            // variables and members of this and super: reading them has no side effects
            scan(assign, stringBuilder);
            stringBuilder.append(";");
            return;
        }
        // the value is evaluated first, as in every assignment
        StringBuilder declarations = new StringBuilder();
        String value = temporary(assign.getRightOperand(), declarations);
        String newTarget;
        if (target instanceof ContainerAccessTree access) {
            String container = temporary(access.getContainer(), declarations);
            String key = temporary(access.getKey(), declarations);
            newTarget = container + "[" + key + "]";
        }
        else {
            MemberAccessTree access = (MemberAccessTree) target;
            newTarget = temporary(access.getExpression(), declarations) + "." + access.getMemberName();
        }
        usesUnsignedShift = true;
        stringBuilder.append("{").append(declarations)
                .append(newTarget).append(" = ").append(WEB_UNSIGNED_SHIFT).append("(")
                .append(newTarget).append(", ").append(value).append(");}");
    }

    /** The prefix of the temporaries of the web version (like {@link #WEB_UNSIGNED_SHIFT}). */
    static final String WEB_TEMPORARY = "tscript_temporary";

    private int temporaries;

    /** Declares a new temporary holding the value of the expression and returns its name. */
    private String temporary(ExpressionTree value, StringBuilder declarations) {
        String name = WEB_TEMPORARY + (++temporaries);
        declarations.append("var ").append(name).append(" = ");
        scan(value, declarations);
        declarations.append(";");
        return name;
    }

    @Override
    public Void visitFloat(FloatTree node, StringBuilder stringBuilder) {
        stringBuilder.append(node.get());
        return null;
    }

    @Override
    public Void visitForLoop(ForLoopTree node, StringBuilder stringBuilder) {
        stringBuilder.append("for ");
        if (node.getVariable() != null){
            stringBuilder.append("var ");
            scan(node.getVariable(), stringBuilder);
            stringBuilder.append(" in ");
        }
        scan(node.getIterable(), stringBuilder);
        stringBuilder.append(" do ");
        scan(node.getStatement(), stringBuilder);

        return null;
    }

    @Override
    public Void visitFromImport(FromImportTree node, StringBuilder stringBuilder) {
        if (!webVersion) return null;

        stringBuilder.append("from ");
        Iterator<String> itr = node.getFromAccessChain().iterator();
        if (itr.hasNext()){
            stringBuilder.append(itr.next());
            while (itr.hasNext()){
                stringBuilder.append(".");
                stringBuilder.append(itr.next());
            }
        }

        stringBuilder.append(" import ");
        itr = node.getImportAccessChain().iterator();
        if (itr.hasNext()){
            stringBuilder.append(itr.next());
            while (itr.hasNext()){
                stringBuilder.append(".");
                stringBuilder.append(itr.next());
            }
        }

        stringBuilder.append(";");
        return null;
    }

    @Override
    public Void visitFunction(FunctionTree node, StringBuilder stringBuilder) {
        scan(node.getModifiers(), stringBuilder);
        stringBuilder.append("function ").append(node.getName()).append("(");
        Iterator<? extends ParameterTree> paramItr = node.getParameters().iterator();
        if (paramItr.hasNext()){
            scan(paramItr.next(), stringBuilder);
            while (paramItr.hasNext()){
                stringBuilder.append(", ");
                scan(paramItr.next(), stringBuilder);
            }
        }
        stringBuilder.append(")");
        if (node.getBody() == null) stringBuilder.append(";"); // native or abstract declaration
        else scan(node.getBody(), stringBuilder);
        return null;
    }

    @Override
    public Void visitGetType(GetTypeTree node, StringBuilder stringBuilder) {
        if (webVersion){
            stringBuilder.append("Type(");
            scan(node.getOperand(), stringBuilder);
            stringBuilder.append(")");
        }
        else {
            stringBuilder.append("typeof ");
            scan(node.getOperand(), stringBuilder);
        }
        return null;
    }

    @Override
    public Void visitIfElse(IfElseTree node, StringBuilder stringBuilder) {
        stringBuilder.append("if ");
        scan(node.getCondition(), stringBuilder);
        stringBuilder.append(" then ");
        scan(node.getThenStatement(), stringBuilder);
        if (node.getElseStatement() != null){
            stringBuilder.append(" else ");
            scan(node.getElseStatement(), stringBuilder);
        }
        return null;
    }

    @Override
    public Void visitImport(ImportTree node, StringBuilder stringBuilder) {
        if (!webVersion) return null;

        stringBuilder.append("import ");
        Iterator<String> impItr = node.getAccessChain().iterator();
        if (impItr.hasNext()){
            stringBuilder.append(impItr.next());
            while (impItr.hasNext()){
                stringBuilder.append(".");
                stringBuilder.append(impItr.next());
            }
        }

        stringBuilder.append(";");
        return null;
    }

    @Override
    public Void visitInteger(IntegerTree node, StringBuilder stringBuilder) {
        stringBuilder.append(node.get());
        return null;
    }

    @Override
    public Void visitIsTypeofTree(IsTypeofTree node, StringBuilder stringBuilder) {
        if (webVersion) {
            stringBuilder.append("Type(");
            scan(node.getChecked(), stringBuilder);
            stringBuilder.append(") == ");
            scan(node.getType(), stringBuilder);
        }
        else {
            scan(node.getChecked(), stringBuilder);
            stringBuilder.append(" typeof ");
            scan(node.getType(), stringBuilder);
        }
        return null;
    }

    @Override
    public Void visitLambda(LambdaTree node, StringBuilder stringBuilder) {
        stringBuilder.append("function ");
        if (!node.getClosures().isEmpty()){
            stringBuilder.append("[");
            Iterator<? extends ClosureTree> closures = node.getClosures().iterator();
            if (closures.hasNext()){
                scan(closures.next(), stringBuilder);
                while (closures.hasNext()){
                    stringBuilder.append(", ");
                    scan(closures.next(), stringBuilder);
                }
            }
            stringBuilder.append("]");
        }

        stringBuilder.append("(");
        Iterator<? extends ParameterTree> paramItr = node.getParameters().iterator();
        if (paramItr.hasNext()){
            scan(paramItr.next(), stringBuilder);
            while (paramItr.hasNext()){
                stringBuilder.append(", ");
                scan(paramItr.next(), stringBuilder);
            }
        }
        stringBuilder.append(")");
        scan(node.getBody(), stringBuilder);
        return null;
    }

    @Override
    public Void visitMemberAccess(MemberAccessTree node, StringBuilder stringBuilder) {
        scan(node.getExpression(), stringBuilder);
        stringBuilder.append(".");
        stringBuilder.append(node.getMemberName());
        return null;
    }

    /** Whether the members written are the members of a namespace (they are static without the modifier). */
    private boolean inNamespace;

    /** The modifiers of classes and namespaces, which are static if nested but can not be declared static. */
    private void writeVisibilityAndAbstract(ModifiersTree node, StringBuilder stringBuilder) {
        for (Modifier modifier : node.getFlags()) {
            if (modifier.isVisibility()) stringBuilder.append(modifier.name).append(": ");
        }
        if (!webVersion && node.getFlags().contains(Modifier.ABSTRACT))
            stringBuilder.append("abstract ");
    }

    @Override
    public Void visitModifiers(ModifiersTree node, StringBuilder stringBuilder) {
        for (Modifier modifier : node.getFlags()) {
            if (modifier.isVisibility()){
                stringBuilder.append(modifier.name).append(": ");
            }
        }

        if (!webVersion && node.getFlags().contains(Modifier.CONSTANT))
            stringBuilder.append("const ");

        if (!inNamespace && node.getFlags().contains(Modifier.STATIC))
            stringBuilder.append("static ");

        if (!webVersion) {
            if (node.getFlags().contains(Modifier.ABSTRACT))
                stringBuilder.append("abstract ");

            if (node.getFlags().contains(Modifier.OVERRIDDEN))
                stringBuilder.append("overridden ");

            if (node.getFlags().contains(Modifier.NATIVE))
                stringBuilder.append("native ");
        }

        return null;
    }

    @Override
    public Void visitNamespace(NamespaceTree node, StringBuilder stringBuilder) {
        writeVisibilityAndAbstract(node.getModifiers(), stringBuilder);
        stringBuilder.append("namespace ").append(node.getName()).append("{");
        boolean outerNamespace = inNamespace;
        inNamespace = true;
        scan(node.getDefinitions(), stringBuilder);
        scan(node.getStatements(), stringBuilder);
        inNamespace = outerNamespace;
        stringBuilder.append("} ");
        return null;
    }

    @Override
    public Void visitNot(NotTree node, StringBuilder stringBuilder) {
        stringBuilder.append("not ");
        scan(node.getOperand(), stringBuilder);
        return null;
    }

    @Override
    public Void visitNull(NullTree node, StringBuilder stringBuilder) {
        stringBuilder.append("null");
        return null;
    }

    @Override
    public Void visitParameter(ParameterTree node, StringBuilder stringBuilder) {
        // the visibility and static of fields (const replaces var)
        for (Modifier modifier : node.getModifiers().getFlags()) {
            if (modifier.isVisibility()) stringBuilder.append(modifier.name).append(": ");
        }
        // the members of namespaces are static without the modifier
        if (!inNamespace && node.getModifiers().getFlags().contains(Modifier.STATIC)) {
            stringBuilder.append("static ");
        }
        if (!webVersion && node.getModifiers().getFlags().contains(Modifier.CONSTANT)){
            stringBuilder.append("const ");
        }
        stringBuilder.append(node.getName());
        if (node.getDefaultValue() != null){
            stringBuilder.append("=");
            scan(node.getDefaultValue(), stringBuilder);
        }
        return null;
    }

    @Override
    public Void visitRange(RangeTree node, StringBuilder stringBuilder) {
        scan(node.getFrom(), stringBuilder);
        stringBuilder.append(":");
        scan(node.getTo(), stringBuilder);
        return null;
    }

    @Override
    public Void visitReturn(ReturnTree node, StringBuilder stringBuilder) {
        stringBuilder.append("return");
        if (node.getExpression() != null){
            stringBuilder.append(" ");
            scan(node.getExpression(), stringBuilder);
        }
        stringBuilder.append(";");
        return null;
    }

    @Override
    public Void visitRoot(RootTree node, StringBuilder stringBuilder) {
        int start = stringBuilder.length();
        usesUnsignedShift = false;
        temporaries = 0;
        scan(node.getDefinitions(), stringBuilder);
        scan(node.getStatements(), stringBuilder);
        if (usesUnsignedShift) stringBuilder.insert(start, WEB_UNSIGNED_SHIFT_FUNCTION);
        return null;
    }

    @Override
    public Void visitSign(SignTree node, StringBuilder stringBuilder) {
        stringBuilder.append("-");
        scan(node.getOperand(), stringBuilder);
        return null;
    }

    @Override
    public Void visitString(StringTree node, StringBuilder stringBuilder) {
        stringBuilder.append("\"").append(node.get()).append("\"");
        return null;
    }

    @Override
    public Void visitSuper(SuperTree node, StringBuilder stringBuilder) {
        stringBuilder.append("super.").append(node.getName());
        return null;
    }

    @Override
    public Void visitThis(ThisTree node, StringBuilder stringBuilder) {
        stringBuilder.append("this");
        return null;
    }

    @Override
    public Void visitThrow(ThrowTree node, StringBuilder stringBuilder) {
        stringBuilder.append("throw ");
        scan(node.getThrown(), stringBuilder);
        stringBuilder.append(";");
        return null;
    }

    @Override
    public Void visitTryCatch(TryCatchTree node, StringBuilder stringBuilder) {
        stringBuilder.append("try ");
        scan(node.getTryStatement(), stringBuilder);
        stringBuilder.append(" catch var ");
        scan(node.getExceptionVariable(), stringBuilder);
        stringBuilder.append(" do ");
        scan(node.getCatchStatement(), stringBuilder);
        return null;
    }

    @Override
    public Void visitUse(UseTree node, StringBuilder stringBuilder) {
        stringBuilder.append("use ");
        scan(node.getUsed(), stringBuilder);
        stringBuilder.append(";");
        return null;
    }

    @Override
    public Void visitVarDefs(VarDefsTree node, StringBuilder stringBuilder) {
        // the visibility and static of fields (const replaces var)
        for (Modifier modifier : node.getModifiers().getFlags()) {
            if (modifier.isVisibility()) stringBuilder.append(modifier.name).append(": ");
        }
        // the members of namespaces are static without the modifier
        if (!inNamespace && node.getModifiers().getFlags().contains(Modifier.STATIC)) {
            stringBuilder.append("static ");
        }
        if (!webVersion && node.getModifiers().getFlags().contains(Modifier.CONSTANT)){
            stringBuilder.append("const ");
        }
        else {
            stringBuilder.append("var ");
        }

        Iterator<? extends VarDefTree> varDefItr = node.getDefinitions().iterator();
        if (varDefItr.hasNext()){
            scan(varDefItr.next(), stringBuilder);
            while (varDefItr.hasNext()){
                stringBuilder.append(",");
                scan(varDefItr.next(), stringBuilder);
            }
        }

        stringBuilder.append(";");
        return null;
    }

    @Override
    public Void visitVarDef(VarDefTree node, StringBuilder stringBuilder) {
        stringBuilder.append(node.getName());
        if (node.getInitializer() != null){
            stringBuilder.append(" = ");
            scan(node.getInitializer(), stringBuilder);
        }
        return null;
    }

    @Override
    public Void visitVariable(VariableTree node, StringBuilder stringBuilder) {
        stringBuilder.append(node.getName());
        return null;
    }

    @Override
    public Void visitWhileDoLoop(WhileDoTree node, StringBuilder stringBuilder) {
        stringBuilder.append("while ");
        scan(node.getCondition(), stringBuilder);
        stringBuilder.append(" do ");
        scan(node.getStatement(), stringBuilder);
        return null;
    }

}
