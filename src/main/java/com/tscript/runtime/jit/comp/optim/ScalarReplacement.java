package com.tscript.runtime.jit.comp.optim;

import com.tscript.runtime.jit.comp.ir.*;
import com.tscript.runtime.jit.comp.ir.nodes.*;
import com.tscript.runtime.jit.comp.ir.types.ArrayType;
import com.tscript.runtime.jit.comp.ir.types.DictType;

import java.util.*;

/**
 * Removes arrays and dictionaries allocated in the trace that do not escape it (escape analysis
 * and scalar replacement of containers).
 * <p>
 * A container does not escape if it is only used by operations whose effect on its content is
 * known at compile time:
 * <ul>
 *     <li>arrays: reads and writes at constant indices within the bounds, {@code push(x)},
 *     {@code pop()} of a non empty array and {@code size()}</li>
 *     <li>dictionaries: reads and writes of constant keys (all of the same kind, strings or
 *     integers), {@code has(k)}, {@code remove(k)} and {@code size()}</li>
 * </ul>
 * and in frame states. Since the effects of a trace form a linear chain, the content is known at
 * every point: the operations are replaced by their results. Guards (and exits) whose state
 * refers to the container record its content ({@link VirtualObjectState}), so that it can be
 * created when compiled code is left there.
 * <p>
 * Containers that can not be removed (e.g. because they are carried into the next iteration of a
 * loop by a phi) still get their reads at constant indices replaced, if they are never changed.
 */
public class ScalarReplacement implements IROptimizer {

    @Override
    public boolean optimize(Graph graph) {
        boolean changed = false;
        for (IREffect effect : graph.effects()) {
            if (effect instanceof Anchor anchor && !anchor.getValue().isDead()
                    && (anchor.getValue() instanceof Array || anchor.getValue() instanceof Dict)) {
                changed |= new Analysis(graph, anchor).run();
            }
        }
        for (IRValue value : graph.values()) {
            if (value instanceof Array array && !array.isDead()) changed |= replaceReads(array);
        }
        if (changed) {
            graph.typeMap().flush();
            graph.rehash();
        }
        return changed;
    }


    /* ------------------------------------------------------------------ */
    /*  containers that are only read                                     */
    /* ------------------------------------------------------------------ */

