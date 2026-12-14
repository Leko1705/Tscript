# Tscript IntelliJ Plugin

Language support for Tscript in IntelliJ IDEA and the other JetBrains IDEs (2025.2 and newer).

## Features

**Editing**
- Syntax highlighting and semantic highlighting (functions, methods, classes, parameters, locals,
  globals, fields, constants, builtins, ...), configurable in *Settings | Editor | Color Scheme | Tscript*
- Code completion: keywords, everything in scope, class/namespace/enum/module members, members of
  builtin types (`"abc".size()`, `[1].push(2)`) and namespaces (`math.sqrt`, `canvas.line`), modules
  in imports, named arguments; names of `use` directives and of included files
- Parameter info (`Ctrl+P`) and quick documentation (`Ctrl+Q`), taken from the comments above a declaration.
  Block comments (`#* ... *#`) are documentation: they have the doc comment color, their text is
  markdown, and *Render Documentation* (reader mode, or the gutter icon) shows them rendered in place, like KDoc.
  The prelude (the declarations of the builtins) opens with its documentation rendered
- Code formatter with configurable spacing and indentation (*Settings | Editor | Code Style | Tscript*)
- Commenting (`#` and `#* *#`), brace matching, quote handling, folding, breadcrumbs, structure view
- Live templates: `fn`, `lambda`, `cls`, `clse`, `enum`, `ns`, `if`, `ife`, `while`, `dow`, `for`,
  `fori`, `try`, `sw`, `pr`, `main`
- *File | New | Tscript File* for source files and project files

**Navigation and refactoring**
- Go to declaration across files (imports are resolved by module name: the path of the file in `src`,
  or its file name), including
  inherited members, `super.` and `this.` members, and the builtin functions and types
- `super` in `: super(...)` leads to the constructor of the direct super class; the keyword
  `constructor` of a constructor definition leads to its invocations: the instantiations `C(...)` of
  its class and the `: super(...)` calls of direct sub classes
- Find usages, highlight usages, rename (also updates imports and `main` of a `tscript.toml`)
- *Go to Symbol* and *Go to Class*
- Gutter icons: classes with sub classes, methods that override or implement a method of a super
  class, methods that are overridden in sub classes (click to navigate), and recursive calls

**Error checking**
- Syntax errors from an error tolerant parser
- The real Tscript compiler (from this repository) runs on every file while you type and reports its
  error, e.g. unknown symbols or visibility violations
- Additional checks: `break`/`continue`/`return` outside of loops/functions, assignments to
  constants, duplicate declarations, abstract methods in non-abstract classes, instantiation of
  abstract classes, wrong argument counts, invalid escape sequences, `overridden` without super method
- Inspections: unresolved references, unknown members, unused local variables, file names that are
  no module name (with a quick fix that renames the file)
- A leftover `module x;` line is an error (module declarations were removed), with a quick fix that
  removes it
- Quick fixes for unused variables: *Safe delete variable* (optionally keeping the initializer when
  it has side effects, e.g. a call), and *Remove unused loop variable*
  (`for var i in 0:10 do` → `for 0:10 do`)

**Project files and running**
- *File | New | Project... | Tscript* creates a project laid out like `exampleProject`: `tscript.toml`
  (named after the project directory),
  `src/main.tscript` (module `main`), `out` (excluded), a `.gitignore` and a run configuration
- The Tscript Development Kit (the standard modules and their natives, from `tdk/`, see
  [the standard modules](../docs/standard_modules.md)) is bundled
  with the plugin. Projects whose project file has no tdk of its own (no dependency of a path or
  `package` line with a `threading.tscript`) get it under *External Libraries*, and the run configuration
  passes it to the runtime (`--package`). Outside the IDE, the runtime brings it
- The library roots `$TSCRIPT_HOME/lib`, `$TSCRIPT_HOME/packages` (`TSCRIPT_HOME` defaults to
  `~/.tscript`) and `TSCRIPT_PATH` of the IDE's environment (or `-Dtscript.home` and `-Dtscript.path`
  in the IDE's VM options) are shown under *External Libraries* as well: their modules are resolved
  (`geometry/__init__.tscript` is module `geometry`), includes are found in them, runs use them, and
  *Export as Runnable JAR* copies the packages a program uses into the JAR. A `threading` in
  `$TSCRIPT_HOME/lib` replaces the bundled tdk. See [library roots](../hotwo/library_roots.md)
