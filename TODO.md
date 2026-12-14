# TODO

## `use namespace` of imported modules (stage 2)

Use directives are resolved by the compiler (see `UseResolver`, `UsageApplier` and the
`CHECK_USED` instruction). `use namespace x;` needs the members of `x` at compile time, so it is a
compile error for a namespace or module that is imported (`import lib; use namespace lib.N;`); the
names have to be imported one by one (`use lib.N.f;`).

The compiler compiles every module on its own (`ProjectFileRunner` compiles the files in path order,
library modules afterwards) and imports may be cyclic, so it can not rely on compiled modules.

- **Module path:** a compiler argument `--module-path <roots>` (the source directories and library
  roots, passed by `ProjectFileRunner`). An import is found by the longest prefix that is a module,
  as `BaseInterpreter.importModule` does (`import a.b.c` may be module `a.b` and its member `c`).
- **Module interface:** the public globals of a module and, for namespaces and classes, their
  members (visibility, static, the super class). Read from the source of the module (parse,
  includes, `NamespaceMerger`, collect the declarations: imports are not resolved, so cycles do no
  harm), else from its `.tscriptc` (globals table and class table). Cached for the whole build.
- **`UseResolver.follow`:** an import whose module is found follows the members of its interface;
  `use namespace lib.N` declares an alias `lib.N.f` for every non-private member `f`, exactly as
  `use lib.N.f;` would. The `UsageApplier` and the code generation stay unchanged
  (`LOAD_EXTERNAL`). A module that is not found stays a compile error ("not on the module path").
- **Check at runtime:** `CHECK_INTERFACE <module> <hash>` after the `IMPORT`, only for imports whose
  namespaces are expanded. The hash is over the sorted public member names of each expanded
  namespace (adding a name to `N` can change which name wins in the importing module). On a
  mismatch: "module lib changed since X was compiled, recompile X". Bytecode version 15.

## Known limitations of the use directives

- If a class whose super class is imported from another module has a member of the same name as a
  name imported by a use directive in an enclosing scope, the imported name wins (the members of
  the super class are not known at compile time). With the module interfaces of stage 2 the
  inherited members are known when the module is found (the `CHECK_INTERFACE` hash then has to
  cover the member set of that class). The reference implementation has no modules.
- A super class name is only looked up among the names imported by directives before the class in
  the same file (as in the reference implementation, see `HierarchyResolver.findAlias`); a
  directive in another file (e.g. one that includes the file of the class) is not considered.
- A name imported twice into a scope is tolerated if both directives reach the same entity
  (`use A.B; use A.B.x; use B.x;`). Where the entity is only known at runtime it must be reached on
  the same path from the same root: `var o = ...; var p = o; use o as y; use p as y;` is a conflict.
- The debugger does not show the names imported by use directives, and expressions evaluated by
  the debugger can not use them. Possible design:
  - Debug info per function, like the local variables: `(name, expanded path, start, end)` for
    the aliases visible (not hidden) in that range; module and namespace aliases in the debug info
    of the module. The expanded path starts at a local, a global, an import or a builtin.
  - `DebugSession.getVariables` lists them (kind `USE`) with the value of the path; a directive
    with a flag that is not set yet shows "not executed yet".
  - `ExpressionEvaluator` puts `use <expanded path>;` at the top of the function it compiles
    (passing the values as parameters would copy them: assigning to the name would not write
    through).

## `export` (visibility of globals)

Since bytecode version 14 every global has specs like a class member: a visibility (public,
protected, private) and whether it is mutable. The visibility applies to accesses from other
modules (`LOAD_EXTERNAL`, `STORE_EXTERNAL`, `import a.b`). So far only the compiler's own globals,
the flags of use directives (`use#N`), are private; all other globals are public.

- An `export` keyword could make the globals that are not exported private, so that a module only
  shows its exported names to the modules that import it.
- The export list of stage 2 (`use namespace` of imported modules, above) would then be the
  public globals.
- The debugger shows all globals of a module, also the private ones (including the `use#N` flags).
