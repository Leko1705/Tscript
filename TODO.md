# TODO

## `use namespace` of imported modules (stage 2)

Use directives are resolved by the compiler (see `UseResolver`, `UsageApplier` and the
`CHECK_USED` instruction). `use namespace x;` needs the members of `x` at compile time, so it is a
compile error for a namespace or module that is imported (`import lib; use namespace lib.N;`); the
names have to be imported one by one (`use lib.N.f;`).

- If the compiler finds the imported module on its path at compile time, it reads the module's
  export list and expands `use namespace mod.N` like a namespace of the program.
- A hash of the export list is stored in the compiled code and compared when the `IMPORT` is
  executed ("module changed, recompile" on a mismatch).

## Known limitations of the use directives

- Super classes are resolved before the use directives (`HierarchyResolver`): `use N.C; class D : C {}`
  does not find `C`.
- A name imported twice into a scope is only tolerated if both paths are the same
  (`use A.x; from A use x;`), not if they reach the same entity on different paths (e.g. through
  another alias: `use A.B; use A.B.x; use B.x;` is reported as a conflict).
- If a class whose super class is imported from another module has a member of the same name as a
  name imported by a use directive in an enclosing scope, the imported name wins (the members of
  the super class are not known at compile time).
- The debugger does not show the names imported by use directives, and expressions evaluated by
  the debugger can not use them.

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
