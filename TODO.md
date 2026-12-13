# TODO

## Resolve `use` directives statically (compiler)

### Current state

`use` is compiled like a statement: `USE name` / `USE_MEMBERS` copy values into name tables at
runtime (`frame.names` for functions, `moduleNames` for the top level of a module, see
`BaseInterpreter.storeMember`). While a `use` is in effect, `UsageApplier.visitVariable` turns every
name that is not declared into an `UNKNOWN` symbol, and `FunctionGenerator.visitVariable` emits
`LOAD_NAME` for it. At runtime `BaseInterpreter.lookupName` searches the names of the frame, the
names of the module, the members of the owner and its super objects, the members of the module and
the builtins. The JIT speculates on the result (`Tracer.recordLoadName`, guarded by
`NameBindingsHold` and the global counter `nameBindingsVersion`).

This differs from the reference implementation (github.com/TGlas/tscript), where `use` is a
directive that is resolved entirely at compile time (`src/lang/parser/parse_use.ts`): it adds
aliases of declarations to the names of its scope, generates no code and has no effect at runtime.
Differences observed by running both implementations:

| Case | Reference | Here |
|---|---|---|
| Lambda or nested function in a function with `use namespace math` uses `cos` | works | runtime error "can not find 'cos'" |
| `{ use A.x; } { use B.x; }` in one function | works (separate scopes) | runtime error "name 'x' already exists" |
| A name imported in a block, used after the block | compile error | visible (`frame.names` is per frame) |
| Typo or name used before its `use` | compile error | runtime error, only if executed |
| `var n = 5; use n as m; n = 6; print(m);` | `6` (alias) | `5` (copy) |
| `use namespace N;` on the top level, `N` declares `print`, or a global of the same name exists | compile error "conflicts with previous declaration" | builtin silently shadowed / global wins |
| Two `use namespace` importing different `x` into one scope | compile error, even if `x` is unused | runtime error when the second `use` executes |
| `use namespace C` on a class | compile error "is not a namespace" | works and also imports the **private** static members |
| `use namespace` on a function or a dictionary | compile error | accepted silently, imports nothing usable |

The reference documentation defines a directive as "an instruction to the TScript language that is
not directly related to the program flow itself. It is neither a declaration nor a statement." Its
purpose: "imports names declared in a namespace directly into the current scope".

### Design

A `use` is a declaration of aliases in its lexical scope. The compiler decides statically which
declaration (or member path) every name refers to; only the point in time at which a top-level
`use` takes effect is checked at runtime (a deliberate deviation from the reference, where the
directive has no runtime effect at all).

#### Rules

1. **Scope.** A `use` belongs to the scope it is written in: block, function, lambda, constructor,
   namespace body or the top level of the module. Its names are visible in that scope and in the
   scopes nested in it. The usual lookup applies: the innermost scope wins.
2. **Alias semantics.** An imported name `y` stands for its target path `a.b.c`: every read and
   every write of `y` compiles exactly like the expression `a.b.c` at that place. Thus
   `use n as m; n = 6; print(m);` prints `6`, and `m = 7;` assigns `n`.
3. **Availability.**
   - In functions, lambdas, constructors and blocks, a name is available after its `use` in the
     source order. Code after a `use` in the same block always runs after it, so this is checked
     at compile time: a use of the name before the directive is a compile error, no runtime check
     is needed.
   - A `use` on the top level of a module or in a namespace body applies to the whole module, also
     to functions declared before it, but a name is only available once the directive has been
     executed. Where the compiler can not prove that the directive was executed (in every function
     and lambda, in top-level code before the directive or in another branch), a runtime check is
     emitted (see below). Top-level code that follows the directive in straight-line order needs
     no check.
4. **Conflicts** (compile errors, as in the reference):
   - a `use` that imports a name that is declared in the same scope (in either order);
   - two `use` directives that import the same name with different targets (the same target twice
     is tolerated);
   - on the top level: a name imported by `use` that is a builtin (inside functions, blocks etc. the
     imported name shadows the builtin).

#### Variants

| Variant | Target | Compile time | Code |
|---|---|---|---|
| `use a.b.c;`, `use a.b.c as y;`, `from a.b use c [as y];` | any path: members of namespaces, static members of classes, members of builtin namespaces (`math.cos`), members of imported modules, members of variables (`use obj.x`), or a variable itself (`use n as m`) | `y` (or `c`) becomes an alias of the path; the root of the path is resolved statically | the directive: nothing (top level / namespace body: sets its flag, see below); every use of the name: the code of `a.b.c` |
| `use x;` (single name) | anything | alias of itself: only reserves the name in the scope (a later declaration of `x` in that scope is a conflict) | nothing |
| `use namespace N;`, `N` a namespace of the program (also from an `include`) or a builtin namespace | a namespace with statically known members | expands to `use N.m;` for every member `m` | as above |
| `use namespace mod.N;`, `mod` an imported module | a module or a namespace in it | stage 1: compile error ("use namespace of an imported module is not supported, import the names individually"); stage 2: see below | as above |
| `use namespace X;`, `X` a class, function, variable or any other value | — | compile error (as `ne-23` "is not a namespace" in the reference); the set of names would only be known at runtime | — |

