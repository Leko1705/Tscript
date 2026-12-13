package com.tscript.compiler.impl.generation.gen;

import com.tscript.compiler.impl.generation.compiled.CompiledClass;
import com.tscript.compiler.impl.generation.compiled.instruction.*;
import com.tscript.compiler.impl.generation.gen.adapter.*;
import com.tscript.compiler.impl.utils.*;
import com.tscript.compiler.impl.utils.TCTree.*;
import com.tscript.compiler.source.tree.Modifier;
import com.tscript.compiler.source.tree.Tree;

import java.util.*;
import java.util.function.BiConsumer;

public class ClassGenerator extends TCTreeScanner<Void, Void> {

    private final Context context;
    private final TCClassTree handled;
    private final CompClass clazz;

    private FunctionGenerator staticBlockGenerator;

    private FunctionGenerator constructorGenerator;
    private Visibility constructorVisibility = Visibility.PUBLIC;

    List<Runnable> constructorGens = new ArrayList<>();
    List<Runnable> preSuperCallGens = new ArrayList<>();

    /**
     * Native classes only: the instance of a native class is created by the native constructor
     * (the super call of the constructor), afterwards its non-native methods and nested classes
     * are added to it ({@code EXTEND}), then the fields.
     */
    List<Runnable> nativeMemberGens = new ArrayList<>();

    /** Native classes only: the native constructor declaration, if any. */
    private TCConstructorTree nativeConstructor;

    /** Native classes only: the native table indices of the native instance methods. */
    private final Map<String, Integer> nativeMethodIndices = new HashMap<>();

    private final boolean isNative;

    /**
     * The qualified name of the class for the names of its functions: the names of the enclosing
     * classes and namespaces, and of the enclosing function (e.g. {@code f.N.C}).
     */
    private final String qualifiedName;

    /** The qualified name of the function the class (or its outermost class) is declared in. */
    private final String prefix;

    public ClassGenerator(Context context, TCClassTree generated) {
        this(context, generated, "");
    }

    /**
     * @param prefix the qualified name of the function the class is declared in (empty if it is
     *               declared on the top level or in a class or namespace)
     */
    public ClassGenerator(Context context, TCClassTree generated, String prefix) {
        this.context = context;
        this.handled = generated;
        this.prefix = prefix;
        this.qualifiedName = Context.qualify(prefix, fullyQualifiedName(generated.sym));
        clazz = new CompClass(fullyQualifiedName(handled.sym), generated.sym.classIndex, generated.sym.isAbstract());
        isNative = generated.sym.isNative();
        clazz.isNative = isNative;
    }

    private String fullyQualifiedName(Symbol.ClassSymbol sym){
        List<String> lst = new ArrayList<>();
        while (sym != null){
            lst.add(sym.name);
            Scope.ClassScope clsScope = sym.owner.owner;
            if (clsScope == null) break;
            sym = sym.owner.owner.sym;
        }

        StringJoiner joiner = new StringJoiner(".");
        ListIterator<String> itr = lst.listIterator(lst.size());
        while (itr.hasPrevious()){
            joiner.add(itr.previous());
        }

        return joiner.toString();
    }


    public int generate(){
        clazz.constructor = new CompiledClass.Constructor(Visibility.PUBLIC, -1);
        clazz.staticIndex = -1;
        clazz.superIndex = -1;
        if (handled.sym.owner instanceof Scope.ClassScope enclosing && !enclosing.sym.isNamespace)
            clazz.enclosingIndex = enclosing.sym.classIndex;

        if (handled.superName != null
                && !handled.superName.isEmpty() && handled.sym.superClass != null
                && handled.sym.superClass instanceof Symbol.ClassSymbol superSym) {
            clazz.superIndex = superSym.classIndex;
        }

        for (TCTree member : handled.members) {
            if (isNamespaceStatement(member)) {
                // a statement of a namespace runs in its static block, in order with the initializers
                FunctionGenerator staticBlock = staticBlock(member);
                staticBlock.scan(member, null);
            }
            else member.accept(this);
        }

        return complete();
    }