- The packages of a project (`.tscript/packages`, installed by `tscript install`) are shown under
  *External Libraries* too, also when they are installed while the project is open (e.g. in a
  terminal). The names a module imports are members of it, as at runtime: with
  `from easel.scene import Scene;` in `easel/__init__.tscript`, `from easel import Scene` resolves
- Modules are named like the runtime names them: after their path in `src` of the project file
  (or in a library root): `src/games/tetris.tscript` is `games.tetris`, `src/games/__init__.tscript`
  is the package `games`. Elsewhere (and if the path is no module name) a file is named after the
  file (`main.tscript` is `main`); the name must be a valid module name (letters, digits and `_`).
  Changing `src` in `tscript.toml` renames the modules
- *File | New | Tscript File* creates a module (`games/tetris` creates the folders too),
  *File | New | Tscript Package* creates a package folder with its own module `__init__.tscript`
  (`games.levels` creates `games/levels/__init__.tscript`, the module `games.levels`). Package
  folders (with an `__init__.tscript`) have the package icon in the project view and the completion;
  modules have the Tscript icon
- Syntax highlighting for the readable bytecode (`.tscripti`) that the compiler writes to the
  `inspection` directory: sections, opcodes, constant pool tags and strings, function and class
  names, attributes like `stack=`, builtins like `Function<print>` (colors under
  *Settings | Editor | Color Scheme | Tscript Bytecode*)
- `tscript.toml` project files (see [project setup](../hotwo/project_setup.md)): completion and
  documentation of their tables and keys (a JSON schema for the IDE's TOML support), and the
  runtime's checks while typing (unknown keys, wrong types, missing directories, dependencies that
  are not installed, ignored settings of dependencies); `main` of `[run]` refers to its module
  and the paths (`src`, `natives`, `path` of dependencies, `out`, `inspection`, `roots`) to their
  files and directories (navigation, completion, rename); the names of `[dependencies]` are completed
  from the installed packages and builtin modules, with their installed version (`geometry = "1.2.0"`),
  and their versions (`geometry = "<caret>"`, `{ version = "..." }`, `[dependencies.geometry]`): the
  installed one and `*`; the name of a dependency leads to its installed package
- A *Tscript* run configuration that runs a project file with the Tscript runtime that is bundled
  with the plugin. Run icons appear on the first line of code of a
  module that a project file runs, next to `main` of `[run]` and `run` lines; right
  click a project file or a Tscript file to run it.
- Runtime stack traces in the console link to the source lines

**Types, operator functions and web-tscript**
- Type hints (`function f(x: Integer | Null): String`, `var v: threading.Thread`) are parsed, highlighted
  and resolved; `Any` allows every type. Only the IDE analyzes them (the compiler ignores them).
- The result types of functions without hint are inferred from their return statements (a function
  that can end without `return` returns `Null`, e.g. `Integer | Null`); unknown types are `Any`.
  Quick documentation and Ctrl+hover show the inferred result types and the inferred types of
  variables and fields without hint (`var x: Integer`), highlighted like the editor.
- Flow analysis: inside a function, parameters and local variables have the type of the place
  where they are read. Assignments change it from there on, and type checks narrow it in the
  branches and after early exits: `x != null`, `x == null`, `x typeof T`, `Type(x) == T` and
  `Type(x) != T` (also `typeof x == T`), combined with `and`, `or` and `not`
  (`if x == null or x.size() == 0 then return;`). Each function is analyzed once per change.
  Members a function uses on a parameter behind such a check (`if p != null then p.run();`) are
  only checked for the arguments that pass it.
- Fields without hint get the types of the values assigned to them (as in PyCharm): `var x;` with
  `this.x = 2` in the constructor is an `Integer`. The `null` of a field without initializer does not
  count; a field that is never assigned, or gets a value of unknown type, is `Any`, and members
  used on `Any` are not checked.
- *Statement after return, throw, break or continue* inspection: the statement directly after a
  `return`, `throw`, `break` or `continue` (in the same block) is shown as never executed; only that
  one, not all statements that follow.