Paths through values (`use obj.x`, `use mod.f`) are allowed (an extension of the reference, which
only resolves paths through declarations). Every part after a value is a member access at runtime
(`LOAD_EXTERNAL` / `STORE_EXTERNAL`), visibility is checked at runtime as for `obj.x`. Because of
the alias semantics the name follows the current value of the root:

```
var o = P(1);
use o.x as y;
o = P(2);
print(y);   # the x of P(2)
y = 5;      # o.x = 5
```

If the root of a path is a local variable of a function, the alias can not be used in a nested
function or lambda (compile error, as for writing `o.x` there: locals of enclosing functions are not
accessible).

#### Runtime check of top-level directives

- Every directive on the top level or in a namespace body gets a hidden global slot (initially
  null). The directive compiles to `PUSH_BOOL true; STORE_GLOBAL slot` (no new instruction).
- A use of one of its names that needs a check (see rule 3) compiles to a new instruction
  `CHECK_USED slot name` followed by the ordinary code of the target path. `CHECK_USED` reports
  "can not find '<name>'" if the slot is null and pushes nothing.
- The check is separate from the load so that the load stays an ordinary instruction
  (`LOAD_GLOBAL`, `LOAD_EXTERNAL`, ...) for the interpreter and the JIT. For the JIT the slot changes
  once from null to non-null: the check is a guard that holds once it succeeded.

#### Implementation

1. New analyzer pass `UseResolver` (after `SymbolResolver` / `HierarchyResolver`, before
   `UsageApplier`): resolves the path of every `TCUseTree`, enters an alias symbol (new
   `Symbol.Kind.ALIAS`: target path, source position, check slot for top-level directives) into the
   symbols of its scope, expands `use namespace`, and reports the errors above.
2. `UsageApplier.visitVariable`: remove `globalUsePerformed` / `localUsePerformed` and the creation
   of `UNKNOWN` symbols for `use`; check the source position of aliases in function, lambda and
   block scopes; mark uses of top-level aliases that need a check.
3. `FunctionGenerator.visitVariable` and the assignment generator: for an alias emit `CHECK_USED`
   if needed, then the code of a `TCMemberAccessTree` built from the resolved path (reuses the code
   generation and the visibility checks of member accesses).
4. `FunctionGenerator.visitUse`: emits nothing in local scopes, the flag store on the top level and
   in namespace bodies. The parser keeps the syntax (`parseUseDirective`).
5. Remove `USE`, `USE_MEMBERS`, `moduleNames`, `VirtualFrame.names`/`storeName`/`loadName` and
   `nameBindingsVersion` (runtime, bytecode writers, `docs/tscript_bytecode_instructions.md`).
   `LOAD_NAME` (with `Tracer.recordLoadName`, `LoadName`, `NameBindingsHold`) stays only for the
   members inherited from an imported super class (`superClassIsImported`), which are not known at
   compile time for a different reason (the compiler does not see the members of imported modules).
6. Document the instruction `CHECK_USED` and the semantics of `use` (alias semantics, availability,
   paths through values) in `docs/`.

#### Stage 2: `use namespace` of imported modules

If the compiler finds the imported module on its path at compile time, it reads the module's export
list and expands `use namespace mod.N` like a namespace of the program. A hash of the export list is
stored in the compiled code and compared when the `IMPORT` is executed ("module changed, recompile"
on a mismatch). Then all `use` variants are static and namespaces in modules stay usable with
`use namespace`.

#### Tests

- Keep `ReferenceCompatibilityTest.useOnTheTopLevelAppliesToFunctions` (top-level `use` applies to
  functions declared before it); add a case that calls such a function before the directive
  executes and expects "can not find".
- Move `runtime/jit/LoadNameTraceTest` to the case of members inherited from an imported super class.
- New: lambda / nested function after a `use` in a function; `{ use A.x; } { use B.x; }`; name not
  visible after its block; typo after `use namespace math` is a compile error; use before the
  directive in a function is a compile error; conflict with a declaration in the same scope (both
  orders); conflict with a builtin on the top level, shadowing inside a function; alias semantics
  for variables (read and write); `use obj.x` follows reassignments of `obj`; `use namespace` on a
  class / function / variable is a compile error (no private members leak); `use namespace` of an
  imported module is a compile error (stage 1); a JIT-compiled loop calling a function with
  `CHECK_USED` does not deoptimize.
