package com.tscript.runtime.jit.comp.ir;

/**
 * Describes an object whose allocation was removed (see
 * {@link com.tscript.runtime.jit.comp.optim.ObjectScalarReplacement} and
 * {@link com.tscript.runtime.jit.comp.optim.ScalarReplacement}) as it is at a
 * {@link com.tscript.runtime.jit.comp.ir.nodes.StateCarrier}: the object has to be created when
 * compiled code is left there.
 * <ul>
 *     <li>a class instance ({@link com.tscript.runtime.jit.comp.ir.nodes.NewObject}): the given
 *     members are set to the given values (the other members keep their initial values)</li>
 *     <li>an array ({@link com.tscript.runtime.jit.comp.ir.nodes.Array}): the values are its
 *     elements (the members are their indices)</li>
 *     <li>a dictionary ({@link com.tscript.runtime.jit.comp.ir.nodes.Dict}): the values are its
 *     keys and values, interleaved (the members are their positions)</li>
 * </ul>
 *
 * @param object the removed allocation
 * @param members the keys (see {@link #key(int, int)}) of the members that were written
 * @param offset the index of the input of the state carrier holding the object; the values of the
 *               members follow it
 */
public record VirtualObjectState(IRValue object, int[] members, int offset) {

    private static final int DEPTH_SHIFT = 16;

    /**
     * @return the key of the member with the given index of the super object at the given depth
     * (0 for the object itself)
     */
    public static int key(int depth, int index) {
        return (depth << DEPTH_SHIFT) | index;
    }

    public static int depthOf(int key) {
        return key >>> DEPTH_SHIFT;
    }

    public static int indexOf(int key) {
        return key & ((1 << DEPTH_SHIFT) - 1);
    }
}
