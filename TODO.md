# TODO

## Fix the compiler crash on chained assignments

Every chained assignment crashes the compiler with an internal error:

```
var x; var y; x = y = 1;            # also: x = a[0] = 1;  a[0] = x = 1;
```

fails with `java.lang.AssertionError: stack size < 0` at `FunctionGenerator.stackShrinks`.

- Look at `FunctionGenerator.visitAssign`, `AssignGenerator` (`visitAssign`, `requireReload`,
  `dupIfRequireReload`) and how `TscriptPrecedenceCalculator.apply` nests the `AssignTree`s of a chain.
- Decide whether Tscript supports chained assignments (check the
  [reference implementation](https://github.com/TGlas/tscript) and `scripts/reference-tests/`).
  - If it does, generate them correctly, evaluating from left to right. Containers and keys of
    the targets come before the value, as `FunctionGenerator.visitAssign` already does for
    `a[k] = v`. `AssignGenerator.visitContainerAccess` currently throws a compile error for a
    container target in a chain.
  - If it does not, report a normal compile error with the location.
- Add a test under `src/test/java/runtime/`.

## Evaluate the target of a compound assignment once

Compound assignments (`+=`, `-=`, `*=`, `/=`, `//=`, `%=`, `^=`, `<<=`, `>>=`, `>>>=`) are
desugared by `TscriptPrecedenceCalculator.apply` into `lhs = lhs op rhs`, so the parts of the
target are evaluated twice:

```
var a = [10, 20];
function f(x) { print(x); return x; }
a[f(1)] += f(5);   # prints 1, 1, 5; should print 1, 5 (as in JavaScript)
```

The same happens with `f(obj).field += 1`.

- Keep a compound-assignment node (or mark the `AssignTree`) instead of duplicating the target.
- Generate the code once: container, then key, then an instruction that duplicates the top two
  stack elements (e.g. `DUP2`), `CONTAINER_READ`, the right side, the operation, and
  `CONTAINER_WRITE`. Member targets need `DUP`.
- A new opcode touches:
  - `Opcode`, `TThread`, the interpreters and the JIT `Tracer` (with `LoopAnalysis`)
  - the bytecode writers and `docs/tscript_bytecode_instructions.md`
  - a major version bump (`CompFile.getVersion`, `LoadingConstants.MIN_MAJOR_VERSION`)
- Check the IntelliJ plugin and the web transpiler for assumptions about the desugared tree.
- Add tests to `src/test/java/runtime/EvaluationOrderTest.java`, including a hot loop for the JIT.

## Other open points

- `and` and `or` do not short-circuit. This is the same in the web version.
- Private members (the same in the web version).