- *Field initializer overwritten by the constructor* inspection: the initial value of a field
  (`var size = null;`) that the constructor always assigns before anything can read it is shown as
  unused, with a quick fix that removes it; type inference ignores such values.
- *Type mismatch* inspection: arguments that do not match the hint of their parameter, arguments
  whose type lacks a member the called function uses on a parameter without hint (`task.run()`;
  a hinted parameter is only checked against its hint), returned and assigned values that do not
  match hints. The builtins of the prelude declare the types of their parameters and results.
- Operator functions (`operator function __str__()`) have their own color at their definitions and
  calls (as dunder methods in PyCharm); only the top level functions of the prelude get the
  builtin color (`print`, but not `math.sqrt`)
- `include "file";`: completion of the keyword and of the Tscript files in the string; included files
  are read from the unsaved editor contents, and files including a changed file are checked again
- *Code | web-tscript Mode* marks the features the reference implementation (web-tscript) does not
  support (imports, native declarations, enums, switch, constants, type hints, ...). Unquoted
  dictionary keys (`{a: 1}`, the string "a" in web-tscript) are colored like named arguments and
  reported (*Settings | Languages & Frameworks | Tscript*). The mode only affects the editor.
- A module with `function __main__()` gets a run icon next to it; its top level statements and the
  initializers of its global variables are marked, since they are not executed

**Graphics, documentation and export**
- The *Tscript Graphics* tool window shows the canvas and the turtle of the running program; mouse,
  keyboard and resize events of the canvas are sent to the program (the run configuration passes
  the port with `-Dtscript.view.port`). When a program shows its canvas, the tool window is
  activated and the canvas takes the keyboard focus, so keys go to the program instead of the editor
- The *Tscript Documentation* tool window: a language reference and the documentation of all
  builtin functions, types and namespaces (from the runtime's prelude), with search
- *Tools | Export Tscript Program as Runnable JAR* packages the program of a project file with the
  runtime; the JAR runs with `java -jar`
- `checkstyle = true` in `[build]` enables the style checks of the reference implementation,
  also while typing

**Debugging**
- *Debug* a Tscript run configuration: the program is started with `--debug-port` and the IDE
  connects to it
- Line breakpoints (with conditions written in Tscript), *Run to Cursor*
- Step over, step into, step out, pause, stop; the program stops on uncaught errors before its
  frames are unwound
- Threads and frames (native frames included), variables (`this`, closures, locals, module globals),
  arrays, dictionaries and object fields expanded on demand
- *Evaluate Expression*, watches and quick evaluate in the scope of the selected frame; *Set Value*
  for variables, fields and array elements

## Building

The plugin is a separate Gradle build that includes the repository root (the Tscript compiler and
runtime) as a composite build. It requires a JDK 21.

```shell
cd intellij-plugin
./gradlew buildPlugin      # plugin zip in build/distributions
./gradlew test             # tests (lexer, parser, resolve, completion, highlighting, formatter, run, ...)
./gradlew runIde           # starts a sandbox IDE with the plugin
./gradlew verifyPlugin     # binary compatibility check against 2025.2 and 2026.3 (needs access to plugins.jetbrains.com)
```

Install the zip with *Settings | Plugins | ⚙ | Install Plugin from Disk...*.

## Notes

- Paths in a `tscript.toml` are relative to it. The program runs in the working directory, which is
  the project directory unless another one is configured.
- Native functions of your own are jars in `natives` of `[package]`.
- The Java runtime of the IDE is used to run programs unless a *Java home* is configured.

## Structure

| Package       | Content                                                                 |
|---------------|-------------------------------------------------------------------------|
| `lexer`       | Token types and the hand written lexer (mirrors the compiler's scanner) |
| `parser`      | Element types, the error tolerant `PsiBuilder` parser                   |
| `psi`         | PSI elements                                                            |
| `resolve`     | Scopes, references, imports, builtins (the runtime's `tscript/prelude.tscript`) |
| `index`       | Module name and symbol indexes, Go to Symbol/Class                      |
| `highlighting`, `annotator`, `inspections` | Colors and error checking                  |
| `completion`, `docs`, `editor`, `structure`, `formatter` | Editor features                |
| `project`     | Project files: `tscript.toml` (schema, checks, references)             |
| `run`         | Run configuration, producer, gutter icons, console links                |