    public int complete(){
        if (isNative){
            completeNativeConstructor();
        }
        else if (constructorGenerator == null){
            constructorGenerator = new FunctionGenerator(context, new EmptyConstructorFunction(handled.location, qualifiedName));

            constructorGenerator.genParams();

            for (Runnable r : preSuperCallGens)
                r.run();

            if (handled.superName != null && !handled.superName.isEmpty()){
                // CALL_SUPER leaves nothing on the stack (like the call generated for explicit constructors)
                constructorGenerator.addInstructions(List.of(new CallSuper(0)));
            }

            for (Runnable r : constructorGens)
                r.run();

            constructorGenerator.genReturn(compFunc -> {
                compFunc.getInstructions().add(new PushThis());
                compFunc.getInstructions().add(new Return());
                constructorGenerator.stackGrows();
                constructorGenerator.stackShrinks();
            });

        }
        else {
            constructorGenerator.genParams();

            for (Runnable r : preSuperCallGens)
                r.run();

            for (Runnable r : constructorGens)
                r.run();

            constructorGenerator.genBody()
                    .genReturn(compFunc -> {
                        compFunc.getInstructions().add(new PushThis());
                        compFunc.getInstructions().add(new Return());
                        constructorGenerator.stackGrows();
                        constructorGenerator.stackShrinks();
                    });

        }

        clazz.constructor = new CompiledClass.Constructor(
                constructorVisibility, constructorGenerator.complete());

        if (staticBlockGenerator != null){
            clazz.staticIndex = staticBlockGenerator.genReturn(null).complete();
        }

        for (Symbol sym : handled.sym.subScope){
            if (sym.kind == Symbol.Kind.FUNCTION){
                Symbol.FunctionSymbol funcSym = (Symbol.FunctionSymbol) sym;
                if (funcSym.isAbstract()) continue;
            }
            addMember(sym);
        }

        clazz.instanceMembers.sort(Comparator.comparingInt(m -> m.index));
        clazz.staticMembers.sort(Comparator.comparingInt(m -> m.index));

        context.getFile().classes.add(clazz);
        return clazz.getIndex();
    }


    /**
     * The constructor of a native class: its parameters, the call of the native constructor
     * (which creates the instance), the non-native members and the body.
     */
    private void completeNativeConstructor() {
        Runnable superCall;
        if (constructorGenerator == null) {
            // no constructor: the native constructor without arguments
            constructorGenerator = new FunctionGenerator(context, new EmptyConstructorFunction(handled.location, qualifiedName));
            superCall = () -> constructorGenerator.addInstructions(List.of(new CallSuper(0)));
        }
        else if (nativeConstructor != null) {
            // 'native constructor(a, b)': the parameters are passed on to the native constructor
            List<? extends TCParameterTree> params = nativeConstructor.parameters;
            superCall = () -> {
                for (TCParameterTree param : params) {
                    constructorGenerator.addInstructions(List.of(new LoadLocal(param.sym.address)));
                    constructorGenerator.stackGrows();
                }
                constructorGenerator.addInstructions(List.of(new CallSuper(params.size())));
                constructorGenerator.stackShrinks(params.size());
            };
        }
        else {
            superCall = explicitSuperCall;
        }

        constructorGenerator.genParams();
        superCall.run();
        for (Runnable r : nativeMemberGens)
            r.run();
        for (Runnable r : constructorGens)
            r.run();
        if (nativeConstructor == null)
            constructorGenerator.genBody();
        constructorGenerator.genReturn(compFunc -> {
            compFunc.getInstructions().add(new PushThis());
            compFunc.getInstructions().add(new Return());
            constructorGenerator.stackGrows();
            constructorGenerator.stackShrinks();
        });
        clazz.constructor = new CompiledClass.Constructor(constructorVisibility, constructorGenerator.complete());
    }

    private Runnable explicitSuperCall;

