package com.tscript.compiler.impl.generation.gen;

import com.tscript.compiler.impl.generation.compiled.CompiledFunction;
import com.tscript.compiler.impl.generation.compiled.CompiledNative;
import com.tscript.compiler.impl.generation.compiled.instruction.*;
import com.tscript.compiler.impl.utils.Symbol;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.source.tree.ArgumentTree;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class GenUtils {

    /**
     * Adds the declaration of a native function (name and parameters with their
     * default values) to the native table of the file.
     * @return the index of the declaration, the operand of {@code LOAD_NATIVE}
     */
    public static int registerNative(Context context, TCTree.TCFunctionTree node) {
        List<CompiledFunction.Parameter> parameters = new ArrayList<>();
        for (TCTree.TCParameterTree parameter : node.parameters) {
            int defaultAddr = -1;
            if (parameter.defaultValue != null)
                defaultAddr = PoolPutter.put(context, parameter.defaultValue);
            parameters.add(CompiledFunction.Parameter.of(parameter.name, defaultAddr));
        }
        List<CompiledNative> natives = context.getFile().natives;
        natives.add(new CompiledNative(node.name, parameters));
        return natives.size() - 1;
    }

    public static void genCall(Context context,
                               List<? extends TCTree.TCArgumentTree> args,
                               Runnable genCalled,
                               FunctionGenerator gen){
        genCall(context, args, genCalled, gen, false);
    }

    /**
     * Generates a call. As in the reference implementation, the called expression is evaluated
     * before the arguments; ROT then moves it above them, where CALL expects it.
     * @param calledIsConstant whether the called value can not be changed by evaluating the
     *                         arguments and loading it has no effect (a declared function, a class
     *                         or a builtin): then it is loaded after the arguments, without ROT
     */
    public static void genCall(Context context,
                               List<? extends TCTree.TCArgumentTree> args,
                               Runnable genCalled,
                               FunctionGenerator gen,
                               boolean calledIsConstant){

        boolean isMapped = isMappedCall(args);
        boolean calledFirst = !calledIsConstant && !args.isEmpty() && args.size() <= Rot.MAX_DEPTH;

        if (calledFirst) genCalled.run();

        if (isMapped) genMappedArgs(context, args, gen);
        else genInplaceArgs(args, gen);

        if (calledFirst) gen.func.getInstructions().add(new Rot(args.size()));
        else genCalled.run();

        if (isMapped) gen.func.getInstructions().add(new CallMapped(args.size()));
        else gen.func.getInstructions().add(new CallInplace(args.size()));
        gen.stackShrinks(args.size());
    }

    public static void genArgFetch(Context context,
                                                List<? extends TCTree.TCArgumentTree> args,
                                                FunctionGenerator gen) {
        boolean isMapped = isMappedCall(args);

        if (isMapped) {
            genMappedArgs(context, args, gen);
        }
        else {
            genInplaceArgs(args, gen);
        }
    }

    public static List<Instruction> genTypeLoading(Context context, TCTree.TCClassTree node, int index) {
        if (node.superName == null
                || node.superName.isEmpty()
                || node.sym.superClass == null
                || node.sym.superClass.kind == Symbol.Kind.CLASS){
            return List.of(new LoadType(index));
        }

        if (node.sym.superClass.kind != Symbol.Kind.IMPORTED)
            throw new AssertionError(
                    "super type must be either a known class or an import");

        List<Instruction> instructions = new ArrayList<>();
        // the path of the super class: the name, or the path of the use directive that imported it
        Iterator<String> itr = (node.superPath != null ? node.superPath : node.superName).iterator();
        itr.next();

        instructions.add(new LoadGlobal(node.sym.superClass.address));
        while (itr.hasNext()){
            String superName = itr.next();
            instructions.add(new LoadExternal(PoolPutter.putUtf8(context, superName)));
        }

        instructions.add(new BuildType(index));
        return instructions;
    }

    private static void genMappedArgs(Context context,
                                List<? extends TCTree.TCArgumentTree> args,
                                FunctionGenerator gen) {

        // the arguments are evaluated from left to right
        for (TCTree.TCArgumentTree arg : args) {
            gen.scan(arg.expression, null);
            if (arg.getName() != null) {
                gen.func.getInstructions().add(new ToMapArg(PoolPutter.putUtf8(context, arg.getName())));
            }
            else {
                gen.func.getInstructions().add(new ToInplaceArg());
            }
        }
    }

    private static void genInplaceArgs(List<? extends TCTree.TCArgumentTree> args,
                                       FunctionGenerator gen){
        // the arguments are evaluated from left to right
        for (TCTree.TCArgumentTree arg : args) {
            gen.scan(arg.expression, null);
        }
    }

    private static boolean isMappedCall(List<? extends TCTree.TCArgumentTree> args){
        for (ArgumentTree arg : args) {
            if (arg.getName() != null) {
                return true;
            }
        }
        return false;
    }

}
