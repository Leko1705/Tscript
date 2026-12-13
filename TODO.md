# TODO

## Resolve names imported by `use` statically (compiler)

The JIT compiles code that uses `LOAD_NAME` (see `Tracer.recordLoadName`): the place a name is
found at is speculated on while tracing, guarded by `NameBindingsHold`, and names of frames that
have names imported by `use` are looked up at runtime (`LoadName`). The interpreter still looks
every such name up by name, and the compiled code of a function that executes `use` looks the
imported names up in the names of its frame.

`FunctionGenerator.visitVariable` emits `LOAD_NAME` for symbols of kind `UNKNOWN`.
`UsageApplier.visitVariable` creates those when a `use` directive is in effect
(`globalUsePerformed` / `localUsePerformed`) and the name is not declared, and for inherited
members of an imported super class (`superClassIsImported`).

Most `use` targets are known at compile time: `use namespace math;`, `use namespace N;` (a namespace
of the program), `use C;` (a class), `use a.b;` (a module). Their members are known, so the compiler
can resolve these names and emit an ordinary load (`LOAD_GLOBAL`, `LOAD_BUILTIN`, `LOAD_STATIC`,
`LOAD_EXTERNAL` on the used object, ...). Only a `use` of a runtime value (e.g. a variable holding an
object) stays dynamic.

- Change `UsageApplier.visitVariable` (and the `use` handling in the analyzers) so that a name is
  `UNKNOWN` only if one of the `use` directives in effect has a target that is not known statically.
- Keep the rule that a `use` must not import a name that is already declared, and report a name
  imported twice with different entities (`nameAlreadyExists`) at compile time or keep the runtime
  check for these cases.
- The order matters: a `use` on the top level applies to the whole module, also to the functions
  declared before it, but a name is only bound once the directive has executed.