    @Override
    public Void visitConstructor(TCConstructorTree node, Void unused) {
        if (isNative) {
            constructorVisibility = visibility(node.modifiers.flags);
            if (node.modifiers.flags.contains(Modifier.NATIVE)) {
                nativeConstructor = node;
                constructorGenerator = new FunctionGenerator(context, new ConstructorFunction(node, qualifiedName));
            }
            else {
                constructorGenerator = new FunctionGenerator(context, new ConstructorFunction(node, qualifiedName));
                explicitSuperCall = () -> {
                    GenUtils.genArgFetch(context, node.superArgs, constructorGenerator);
                    constructorGenerator.addInstructions(List.of(new CallSuper(node.superArgs.size())));
                    constructorGenerator.stackShrinks(node.superArgs.size());
                };
            }
            return null;
        }

        TCFunctionTree transformed = new ConstructorFunction(node, qualifiedName);
        constructorGenerator = new FunctionGenerator(context, transformed);
        constructorVisibility = visibility(node.modifiers.flags);

        if (handled.superName != null && !handled.superName.isEmpty()) {
            constructorGens.add(0, () -> {
                GenUtils.genArgFetch(context, node.superArgs, constructorGenerator);
                constructorGenerator.addInstructions(List.of(new CallSuper(node.superArgs.size())));
                constructorGenerator.stackShrinks(node.superArgs.size());
            });
        }

        return null;
    }

    @Override
    public Void visitFunction(TCFunctionTree node, Void unused) {
        if (node.sym.isAbstract()) return null;

        if (isNative && !node.sym.isStatic()) {
            if (node.sym.isNative()) {
                // provided by the Java implementation, only the declaration is kept
                nativeMethodIndices.put(node.name, GenUtils.registerNative(context, node));
                return null;
            }
            TCFunctionTree method = new Method(node, qualifiedName);
            FunctionGenerator gen = new FunctionGenerator(context, method);
            int refIndex = gen.genParams().genBody().genReturn(null).complete();
            Symbol sym = node.sym;
            nativeMemberGens.add(() -> {
                constructorGenerator.addInstructions(List.of(new PushThis(), new PushThis(), new LoadVirtual(refIndex), new SetOwner()));
                constructorGenerator.stackGrows(3);
                constructorGenerator.stackShrinks();
                genExtend(sym, constructorGenerator);
            });
            return null;
        }

        BiConsumer<Instruction, Integer> instructionAdder = (instruction, growth) -> {
            if (node.sym.isStatic()) {
                staticBlock(node).addInstructions(List.of(instruction));
                staticBlock(node).stackGrows(growth);
            }
            else {
                preSuperCallGens.add(() -> {
                    constructorGenerator.addInstructions(List.of(instruction));
                    constructorGenerator.stackGrows(growth);
                });
            }
        };


        instructionAdder.accept(new PushThis(), 1);

        if (node.sym.isNative()) {
            Instruction loadInstr = new LoadNative(GenUtils.registerNative(context, node));
            instructionAdder.accept(loadInstr, 1);
        }
        else {
            TCFunctionTree method = new Method(node, qualifiedName);
            FunctionGenerator gen = new FunctionGenerator(context, method);
            int refIndex = gen.genParams().genBody().genReturn(null).complete();
            Instruction loadInstr = new LoadVirtual(refIndex);
            instructionAdder.accept(loadInstr, 1);
        }

        instructionAdder.accept(new SetOwner(), -1);

        Instruction storeInstr = new StoreInternal(node.sym.address);
        instructionAdder.accept(storeInstr, -1);

        return null;
    }

