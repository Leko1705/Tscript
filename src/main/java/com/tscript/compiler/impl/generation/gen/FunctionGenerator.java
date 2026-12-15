package com.tscript.compiler.impl.generation.gen;

import com.tscript.compiler.impl.generation.compiled.CompiledFunction;
import com.tscript.compiler.impl.generation.compiled.instruction.*;
import com.tscript.compiler.impl.generation.gen.adapter.LambdaFunction;
import com.tscript.compiler.impl.generation.gen.adapter.Method;
import com.tscript.compiler.impl.generation.gen.adapter.NamespaceClass;
import com.tscript.compiler.impl.generation.gen.adapter.TransformedWhileLoop;
import com.tscript.compiler.impl.utils.Scope;
import com.tscript.compiler.impl.utils.Symbol;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.TCTree.*;
import com.tscript.compiler.impl.utils.TCTreeScanner;
import com.tscript.compiler.source.tree.*;
import com.tscript.runtime.core.Builtins;
import com.tscript.runtime.typing.Type;

import java.util.*;
import java.util.function.Consumer;

public class FunctionGenerator extends TCTreeScanner<Void, Void> {

    private final Context context;

    CompFunc func;

    private int maxStackSize = 0;

    private int currentStackSize = maxStackSize;

    private int maxLocals = 0;

    private final Deque<List<LoopFlowAction>> cfgStack = new ArrayDeque<>();
    /** per cfgStack level: number of enclosing try blocks, and whether it is a loop (else a switch) */
    private final Deque<int[]> cfgLevels = new ArrayDeque<>();
    private int tryDepth = 0;

    private void pushCfg(List<LoopFlowAction> actions, boolean loop) {
        cfgStack.push(actions);
        cfgLevels.push(new int[]{tryDepth, loop ? 1 : 0});
    }

    private List<LoopFlowAction> popCfg() {
        cfgLevels.pop();
        return cfgStack.remove();
    }

    /** leaves the try blocks a jump out to a level with the given try depth crosses */
    private void leaveTriesDownTo(int depth) {
        for (int i = depth; i < tryDepth; i++)
            func.getInstructions().add(new LeaveTry());
    }

    private int line;

    protected final TCFunctionTree handled;

    public FunctionGenerator(Context context, TCFunctionTree generated) {
        this(context, generated, context.getNextFunctionIndex());
    }

    public FunctionGenerator(Context context, TCFunctionTree generated, int index) {
        this.context = context;
        func = new CompFunc(index, generated.name);
        this.handled = generated;
    }

    /**
     * @return the prefix for the names of the functions, lambdas and classes declared in the
     * generated function: its qualified name, the class for a constructor or static block, and
     * nothing for the code on the top level of a module
     */
    private String childPrefix() {
        String name = handled.name;
        if (name.equals("__main__")) return "";
        for (String suffix : List.of("@constructor", "@static")) {
            if (name.endsWith(suffix)) return name.substring(0, name.length() - suffix.length());
        }
        return name;
    }

    /** A local variable whose scope is not yet closed: its end is not known yet. */
    private record OpenLocal(String name, int slot, int start) {}

    /** Debug info: the variables of each scope that is currently generated (innermost first). */
    private final ArrayDeque<List<OpenLocal>> scopes = new ArrayDeque<>(List.of(new ArrayList<>()));

    private void openScope() {
        scopes.push(new ArrayList<>());
    }

    private void closeScope() {
        int end = func.getInstructions().size();
        for (OpenLocal local : scopes.pop()) {
            func.localVariables.add(new CompiledFunction.LocalVariable(local.name(), local.slot(), local.start(), end));
        }
    }

    /** Records that the local in the given slot is named {@code name} from the next instruction on. */
    private void declareLocal(String name, int slot) {
        scopes.element().add(new OpenLocal(name, slot, func.getInstructions().size()));
    }

    private int asLocalAddress(int addr){
        maxLocals = Math.max(maxLocals, addr + 1);
        return addr;
    }

    public FunctionGenerator addInstructions(List<Instruction> instructions){
        func.getInstructions().addAll(instructions);
        return this;
    }