    /**
     * Replaces the reads of constant indices of an array that is never written (it may still be
     * allocated, e.g. if a phi carries it into the next iteration).
     */
    private static boolean replaceReads(Array array) {
        if (escapes(array)) return false;
        boolean changed = false;
        List<IRValue> elements = array.getValues();
        for (IRNode user : new ArrayList<>(array.getUsers())) {
            if (user instanceof ContainerRead read && read.getContainer() == array
                    && read.getKey() instanceof Int key) {
                int index = key.getValue();
                if (index >= 0 && index < elements.size()) {
                    Canonicalizer.replace(read, elements.get(index));
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static boolean escapes(IRValue object) {
        for (IRNode user : object.getUsers()) {
            if (user instanceof ContainerRead read) {
                if (read.getKey() == object) return true;
            }
            else if (user instanceof Pi pi) {
                if (escapes(pi)) return true;
            }
            // a phi carries the object into the next iteration, where it is a different
            // object than the one allocated in that iteration
            else if (!(user instanceof Anchor || user instanceof IsType || user instanceof Phi
                    || user instanceof StateCarrier || user instanceof LoopHeadNode)) {
                return true;
            }
        }
        return false;
    }


    /* ------------------------------------------------------------------ */
    /*  containers that are changed                                       */
    /* ------------------------------------------------------------------ */

    private static final Set<String> ARRAY_METHODS = Set.of("push", "pop", "size");
    private static final Set<String> DICT_METHODS = Set.of("has", "remove", "size");

    private static final class Analysis {

        final Graph graph;
        final Anchor allocation;
        final IRValue container;
        final boolean isArray;

        /** the aliases of the container (the allocation and type narrowings of it) */
        final Set<IRValue> aliases = Collections.newSetFromMap(new IdentityHashMap<>());
        /** the methods of the container read in the trace */
        final Set<LoadMember> methods = new HashSet<>();
        /** nodes that are replaced by their result */
        final Map<IRValue, IRValue> replacements = new LinkedHashMap<>();
        /** effects that are removed */
        final List<IREffect> removed = new ArrayList<>();
        /** the content at the state carriers referring to the container */
        final Map<StateCarrier, List<IRValue>> snapshots = new LinkedHashMap<>();

        Analysis(Graph graph, Anchor allocation) {
            this.graph = graph;
            this.allocation = allocation;
            this.container = allocation.getValue();
            this.isArray = container instanceof Array;
            aliases.add(container);
        }

        boolean run() {
            if (!collectAliases() || !walk() || escapes()) return false;
            apply();
            return true;
        }

        /**
         * Adds the type narrowings of the container to its aliases.
         */
        boolean collectAliases() {
            Deque<IRValue> work = new ArrayDeque<>(aliases);
            while (!work.isEmpty()) {
                for (IRNode user : work.poll().getUsers()) {
                    if (user instanceof Pi pi && aliases.add(pi)) work.add(pi);
                    // a phi would carry the changed container into the next iteration
                    if (user instanceof Phi) return false;
                }
            }
            return true;
        }

        boolean isAlias(IRValue value) {
            return aliases.contains(value);
        }

        /**
         * Walks the effects after the allocation and computes the content of the container.
         * @return false if the container can not be replaced
         */
        boolean walk() {
            // arrays: the elements; dictionaries: the keys and values, interleaved
            List<IRValue> content = new ArrayList<>(container.getInputs());
            for (IRValue value : content) if (isAlias(value)) return false;
            if (!isArray && !distinctKeys(content)) return false;
            removed.add(allocation);

            for (IREffect e = allocation.next; e != null; e = e.next) {
                if (e instanceof LoopBegin) {
                    // a container allocated before a loop must not be used in the loop (the content
                    // would differ between iterations)
                    return !usedFrom(e);
                }
                if (e instanceof Anchor anchor) {
                    IRValue value = anchor.getValue();
                    if (aliases.contains(value)) {
                        // a type narrowing of the container
                        replacements.put(value, container);
                        removed.add(anchor);
                    }
                    else if (value instanceof LoadMember load && isAlias(load.getObject())) {
                        if (load.access != MemberAccess.EXTERNAL
                                || !(isArray ? ARRAY_METHODS : DICT_METHODS).contains(load.name)) return false;
                        methods.add(load);
                        removed.add(anchor);
                    }
                    else if (value instanceof Call call && methods.contains(call.getCalled())) {
                        IRValue result = invoke(((LoadMember) call.getCalled()).name, call.getArgs(), content);
                        if (result == null) return false;
                        replacements.put(call, result);
                        removed.add(anchor);
                    }
                    else if (value instanceof ContainerRead read && isAlias(read.getContainer())) {
                        IRValue result = read(read.getKey(), content);
                        if (result == null) return false;
                        replacements.put(read, result);
                        removed.add(anchor);
                    }
                }
                else if (e instanceof ContainerWrite write && isAlias(write.getContainer())) {
                    if (isAlias(write.getValue()) || !write(write.getKey(), write.getValue(), content)) return false;
                    removed.add(write);
                }
                else if (e instanceof StateCarrier carrier && refersTo(carrier)) {
                    snapshots.put(carrier, new ArrayList<>(content));
                }
            }
            if (graph.exitControl() instanceof Exit exit && refersTo(exit)) {
                snapshots.put(exit, new ArrayList<>(content));
            }
            return true;
        }

        /**
         * Applies a call of a method of the container to the content.
         * @return the result of the call, null if it is not known at compile time
         */
        IRValue invoke(String method, List<IRValue> args, List<IRValue> content) {
            for (IRValue arg : args) if (isAlias(arg)) return null;
            Graph.Builder builder = graph.builder();
            if (isArray) {
                switch (method) {
                    case "push" -> {
                        if (args.size() != 1) return null;
                        content.add(args.get(0));
                        return builder.nullValue();
                    }
                    case "pop" -> {
                        if (!args.isEmpty() || content.isEmpty()) return null;
                        return content.remove(content.size() - 1);
                    }
                    case "size" -> {
                        return args.isEmpty() ? builder.integer(content.size()) : null;
                    }
                }
                return null;
            }
            switch (method) {
                case "size" -> {
                    return args.isEmpty() ? builder.integer(content.size() / 2) : null;
                }
                case "has" -> {
                    if (args.size() != 1) return null;
                    int position = position(args.get(0), content);
                    return position == UNKNOWN ? null : builder.bool(position >= 0);
                }
                case "remove" -> {
                    if (args.size() != 1) return null;
                    int position = position(args.get(0), content);
                    if (position == UNKNOWN) return null;
                    if (position < 0) return builder.nullValue();
                    IRValue value = content.get(position + 1);
                    content.remove(position + 1);
                    content.remove(position);
                    return value;
                }
            }
            return null;
        }

        /**
         * @return the value read with the given key, null if it is not known at compile time
         */
        IRValue read(IRValue key, List<IRValue> content) {
            if (isArray) {
                int index = index(key, content);
                return index < 0 ? null : content.get(index);
            }
            int position = position(key, content);
            if (position == UNKNOWN) return null;
            return position < 0 ? graph.builder().nullValue() : content.get(position + 1);
        }

        /**
         * Writes the value with the given key into the content.
         * @return false if the write can not be done at compile time
         */
        boolean write(IRValue key, IRValue value, List<IRValue> content) {
            if (isArray) {
                int index = index(key, content);
                if (index < 0) return false;
                content.set(index, value);
                return true;
            }
            int position = position(key, content);
            if (position == UNKNOWN) return false;
            if (position >= 0) {
                // an existing key keeps its position (the content is a linked hash map)
                content.set(position + 1, value);
            }
            else {
                content.add(key);
                content.add(value);
            }
            return true;
        }

        /**
         * @return the index of an element of the array, -1 if the key is not a constant index
         * within the bounds (reading or writing it reports an error)
         */
        static int index(IRValue key, List<IRValue> content) {
            if (!(key instanceof Int i)) return -1;
            int index = i.getValue();
            return index >= 0 && index < content.size() ? index : -1;
        }

        static final int UNKNOWN = Integer.MIN_VALUE;

        /**
         * @return the position of the key in the content of the dictionary, -1 if it is not
         * contained, {@link #UNKNOWN} if this can not be decided at compile time
         */
        static int position(IRValue key, List<IRValue> content) {
            if (!isConstantKey(key)) return UNKNOWN;
            for (int i = 0; i < content.size(); i += 2) {
                IRValue other = content.get(i);
                if (!isConstantKey(other) || other.getClass() != key.getClass()) return UNKNOWN;
                if (((Literal<?>) other).getValue().equals(((Literal<?>) key).getValue())) return i;
            }
            return -1;
        }

        /**
         * Keys whose equality is known at compile time: strings and integers (an integer and a
         * string are never equal; other combinations, e.g. an integer and a real, are not decided).
         */
        static boolean isConstantKey(IRValue key) {
            return key instanceof Str || key instanceof Int;
        }

        static boolean distinctKeys(List<IRValue> content) {
            for (int i = 0; i < content.size(); i += 2) {
                if (position(content.get(i), content.subList(0, i)) != -1) return false;
            }
            return true;
        }

        boolean refersTo(StateCarrier carrier) {
            for (IRValue value : carrier.getStateValues()) {
                if (isAlias(value)) return true;
            }
            return false;
        }

        boolean usedFrom(IREffect start) {
            for (IREffect e = start; e != null; e = e.next) {
                List<IRValue> inputs = new ArrayList<>(e.getInputs());
                if (e instanceof Anchor anchor) inputs.addAll(anchor.getValue().getInputs());
                for (IRValue input : inputs) if (isAlias(input)) return true;
            }
            return false;
        }

        /**
         * Checks the users of the container, its aliases and its methods.
         */
        boolean escapes() {
            for (LoadMember method : methods) {
                for (IRNode user : method.getUsers()) {
                    if (user instanceof Anchor) continue;
                    if (user instanceof Call call && replacements.containsKey(call) && call.getCalled() == method
                            && !call.getArgs().contains(method)) continue;
                    // e.g. a frame state, where the method would have to be created as well
                    return true;
                }
            }
            for (IRValue alias : aliases) {
                for (IRNode user : alias.getUsers()) {
                    if (user instanceof Anchor || user instanceof LoopHeadNode) continue;
                    if (user instanceof Pi && aliases.contains(user)) continue;
                    if (user instanceof IsType isType && matchesType(isType)) continue;
                    if (user instanceof LoadMember load && methods.contains(load)) continue;
                    if (user instanceof ContainerRead read && replacements.containsKey(read)
                            && read.getKey() != alias) continue;
                    if (user instanceof ContainerWrite write && removed.contains(write)
                            && write.getKey() != alias && write.getValue() != alias) continue;
                    if (user instanceof StateCarrier carrier && onlyInState(carrier, alias)) continue;
                    return true;
                }
            }
            return false;
        }

        boolean matchesType(IsType isType) {
            return isArray ? isType.type instanceof ArrayType : isType.type instanceof DictType;
        }

        void apply() {
            // the states first (so that they are updated when reads are replaced)
            for (Map.Entry<StateCarrier, List<IRValue>> entry : snapshots.entrySet()) {
                List<IRValue> content = entry.getValue();
                int[] positions = new int[content.size()];
                for (int i = 0; i < positions.length; i++) positions[i] = i;
                List<IRValue> values = new ArrayList<>(content.size());
                for (IRValue value : content) values.add(resolve(value));
                entry.getKey().addVirtualObject(container, positions, values);
            }
            // state carriers refer to the allocation itself, not to type narrowings of it
            for (IRValue alias : aliases) {
                if (alias != container) {
                    alias.replaceAllUsesWith(container);
                }
            }
            for (IRValue alias : aliases) {
                for (IRNode user : new ArrayList<>(alias.getUsers())) {
                    if (user instanceof IsType isType && matchesType(isType)) {
                        Canonicalizer.replace(isType, graph.builder().bool(true));
                    }
                }
            }
            for (IREffect effect : removed) effect.remove();
            for (Map.Entry<IRValue, IRValue> entry : replacements.entrySet()) {
                IRValue replaced = entry.getKey();
                if (replaced.isDead() || aliases.contains(replaced)) continue;
                Canonicalizer.replace(replaced, resolve(entry.getValue()));
            }
            for (IRValue alias : aliases) {
                if (alias != container && !alias.isDead()) alias.kill();
            }
            for (LoadMember method : methods) {
                if (!method.isDead()) method.kill();
            }
            if (Boolean.getBoolean("tscript.jit.debug")) {
                System.err.println("[jit] removed allocation of " + (isArray ? "Array" : "Dictionary")
                        + " (created at " + snapshots.size() + " exits)");
            }
        }

        IRValue resolve(IRValue value) {
            IRValue replacement;
            while ((replacement = replacements.get(value)) != null && replacement != value) value = replacement;
            return aliases.contains(value) ? container : value;
        }
    }

    /**
     * @return true if the value is only part of the frame state of the carrier (and not e.g. the
     * value of a promoted global written back on exit)
     */
    private static boolean onlyInState(StateCarrier carrier, IRValue value) {
        if (carrier.getGlobalWriteValues().contains(value)) return false;
        if (carrier instanceof GuardBool guard && guard.getCondition() == value) return false;
        for (VirtualObjectState state : carrier.getVirtualObjects()) {
            if (carrier.getVirtualObjectValues(state).contains(value)) return false;
        }
        return carrier instanceof Guard || carrier instanceof Exit;
    }
}