    @Override
    public Void visitClass(TCClassTree node, Void unused) {
        ClassGenerator generator = new ClassGenerator(context, node, prefix);
        int index = generator.generate();
        if (isNative && !node.sym.isStatic()) {
            nativeMemberGens.add(() -> {
                constructorGenerator.addInstructions(List.of(new PushThis()));
                constructorGenerator.addInstructions(GenUtils.genTypeLoading(context, node, index));
                constructorGenerator.stackGrows(2);
                genExtend(node.sym, constructorGenerator);
            });
        }
        else if (node.sym.isStatic()){
            FunctionGenerator staticBlock = staticBlock(node);
            staticBlock.addInstructions(GenUtils.genTypeLoading(context, node, index));
            staticBlock.addInstructions(List.of(new StoreInternal(node.sym.address)));
        }
        else {
            preSuperCallGens.add(() -> {
                constructorGenerator.addInstructions(GenUtils.genTypeLoading(context, node, index));
                constructorGenerator.addInstructions(List.of(new StoreInternal(node.sym.address)));
            });

        }
        return null;
    }

    @Override
    public Void visitNamespace(TCNamespaceTree node, Void unused) {
        return visitClass(new NamespaceClass(node), null);
    }

    @Override
    public Void visitVarDef(TCVarDefTree node, Void unused) {

        if (node.sym.isStatic()){
            FunctionGenerator staticBlock = staticBlock(node);
            genVarInit(node, staticBlock);
        }
        else if (isNative) {
            if (node.sym.isNative()) return null; // provided by the Java implementation
            constructorGens.add(() -> {
                constructorGenerator.addInstructions(List.of(new PushThis()));
                constructorGenerator.stackGrows();
                constructorGenerator.scan(node.initializer, null);
                if (node.initializer == null) {
                    constructorGenerator.addInstructions(List.of(new PushNull()));
                    constructorGenerator.stackGrows();
                }
                genExtend(node.sym, constructorGenerator);
            });
        }
        else {
            constructorGens.add(() -> genVarInit(node, constructorGenerator));
        }

        return null;
    }

    private void genVarInit(TCVarDefTree node, FunctionGenerator generator) {
        generator.scan(node.initializer, null);
        if (node.initializer == null) {
            generator.addInstructions(List.of(new PushNull()));
            generator.stackGrows();
        }
        generator.addInstructions(List.of(new StoreInternal(node.sym.address)));
        generator.stackShrinks();
    }

    /** Adds the member (object and value on the stack) to the instance of a native class. */
    private void genExtend(Symbol sym, FunctionGenerator generator) {
        generator.addInstructions(List.of(new Extend(
                PoolPutter.putUtf8(context, sym.name), visibility(sym), !sym.isConstant())));
        generator.stackShrinks(2);
    }

    private void addMember(Symbol symbol){
        CompiledClass.Member member;
        if (isNative && symbol.isNative() && !symbol.isStatic())
            member = CompiledClass.Member.ofNative(
                    symbol.address,
                    symbol.name,
                    visibility(symbol),
                    !symbol.isConstant(),
                    nativeMethodIndices.getOrDefault(symbol.name, -1));
        else
            member = CompiledClass.Member.of(
                    symbol.address,
                    symbol.name,
                    visibility(symbol),
                    !symbol.isConstant());

        if (symbol.isStatic()){
            clazz.staticMembers.add(member);
        }
        else {
            clazz.instanceMembers.add(member);
        }
    }

    private static boolean isNamespaceStatement(TCTree member) {
        return member instanceof TCStatementTree
                && !(member instanceof TCDefinitionTree)
                && !(member instanceof TCVarDefsTree);
    }

    private FunctionGenerator staticBlock(Tree tree){
        if (staticBlockGenerator == null){
            staticBlockGenerator = new FunctionGenerator(context, new StaticBlock(tree.getLocation(), qualifiedName));
        }
        return staticBlockGenerator;
    }

    private static Visibility visibility(Symbol sym){
        if (sym.isPublic()) return Visibility.PUBLIC;
        if (sym.isProtected()) return Visibility.PROTECTED;
        if (sym.isPrivate()) return Visibility.PRIVATE;
        return Visibility.PUBLIC;
    }

    private static Visibility visibility(Set<Modifier> modifiers){
        if (modifiers.contains(Modifier.PROTECTED)) return Visibility.PROTECTED;
        if (modifiers.contains(Modifier.PRIVATE)) return Visibility.PRIVATE;
        return Visibility.PUBLIC;
    }

}
