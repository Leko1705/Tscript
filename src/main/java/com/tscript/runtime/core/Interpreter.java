package com.tscript.runtime.core;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.typing.Callable;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public interface Interpreter extends Environment {

    TThread getCurrentThread();

    void reportRuntimeError(TObject message);

    TObject call(Callable called, List<TObject> arguments);


    void pushNull();

    void pushInt(byte value);

    void pushBool(byte value);

    void loadConst(byte b1, byte b2);

    void loadNative(byte b1, byte b2);

    void loadVirtual(byte b1, byte b2);

    void loadBuiltin(byte b1, byte b2);

    void loadType(byte b1, byte b2);

    void buildType(byte b1, byte b2);

    void pushThis();

    void pop();

    void newLine(int line);

    void loadGlobal(byte address);

    void storeGlobal(byte address);

    void loadLocal(byte address);

    void storeLocal(byte address);

    void loadExternal(byte b1, byte b2);

    void storeExternal(byte b1, byte b2);

    void loadInternal(byte b1, byte b2);

    void storeInternal(byte b1, byte b2);

    void loadSuper(byte b1, byte b2);

    void storeSuper(byte b1, byte b2);

    void loadStatic(byte b1, byte b2);

    void storeStatic(byte b1, byte b2);

    void containerRead();

    void containerWrite();

    void dispatchInternal(byte b1, byte b2);

    void binaryOperation(Opcode opcode);

    void not();

    void negate();

    void posivate();

    void equals(boolean shouldBeEqual);

    void getType();

    void makeArray(int size);

    void makeDict(int size);

    void makeRange();

    void jumpTo(byte b1, byte b2);

    void branch(byte b1, byte b2, boolean ifTrue);

    void getIterator();

    void branchIterator(byte b1, byte b2);

    void iteratorNext();

    void enterTry(byte b1, byte b2);

    void leaveTry();

    void throwError();

    void callInplace(byte argCount);

    void callMapped(byte argCount);

    void toInplaceArgument();

    void toMappedArgument(byte b1, byte b2);

    void returnFunction();

    void callSuper(byte argCount);

    void importModule(byte b1, byte b2);

    /**
     * Checks that the use directive whose flag is the global at the given address was executed
     * (the global is not null), reports that the name (2 byte constant) can not be found otherwise.
     */
    void checkUsed(byte address, byte b1, byte b2);

    void loadName(byte b1, byte b2);

    void setOwner();

    void dup();

    /** Duplicates the top two elements: {@code [a, b] -> [a, b, a, b]} (b on top). */
    void dup2();

    /**
     * Moves the element at the given depth (0 is the top) to the top: {@code ROT 1} swaps the top
     * two elements, {@code ROT 2} turns {@code [v, c, k]} (k on top) into {@code [c, k, v]}.
     */
    void rot(byte depth);

    void extend(byte b1, byte b2, byte flags);

    /** Pushes the object 'this' refers to: the complete object, even in the code of a super class. */
    void pushObject();

    /**
     * Called when an error is reported that no frame of the thread catches, before the
     * frames are unwound (the debugger pauses here).
     */
    default void onUncaughtError(TObject error) {
    }

}