    public FunctionGenerator genParams(){
        newLine(handled);
        List<? extends TCParameterTree> params = handled.parameters;
        stackGrows(params.size());
        stackShrinks(params.size());
        scan(params, null);
        if (handled instanceof LambdaFunction lambda) {
            // as in the reference implementation, a captured value is a local variable of each
            // call: it is copied from the lambda (its own owner) once, assignments are not kept
            for (TCClosureTree closure : lambda.closures) {
                int addr = closure.sym.address;
                func.getInstructions().add(new LoadInternal(addr));
                func.getInstructions().add(new StoreLocal(asLocalAddress(addr)));
                declareLocal(closure.name, addr);
            }
            if (!lambda.closures.isEmpty()) {
                stackGrows();
                stackShrinks();
            }
        }
        return this;
    }

    public FunctionGenerator genBody(){
        newLine(handled);
        if (handled.name.equals("__main__")) {
            for (TCStatementTree stmt : handled.body.statements){
                scan(stmt, null);
            }
        }
        else {
            scan(handled.body, null);
        }
        return this;
    }

    public FunctionGenerator genReturn(Consumer<CompFunc> gen){
        newLine(handled);
        if (gen != null){
            gen.accept(func);
            return this;
        }
        if (!isExplicitReturn()){
            func.getInstructions().add(new PushNull());
            func.getInstructions().add(new Return());
            stackGrows();
            stackShrinks();
        }
        return this;
    }

    public int complete(){
        while (!scopes.isEmpty()) closeScope();
        if (currentStackSize > 0)
            throw new AssertionError("current stack is not empty (size=" + currentStackSize + "); for function '" + handled.name + "'");
        func.stackSize = maxStackSize;
        func.locals = maxLocals;
        context.getFile().functions.add(func);
        return func.getIndex();
    }

    @Override
    public Void scan(TCTree tree, Void unused) {
        // every statement starts a line, so that debuggers can stop at it
        if (tree instanceof TCTree.TCStatementTree statement && statement.getLocation() != null) newLine(statement);
        return super.scan(tree, unused);
    }

    @Override
    public Void visitModifiers(TCModifiersTree node, Void unused) {
        return null;
    }

    @Override
    public Void visitFunction(TCFunctionTree node, Void unused) {
        if (node.getModifiers().getFlags().contains(Modifier.NATIVE)){
            func.getInstructions().add(new LoadNative(GenUtils.registerNative(context, node)));
        }
        else {
            newLine(node);
            // a function in a function is named after both, e.g. outer.inner
            String prefix = childPrefix();
            TCFunctionTree named = prefix.isEmpty() ? node : new Method(node, prefix);
            FunctionGenerator generator = new FunctionGenerator(context, named);
            int index = generator.genParams().genBody().genReturn(null).complete();
            func.getInstructions().add(new LoadVirtual(index));
        }
        stackGrows();

        int addr = node.sym.address;
        func.getInstructions().add(new StoreLocal(asLocalAddress(addr)));
        declareLocal(node.name, addr);
        stackShrinks();

        return null;
    }

    @Override
    public Void visitParameter(TCParameterTree node, Void unused) {
        int addr = node.sym.address;
        func.getInstructions().add(new StoreLocal(asLocalAddress(addr)));
        declareLocal(node.getName(), addr);
        int defaultAddr = -1;
        if (node.getDefaultValue() != null) defaultAddr = PoolPutter.put(context, node.getDefaultValue());
        func.parameters.add(CompiledFunction.Parameter.of(node.getName(), defaultAddr));
        return null;
    }

    @Override
    public Void visitClass(TCClassTree node, Void unused) {
        ClassGenerator generator = new ClassGenerator(context, node, childPrefix());
        int index = generator.generate();
        func.getInstructions().addAll(GenUtils.genTypeLoading(context, node, index));
        func.getInstructions().add(new StoreLocal(asLocalAddress(node.sym.address)));
        declareLocal(node.sym.name, node.sym.address);
        stackGrows();
        stackShrinks();
        return null;
    }

    @Override
    public Void visitNamespace(TCNamespaceTree node, Void unused) {
        return visitClass(new NamespaceClass(node), null);
    }

