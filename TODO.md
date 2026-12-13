# TODO

## Let the JIT compile code that uses `LOAD_NAME`

`LOAD_NAME` looks a name up at runtime. The JIT does not support it: a trace that reaches a
`LOAD_NAME` is aborted (`Tracer.loadName` calls `unsupported("LOAD_NAME")`), and
`LoopAnalysis.analyzeLiveness` gives up on functions that contain one. So no loop that uses such a
name is ever compiled.

### Where the compiler emits `LOAD_NAME`

`FunctionGenerator.visitVariable` emits it for symbols of kind `UNKNOWN`. `UsageApplier.visitVariable`
creates those in two cases:

1. A `use` directive is in effect (`globalUsePerformed` / `localUsePerformed`) and the name is not
   declared. A `use` may import any name at runtime, so the compiler can not resolve it:
   ```
   use namespace math;
   for var i in 0:1000000 do total += sqrt(i);   # sqrt is LOAD_NAME: the loop is never compiled
   ```
2. A class extends an imported class (`superClassIsImported`) and uses an inherited member by its
   bare name: the members of the imported class are not known at compile time.

(Captured variables of lambdas used `LOAD_NAME` too. Now each call of a lambda copies them once
with `LOAD_INTERNAL` into local variables and then uses `LOAD_LOCAL` / `STORE_LOCAL`, which the JIT
supports. `this.x` in a lambda is a `LOAD_EXTERNAL` on the lambda, not a `LOAD_NAME`.)

### How `LOAD_NAME` resolves (`BaseInterpreter.loadName`)

In this order, the first hit wins:

1. the names of the current frame (`VirtualFrame.loadName`, added by `USE` / `USE_MEMBERS` in a function)
2. the names of the module (`loadModuleName`, added by `use` on the top level of a module)
3. the members of the owner (`this`) by name, then the members of its super objects (the first
   public or protected one, see `TNIUtils.searchMember(object, name, Visibility.PROTECTED)`)
4. the members of the module
5. the builtins

### Step 1: resolve more names statically (compiler)

Most `use` targets are known at compile time: `use namespace math;`, `use namespace N;` (a namespace
of the program), `use C;` (a class), `use a.b;` (a module). Their members are known, so the compiler
can resolve these names and emit an ordinary load (`LOAD_GLOBAL`, `LOAD_BUILTIN`, `LOAD_STATIC`,
`LOAD_EXTERNAL` on the used object, ...). Only a `use` of a runtime value (e.g. a variable holding an
object) stays dynamic. This also speeds up the interpreter.

- Change `UsageApplier.visitVariable` (and the `use` handling in the analyzers) so that a name is
  `UNKNOWN` only if one of the `use` directives in effect has a target that is not known statically.
- Keep the rule that a `use` must not import a name that is already declared.

### Step 2: speculate in the JIT, guarded by a counter

Separate *where* a name resolves (the binding) from *its current value*:

- When the tracer records a `LOAD_NAME`, it knows which step of the lookup above found the name
  (e.g. "member #3 of the owner", "the builtin `print`", "member `x` of the module"). The compiled
  trace loads directly from that place, like `LOAD_INTERNAL` / `LOAD_BUILTIN` / `LOAD_GLOBAL`, and
  still loads the value every time (a field may change).
- The binding can only change when names are added: `USE`, `USE_MEMBERS`, the top-level module names
  and `EXTEND`. Each of those increments one global counter (a `static volatile int`, or a field of
  the VM). The trace remembers the counter at recording time and checks it on entry, one integer
  comparison. On a mismatch it deoptimizes to the interpreter (see `Deoptimization`). `use` almost
  only runs at the start of a module or function, so the guard practically always holds.
- If a function containing `LOAD_NAME` is inlined, its owner may differ between calls: add a guard
  on the type of the owner as well (like the existing type guards on objects).
- Lift the restriction in `LoopAnalysis.analyzeLiveness`: a name lookup does not read local
  variables (frame names are a separate map), so it does not need to make the liveness analysis
  give up. Check this before removing the condition.

### Tests

- `src/test/java/runtime/jit/JitDifferentialTest` runs every program in `src/test/resources/jit`
  with the JIT off and on (at several thresholds): add programs with hot loops that use names
  imported by `use namespace`, by `use` of a runtime object, and inherited members of an imported
  super class.
- Add a program in which a `use` inside a loop changes the binding of a name between iterations,
  so that the guard fails and the trace deoptimizes.
- Check that the loops are actually compiled (e.g. with the counters or logs the JIT tests use).

## Scalar replacement of arrays that are changed in the trace

`ScalarReplacement` removes an array allocated in a trace only if the array is never written: its
reads at constant indices are replaced by the stored elements. An Array default of a parameter is
allocated in the trace when the call is inlined (`Tracer.defaultValue`), so a default that is only
read disappears (`function f(x, w = [2, 3]) { return x * w[0] + w[1]; }` allocates nothing). A
default that is changed is still allocated in every call:

```
function f(a = []) { a.push(1); return a.size(); }   # JBCUtils.newArray in every iteration
```

- Track the elements of a non-escaping array through `push`, `pop`, writes at constant indices and
  `size()` (all with constant positions), so that such an array can be removed too.
- Dictionaries (`builder.dict`) are not scalar replaced at all: do the same for constant keys.
- Frame states that still refer to a removed array must rebuild it on deoptimization (as
  `ObjectScalarReplacement` does for objects).
- Add programs to `src/test/resources/jit` for both, and check that the allocation is gone.