    @Override
    public Void visitInteger(TCIntegerTree node, Void unused) {
        int value = node.get();
        if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) {
            func.getInstructions().add(new PushInt(value));
        }
        else {
            func.getInstructions().add(new LoadConst(PoolPutter.put(context, node)));
        }
        stackGrows();
        return null;
    }

    @Override
    public Void visitFloat(TCFloatTree node, Void unused) {
        func.getInstructions().add(new LoadConst(PoolPutter.put(context, node)));
        stackGrows();
        return null;
    }

    @Override
    public Void visitNull(TCNullTree node, Void unused) {
        func.getInstructions().add(new PushNull());
        stackGrows();
        return null;
    }

    @Override
    public Void visitString(TCStringTree node, Void unused) {
        func.getInstructions().add(new LoadConst(PoolPutter.put(context, node)));
        stackGrows();
        return null;
    }

    @Override
    public Void visitBoolean(TCBooleanTree node, Void unused) {
        func.getInstructions().add(new PushBool(node.get()));
        stackGrows();
        return null;
    }

    @Override
    public Void visitRange(TCRangeTree node, Void unused) {
        scan(node.from, null);
        scan(node.to, null);
        newLine(node);
        func.getInstructions().add(new MakeRange());
        stackShrinks();
        return null;
    }

    @Override
    public Void visitThis(TCThisTree node, Void unused) {
        // 'this' is the complete object, also in the code of a super class
        func.getInstructions().add(node.ownPart ? new PushThis() : new PushObject());
        stackGrows();
        return null;
    }

    @Override
    public Void visitBinaryOperation(TCBinaryOperationTree node, Void unused) {
        scan(node.left, null);
        scan(node.right, null);
        newLine(node);
        operate(node.getOperationType());
        return null;
    }

    /** Combines the top two elements of the stack (left below right) by the operation. */
    private void operate(Operation operation) {
        switch (operation) {
            case EQUALS -> func.getInstructions().add(new Equals());
            case NOT_EQUALS -> func.getInstructions().add(new NotEquals());
            default -> func.getInstructions().add(new BinaryOperation(operation));
        }
        stackShrinks();
    }


    @Override
    public Void visitIsTypeof(TCIsTypeofTree node, Void unused) {
        scan(node.checked, null);
        func.getInstructions().add(new GetType());
        scan(node.type, null);

        if (!(node.type instanceof TCVariableTree v
                && (v.sym.kind == Symbol.Kind.CLASS || isBuiltinType(v)))){

            /*
            It is unclear if the given type is actually a type.
            So we generate assertion bytecode if the given type is actually a Type.
             */

            func.getInstructions().add(new Dup());
            func.getInstructions().add(new GetType());
            func.getInstructions().add(new LoadBuiltin(Builtins.indexOf("Type")));
            func.getInstructions().add(new Equals());
            func.getInstructions().add(new BranchIfTrue(func.getInstructions().size() + 3));
            func.getInstructions().add(
                    new LoadConst(PoolPutter.put(context,
                            new TCStringTree(node.getLocation(), "can not check type because the checked type is not a Type<Type>"))));
            func.getInstructions().add(new Throw());
            stackGrows(2);
            stackShrinks(2);
        }

        func.getInstructions().add(new Equals());
        stackShrinks();

        return null;
    }


    private boolean isBuiltinType(TCVariableTree v){
        if (v.sym.kind != Symbol.Kind.BUILTIN) return false;
        int index = Builtins.indexOf(v.name);
        return index >= 0 && Builtins.load(index) instanceof Type;
    }

    @Override
    public Void visitNot(TCNotTree node, Void unused) {
        scan(node.operand, null);
        newLine(node);
        func.getInstructions().add(new Not());
        return null;
    }

    @Override
    public Void visitSign(TCSignTree node, Void unused) {
        scan(node.operand, null);
        newLine(node);
        if (node.isNegation()){
            func.getInstructions().add(new Neg());
        }
        else {
            func.getInstructions().add(new Pos());
        }
        return null;
    }

    @Override
    public Void visitReturn(TCReturnTree node, Void unused) {
        scan(node.returned, null);
        func.getInstructions().add(new Return());
        stackShrinks();
        return null;
    }

    @Override
    public Void visitArray(TCArrayTree node, Void unused) {
        // the items are evaluated from left to right
        for (TCExpressionTree item : node.content) {
            item.accept(this, null);
        }
        if (node.getContents().size() > 0xFFFF)
            throw new com.tscript.compiler.source.utils.CompileException("too many items in array literal (at most 65535)", node.getLocation(), com.tscript.compiler.impl.utils.Phase.GENERATION);
        func.getInstructions().add(new MakeArray(node.getContents().size()));
        stackGrows();
        stackShrinks(node.getContents().size());
        return null;
    }

    @Override
    public Void visitDictionary(TCDictionaryTree node, Void unused) {
        // the entries are evaluated from left to right, each key before its value
        for (int i = 0; i < node.keys.size(); i++) {
            node.keys.get(i).accept(this, null);
            node.values.get(i).accept(this, null);
        }

        if (node.getKeys().size() > 0xFFFF)
            throw new com.tscript.compiler.source.utils.CompileException("too many entries in dictionary literal (at most 65535)", node.getLocation(), com.tscript.compiler.impl.utils.Phase.GENERATION);
        func.getInstructions().add(new MakeDict(node.getKeys().size()));
        stackShrinks(node.getKeys().size() * 2 - 1);

        return null;
    }

    @Override
    public Void visitLambda(TCLambdaTree node, Void unused) {

        // e.g. outer.anonymous:12 (the line of the lambda)
        LambdaFunction bridge = new LambdaFunction(node, context.lambdaName(childPrefix(), node.getLocation().line()));
        FunctionGenerator generator = new FunctionGenerator(context, bridge);
        generator.genParams().genBody().genReturn(null).complete();

        int index = generator.func.getIndex();

        stackGrows(2);
        func.getInstructions().add(new LoadVirtual(index));
        func.getInstructions().add(new Dup());

        stackShrinks();
        func.getInstructions().add(new SetOwner());

        for (TCClosureTree closure : node.closures) {
            func.getInstructions().add(new Dup());
            stackGrows();
            scan(closure, null);
            func.getInstructions().add(new Extend(PoolPutter.putUtf8(context, closure.name)));
            stackShrinks(2);
        }

        return null;
    }

    @Override
    public Void visitClosure(TCClosureTree node, Void unused) {
        return scan(node.initializer, null);
    }

    @Override
    public Void visitGetType(TCGetTypeTree node, Void unused) {
        scan(node.operand, null);
        func.getInstructions().add(new GetType());
        return null;
    }

    @Override
    public Void visitCall(TCCallTree node, Void unused) {

        GenUtils.genCall(context, node.arguments, () -> {
            node.called.accept(this, null);
            newLine(node);
        }, this, isConstantCallee(node.called));

        return null;
    }

    /** Whether the called expression is a name that always means the same function or class. */
    private static boolean isConstantCallee(TCExpressionTree called) {
        if (!(called instanceof TCVariableTree variable) || variable.sym == null) return false;
        return switch (variable.sym.kind) {
            case FUNCTION, CLASS, BUILTIN -> true;
            default -> false;
        };
    }

    @Override
    public Void visitArgument(TCArgumentTree node, Void unused) {
        throw new AssertionError("should be covered by visitCall");
    }

    @Override
    public Void visitBlock(TCBlockTree node, Void unused) {
        openScope();
        for (TCStatementTree stmt : node.statements) {
            scan(stmt, null);
            if (stmt instanceof ReturnTree) break;
            if (stmt instanceof ContinueTree) break;
            if (stmt instanceof BreakTree) break;
            if (stmt instanceof ThrowTree) break;
        }
        closeScope();
        return null;
    }

    @Override
    public Void visitContainerAccess(TCContainerAccessTree node, Void unused) {
        // the container is evaluated before the key
        scan(node.container, null);
        scan(node.key, null);
        newLine(node);
        func.getInstructions().add(new ContainerRead());
        stackShrinks(1);
        return null;
    }

    @Override
    public Void visitMemberAccess(TCMemberAccessTree node, Void unused) {

        if (node.expression instanceof ThisTree && node.sym != null){
            stackGrows();
            newLine(node);
            String name = node.getMemberName();
            if (node.sym instanceof Symbol.FunctionSymbol funcSym && !funcSym.isStatic()
                    && (funcSym.isAbstract() || !funcSym.isPrivate())) {
                // this.m: the method of the most derived class (an override in a subclass), as in
                // the reference implementation; a bare m() calls the method of this class
                func.getInstructions().add(new DispatchInternal(PoolPutter.putUtf8(context, name)));
            }
            else if (node.sym.isStatic()) {
                func.getInstructions().add(new LoadStatic(PoolPutter.putUtf8(context, name)));
            }
            else if (node.sym.inSuperClass) {
                func.getInstructions().add(new LoadSuper(PoolPutter.putUtf8(context, name)));
            }
            else {
                func.getInstructions().add(new LoadInternal(node.sym.address));
            }
            return null;
        }

        scan(node.expression, null);
        newLine(node);
        func.getInstructions().add(new LoadExternal(PoolPutter.putUtf8(context, node.getMemberName())));
        return null;
    }

    @Override
    public Void visitExpressionStatement(TCExpressionStatementTree node, Void unused) {
        scan(node.expression, null);
        if (!(node.expression instanceof NoPopOnStandaloneTree)) {
            func.getInstructions().add(new Pop());
            stackShrinks();
        }
        return null;
    }

    /**
     * A use directive is resolved by the compiler: only a directive on the top level of a module or
     * in a namespace that is checked somewhere sets its flag (once per directive statement), the
     * names it imports are available from then on.
     */
    @Override
    public Void visitUse(TCUseTree node, Void unused) {
        if (node.group == node && node.flagAddress != Symbol.NO_ADDRESS) {
            newLine(node);
            func.getInstructions().add(new PushBool(true));
            stackGrows();
            func.getInstructions().add(new StoreGlobal(node.flagAddress));
            stackShrinks();
        }
        return null;
    }

    /**
     * For a name imported by a use directive on the top level or in a namespace that may not have
     * been executed yet: checks that it was executed.
     */
    void genUseCheck(TCVariableTree node) {
        if (node.useCheck == null) return;
        newLine(node);
        func.getInstructions().add(new CheckUsed(node.useCheck.flagAddress, PoolPutter.putUtf8(context, node.name)));
    }

    @Override
    public Void visitThrow(TCThrowTree node, Void unused) {
        scan(node.thrown, null);
        newLine(node);
        func.getInstructions().add(new Throw());
        stackShrinks();
        return null;
    }

    @Override
    public Void visitIfElse(TCIfElseTree node, Void unused) {
        scan(node.condition, null);

        BranchIfFalse branchIf = new BranchIfFalse(0);
        func.getInstructions().add(branchIf);

        stackShrinks();

        scan(node.thenStatement, null);
        forgetLine();

        if (node.getElseStatement() == null) {
            branchIf.address = func.getInstructions().size();
        } else {
            Goto goto_ = new Goto(0);
            func.getInstructions().add(goto_);
            int ifEndIndex = func.getInstructions().size();

            scan(node.elseStatement, null);
            forgetLine();
            int elseEndIndex = func.getInstructions().size();

            branchIf.address = ifEndIndex;
            goto_.address = elseEndIndex;
        }

        return null;
    }

    @Override
    public Void visitSwitch(TCSwitchTree node, Void unused) {

        scan(node.expression, null);

        if (node.cases.isEmpty()) {
            // nothing to compare: the value is only evaluated for its side effects
            func.getInstructions().add(new Pop());
            stackShrinks();
            pushCfg(new ArrayList<>(), false);
            scan(node.defaultCase, null);
            List<LoopFlowAction> defaultActions = popCfg();
            forgetLine();
            bindDefaultActions(defaultActions);
            return null;
        }

        pushCfg(new ArrayList<>(), false);

        for (TCCaseTree caseTree : node.cases) {
            func.getInstructions().add(new Dup());
            stackGrows();

            scan(caseTree.expression, null);
            func.getInstructions().add(new Equals());
            stackShrinks();

            BranchIfFalse branch = new BranchIfFalse(0);
            func.getInstructions().add(branch);
            stackShrinks();

            scan(caseTree.statement, null);
            forgetLine();
            branch.address = func.getInstructions().size();
        }

        // break and continue inside a case still have the switch value on the stack
        List<LoopFlowAction> caseActions = popCfg();

        func.getInstructions().add(new Pop());
        stackShrinks();

        pushCfg(new ArrayList<>(), false);
        scan(node.defaultCase, null);
        List<LoopFlowAction> defaultActions = popCfg();
        forgetLine();

        if (!caseActions.isEmpty()) {
            Goto skipPads = new Goto(0);
            func.getInstructions().add(skipPads);

            boolean hasBreak = caseActions.stream().anyMatch(LoopFlowAction::isBreak);
            boolean hasContinue = caseActions.stream().anyMatch(a -> !a.isBreak());

            int breakPad = func.getInstructions().size();
            if (hasBreak) {
                func.getInstructions().add(new Pop());
                defaultActions.add(new LoopFlowAction.BreakAction(skipPads));
                skipPads = new Goto(0);
                func.getInstructions().add(skipPads);
            }
            int continuePad = func.getInstructions().size();
            if (hasContinue) {
                func.getInstructions().add(new Pop());
                Goto toLoop = new Goto(0);
                func.getInstructions().add(toLoop);
                defaultActions.add(new LoopFlowAction.ContinueAction(toLoop));
            }
            for (LoopFlowAction action : caseActions) {
                action.getInstruction().address = action.isBreak() ? breakPad : continuePad;
            }
            skipPads.address = func.getInstructions().size();
        }

        bindDefaultActions(defaultActions);
        return null;
    }

    /**
     * Binds the jumps out of a switch's default case, where the switch value is no longer on
     * the stack: break goes to the end of the switch, continue to the enclosing loop.
     */
    private void bindDefaultActions(List<LoopFlowAction> defaultActions) {
        for (LoopFlowAction action : defaultActions) {
            if (action.isBreak()){
                action.getInstruction().address = func.getInstructions().size();
            }
            else if (!cfgStack.isEmpty()) {
                cfgStack.element().add(action);
            }
        }
    }

    @Override
    public Void visitCase(TCCaseTree node, Void unused) {
        throw new AssertionError("should be covered by visitCase");
    }

    @Override
    public Void visitBreak(TCBreakTree node, Void unused) {
        if (!cfgLevels.isEmpty()) leaveTriesDownTo(cfgLevels.element()[0]);
        AddressedInstruction instruction = new Goto(0);
        func.getInstructions().add(instruction);
        cfgStack.element().add(new LoopFlowAction.BreakAction(instruction));
        return null;
    }

    @Override
    public Void visitContinue(TCContinueTree node, Void unused) {
        for (int[] level : cfgLevels) {
            if (level[1] == 1) { leaveTriesDownTo(level[0]); break; }
        }
        AddressedInstruction instruction = new Goto(0);
        func.getInstructions().add(instruction);
        cfgStack.element().add(new LoopFlowAction.ContinueAction(instruction));
        return null;
    }

    @Override
    public Void visitDoWhileLoop(TCDoWhileTree node, Void unused) {
        int headerAddress = func.getInstructions().size();
        forgetLine();

        pushCfg(new LinkedList<>(), true);

        scan(node.statement, null);

        List<LoopFlowAction> loopCFActions = popCfg();

        int conditionStartAddress = func.getInstructions().size();
        forgetLine(); // reached by continue as well
        newLine(node.condition);
        scan(node.condition, null);
        func.getInstructions().add(new BranchIfTrue(headerAddress));
        stackShrinks();

        for (LoopFlowAction loopCFAction : loopCFActions) {
            AddressedInstruction instruction = loopCFAction.getInstruction();
            if (loopCFAction.isBreak()){
                instruction.address = func.getInstructions().size();
            }
            else {
                instruction.address = conditionStartAddress;
            }
        }
        forgetLine();

        return null;
    }

    @Override
    public Void visitWhileDoLoop(TCWhileDoTree node, Void unused) {
        return scan(new TransformedWhileLoop(node), null);
    }

    @Override
    public Void visitForLoop(TCForLoopTree node, Void unused) {
        newLine(node);

        scan(node.iterable, null);
        func.getInstructions().add(new GetItr());
        // get itr from top of stack -> no growth or shrink

        int jumpBackAddr = func.getInstructions().size();
        forgetLine();
        AddressedInstruction branchItr = new BranchItr(0);
        func.getInstructions().add(branchItr);

        openScope();
        if (node.getVariable() != null) {

            func.getInstructions().add(new ItrNext());
            stackGrows();
            TCVarDefTree variable = (TCVarDefTree) node.getVariable();
            int addr = variable.sym.address;
            func.getInstructions().add(new StoreLocal(asLocalAddress(addr)));
            if (variable.sym.owner.kind != Scope.Kind.GLOBAL) declareLocal(variable.sym.name, addr);
            stackShrinks();
        }
        else {
            func.getInstructions().add(new ItrNext());
            stackGrows();
            func.getInstructions().add(new Pop());
            stackShrinks();
        }

        pushCfg(new LinkedList<>(), true);
        scan(node.statement, null);
        List<LoopFlowAction> loopCFActions = popCfg();
        closeScope();

        func.getInstructions().add(new Goto(jumpBackAddr));

        // BRANCH_ITR pops the exhausted iterator itself; a break leaves it on the stack
        int breakAddr = func.getInstructions().size();
        if (loopCFActions.stream().anyMatch(LoopFlowAction::isBreak)) {
            func.getInstructions().add(new Pop());
        }
        branchItr.address = func.getInstructions().size();
        forgetLine();

        stackShrinks(); // pop the iterator implicitly

        for (LoopFlowAction loopCFAction : loopCFActions) {
            AddressedInstruction instruction = loopCFAction.getInstruction();
            if (loopCFAction.isBreak()){
                instruction.address = breakAddr;
            }
            else {
                instruction.address = jumpBackAddr;
            }
        }

        return null;
    }

    @Override
    public Void visitTryCatch(TCTryCatchTree node, Void unused) {
        AddressedInstruction enterTry =  new EnterTry(0);
        func.getInstructions().add(enterTry);

        tryDepth++;
        scan(node.tryStatement, null);
        tryDepth--;
        int tryEndIndex = func.getInstructions().size()+1;
        enterTry.address = tryEndIndex+1;
        func.getInstructions().add(new LeaveTry());
        AddressedInstruction goto_ = new Goto(0);
        func.getInstructions().add(goto_);

        int exVarAddr = node.exceptionVar.sym.address;

        stackGrows();
        func.getInstructions().add(new StoreLocal(asLocalAddress(exVarAddr)));
        stackShrinks();

        forgetLine();
        openScope();
        declareLocal(node.exceptionVar.sym.name, exVarAddr);
        scan(node.catchStatement, null);
        closeScope();
        goto_.address = func.getInstructions().size();
        forgetLine();

        return null;
    }


    @Override
    public Void visitVarDefs(TCVarDefsTree node, Void unused) {
        return super.visitVarDefs(node, unused);
    }

    @Override
    public Void visitVarDef(TCVarDefTree node, Void unused) {
        scan(node.initializer, null);
        if (node.initializer == null){
            visitNull(null, null);
        }
        int addr = node.sym.address;
        if (node.sym.owner.kind == Scope.Kind.GLOBAL){
            func.getInstructions().add(new StoreGlobal(addr));
        }
        else {
            func.getInstructions().add(new StoreLocal(asLocalAddress(addr)));
            declareLocal(node.sym.name, addr);
        }
        stackShrinks();
        return null;
    }

    @Override
    public Void visitVariable(TCVariableTree node, Void unused) {
        if (node.alias != null) {
            // a name imported by a use directive: loaded like its path
            genUseCheck(node);
            scan(node.alias, null);
            return null;
        }

        stackGrows();

        int addr = node.sym.address;

        if (node.sym.kind == Symbol.Kind.BUILTIN){
            func.getInstructions().add(new LoadBuiltin(addr));
            return null;
        }

        if (node.sym.kind == Symbol.Kind.CLOSURE){
            // copied into the local variable of the same address when the lambda is called
            func.getInstructions().add(new LoadLocal(addr));
            return null;
        }

        if (node.sym.kind == Symbol.Kind.UNKNOWN){
            func.getInstructions().add(new LoadName(PoolPutter.putUtf8(context, node.name)));
            return null;
        }

        if (node.sym.owner == null
                || node.sym.owner.kind == Scope.Kind.GLOBAL
                || node.sym.kind == Symbol.Kind.IMPORTED){
            func.getInstructions().add(new LoadGlobal(addr));
            return null;
        }

        if (node.sym.owner.kind == Scope.Kind.CLASS){

            if (node.sym.kind == Symbol.Kind.FUNCTION){
                Symbol.FunctionSymbol funcSym = (Symbol.FunctionSymbol) node.sym;
                if (funcSym.isAbstract()){
                    func.getInstructions().add(new DispatchInternal(PoolPutter.putUtf8(context, node.name)));
                    return null;
                }
            }

            Scope.ClassScope clsScope = (Scope.ClassScope) node.sym.owner;
            if (node.inEnclosingClass) {
                // found by the runtime in the enclosing classes of the current class
                func.getInstructions().add(new LoadStatic(PoolPutter.putUtf8(context, node.name)));
                return null;
            }
            if (!clsScope.sym.isNamespace) {
                if (node.sym.isStatic()) {
                    if(handled.modifiers.flags.contains(Modifier.STATIC)){
                        func.getInstructions().add(new LoadInternal(node.sym.address));
                    }
                    else {
                        func.getInstructions().add(new LoadStatic(PoolPutter.putUtf8(context, node.name)));
                    }
                    return null;
                }

                if (node.sym.inSuperClass){
                    func.getInstructions().add(new LoadSuper(PoolPutter.putUtf8(context, node.name)));
                }
                else {
                    func.getInstructions().add(new LoadInternal(node.sym.address));
                }
            }
            else {
                func.getInstructions().add(new LoadType(clsScope.sym.classIndex));
                func.getInstructions().add(new LoadExternal(PoolPutter.putUtf8(context, node.name)));
            }
            return null;

        }

        if (node.sym.kind == Symbol.Kind.CLASS) {
            assert node.sym instanceof Symbol.ClassSymbol;
            Symbol.ClassSymbol classSym = (Symbol.ClassSymbol) node.sym;
            func.getInstructions().add(new LoadType(classSym.classIndex));
            return null;
        }

        func.getInstructions().add(new LoadLocal(addr));
        return null;
    }

    @Override
    public Void visitSuper(TCSuperTree node, Void unused) {
        func.getInstructions().add(new LoadSuper(PoolPutter.putUtf8(context, node.name)));
        stackGrows();
        return null;
    }

    @Override
    public Void visitRoot(TCRootTree node, Void unused) {
        throw new IllegalStateException("root can not exist inside of a function");
    }

    @Override
    public Void visitConstructor(TCConstructorTree node, Void unused) {
        throw new IllegalStateException("constructor can not exist inside of a function");
    }

    @Override
    public Void visitAssign(TCAssignTree node, Void unused) {
        // as in the reference implementation, the value is evaluated before the parts of the
        // target (the container and the key, or the object of a member), which are evaluated once
        scan(node.right, null);

        if (node.left instanceof TCContainerAccessTree access) {
            scan(access.container, null);
            scan(access.key, null);
            newLine(access);
            if (node.operation != null) {
                // [value, container, key] -> [container, key, container[key] op value]
                func.getInstructions().add(new Dup2());
                stackGrows(2);
                func.getInstructions().add(new ContainerRead());
                stackShrinks();
                func.getInstructions().add(new Rot(3));
                newLine(node);
                operate(node.operation);
            }
            else {
                // [value, container, key] -> [container, key, value]
                func.getInstructions().add(new Rot(2));
            }
            newLine(access);
            func.getInstructions().add(new ContainerWrite());
            stackShrinks(3);
            return null;
        }

        if (node.operation != null && node.left instanceof TCMemberAccessTree access
                && !(access.expression instanceof ThisTree && access.sym != null)) {
            // [value, object] -> [object.member op value, object]
            int name = PoolPutter.putUtf8(context, access.getMemberName());
            scan(access.expression, null);
            func.getInstructions().add(new Dup());
            stackGrows();
            newLine(access);
            func.getInstructions().add(new LoadExternal(name));
            func.getInstructions().add(new Rot(2));
            newLine(node);
            operate(node.operation);
            func.getInstructions().add(new Rot(1));
            newLine(access);
            func.getInstructions().add(new StoreExternal(name));
            stackShrinks(2);
            return null;
        }

        if (node.operation != null) {
            // variables, members of this and super: loading them has no side effects
            // [value] -> [target op value]
            scan(node.left, null);
            func.getInstructions().add(new Rot(1));
            newLine(node);
            operate(node.operation);
        }
        node.left.accept(new AssignGenerator(this, context, func), null);
        return null;
    }

    /**
     * Records the line (and the file, for code of included files) of the tree in the frame,
     * if it differs from the one recorded last on this path (see {@link #forgetLine()}).
     */
    void newLine(Tree tree){
        com.tscript.compiler.source.utils.Location location = tree.getLocation();
        if (location.line() <= 0) return; // generated code without a source line
        int newLine = context.getFile().encodeLine(location.line(), location.file());
        if (newLine != line){
            line = newLine;
            func.getInstructions().add(new NewLine(line));
        }
    }

    /**
     * Called where control flow joins or jumps back (loop heads, after branches): the line
     * recorded at runtime depends on the path taken, so the next line is recorded again.
     */
    private void forgetLine() {
        line = -1;
    }

    public void stackGrows(){
        stackGrows(1);
    }

    protected void stackGrows(int size){
        currentStackSize = currentStackSize + size;
        if(currentStackSize > maxStackSize){
            maxStackSize = currentStackSize;
        }
    }

    protected void stackShrinks(){
        stackShrinks(1);
    }

    protected void stackShrinks(int size){
        currentStackSize -= size;
        if (currentStackSize < 0)
            throw new AssertionError("stack size < 0");
    }


    private boolean isExplicitReturn(){
        if (func.getInstructions().isEmpty()) return false;
        return func.getInstructions().get(func.getInstructions().size()-1) instanceof Return;
    }


    private interface BreakHandler {

        void handle();

    }

}
