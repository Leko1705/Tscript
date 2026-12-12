# How to setup a Tscript-Project

In this section is shown how you can set up a new tscript project.
An example project can be found in `exampleProject`.

### Creating a Project

```shell
tscript init
```
asks for the name of the project and creates a directory of that name in the working directory,
with the same files as the project wizard of the IntelliJ plugin:
```
my-game/
  tscript.toml        the project file, with the package name my_game
  src/main.tscript    the main module
  .gitignore          leaves the compiled modules in out/ out of git
```
It does not create a git repository: run `git init` in the project for one. An existing
directory that is not empty is left alone.


### The project structure

```
exampleProject/
  tscript.toml        the project file: what the project is, what it needs, how it is run
  src/                the sources (all .tscript files in it and its subdirectories)
    tetris.tscript
  out/                the compiled modules, made on every run
```


### The Project File `tscript.toml`

The project file is a [TOML](https://toml.io) file named `tscript.toml`. All settings are
optional; paths are relative to the directory of the project file.

```toml
[package]                       # what the project is; also read from the project's dependencies
name = "tetris"                 # letters, digits and _ (needed to publish it as a package)
version = "0.1.0"
description = "A game"
authors = ["Ada"]
license = "MIT"
src = "src"                     # the source directories: a string or an array (default "src")
natives = ["libs/natives.jar"]  # jars with the natives of the project (see below)

[dependencies]                  # also read from the project's dependencies (transitive)
regex = "1.2"                   # an installed package, see library roots
mylib = { path = "../mylib" }   # a project in a directory (with a tscript.toml), or a package folder

[run]                           # only of the project that is run
main = "tetris"                 # the module to run
jit = true                      # the JIT compiler (default true)

[build]                         # only of the project that is run
out = "out"                     # the compiled modules (default "out"); cleared on every run
inspection = "out/inspect"      # the bytecode in a readable format (optional)
checkstyle = false              # style checks of the project's own sources (default false)
roots = ["precompiled"]         # further directories with compiled modules (optional)
```

| Table            | Key           | Description                                                                                                                       |
|------------------|---------------|-----------------------------------------------------------------------------------------------------------------------------------|
| `[package]`      | `name`        | The name of the package. A dependency's `name` must be its key in `[dependencies]`.                                               |
|                  | `version`, `description`, `authors`, `license` | What the package is (for publishing it).                                                          |
|                  | `src`         | The source directories. All `.tscript` files in them (with subdirectories) are compiled.                                          |
|                  | `natives`     | Jars with `NativeModule` services: the natives of the project (see [native functions](writing_native_functions.md)).             |
| `[dependencies]` | `<name>`      | `"1.2"` or `{ version = "1.2" }`: an installed package (`TSCRIPT_HOME/packages`, `TSCRIPT_PATH` or a builtin module). `{ path = "../mylib" }`: a project in a directory, compiled with this one. |
| `[run]`          | `main`        | The module to run: its path in `src` (`src/main.tscript` is `main`, `src/games/tetris.tscript` is `games.tetris`). A library has none. |
|                  | `jit`         | Enables or disables the [JIT compiler](../docs/jit_compiler.md).                                                                  |
| `[build]`        | `out`         | The directory of the compiled modules.                                                                                            |
|                  | `inspection`  | The directory of the inspection files, the bytecode in a readable format.                                                          |
|                  | `checkstyle`  | The style checks of the reference implementation (indentation, braces, names), only for the project's own sources.                |
|                  | `roots`       | Further directories in which the VM looks up imported modules.                                                                    |

Unknown tables and keys are errors, so that a misspelled setting is not ignored:
```
error: /home/ada/tetris/tscript.toml (line 7): unknown key 'mian' in [run] (known: main, jit)
```

#### Dependencies

`[package]` and `[dependencies]` say what a package is and what it needs: they are read from
the project and from all its dependencies. `[run]` and `[build]` say how the program is run:
only those of the project that is run apply. Those of a dependency are ignored, with a
warning:
```
warning: the dependency 'mylib' (/home/ada/mylib/tscript.toml): [run] is ignored, only the settings of the project that is run apply
```

A library or framework that is not run itself has no `main`; it may have one for a demo, which
is only used when the library itself is run.

The sources of a dependency of a path are compiled with the project (without style checks).
A dependency with a version must be installed: its module or package is looked up in the
[library roots](library_roots.md); the builtin modules (e.g. `std`) need no entry. The package
manager will install them (`tscript install`) and check the versions; it keeps the project files
of the installed packages in `TSCRIPT_HOME/packages/.installed/<name>/tscript.toml`.

#### Module names

A module is named after its path in a source directory, as in the
[library roots](library_roots.md): `src/games/tetris.tscript` is `games.tetris`, and a folder with
an `__init__.tscript` is a package (`src/games/__init__.tscript` is `games`). A `module` line is
optional; one that names another module is still used, with a warning. The source directory of a
dependency of a path is its `src` (or, for a package folder without `tscript.toml`, the folder
itself). A file whose path is no module name (e.g. `src/my-folder/x.tscript`) is named after the file.

Compiled files are stored flat in the output directory, named after their module
(`out/games.tetris.tscriptc`).

Compile errors are reported without Java stack traces, e.g.
```
compile error: can not find symbol 'x'
in /path/to/src/main.tscript (line: 3)
```
and the exit code is 1.

### Graphics

Programs that use `canvas` or `turtle` open a window with a tab for each. The window stays
open after the program ended until it is closed; closing it ends a running program.
In the IntelliJ plugin, they are shown in the *Tscript Graphics* tool window instead.

### Running a Project

In the project directory (or any directory below it):
```shell
tscript run
```
runs the project of the `tscript.toml` there or in the next directory above it. A project
elsewhere is given as a path:
```shell
tscript run exampleProject              # the directory of the project
tscript run exampleProject/tscript.toml # or its project file
```
`tscript` alone only lists the commands.

From the repository root, the example project can be run with Gradle:
```shell
./gradlew run --args="run exampleProject"
```

The command line runtime (`com.tscript.cli.tscript`) has these commands and options:

| Command / option         | Description                                                                                           |
|--------------------------|-------------------------------------------------------------------------------------------------------|
| `init`                   | creates a new project: asks for its name, see [creating a project](#creating-a-project)               |
| `run [project]`          | runs the project: its directory or its `tscript.toml` (default: found from the working directory upward) |
| `run -m`, `--module`     | runs an already compiled module instead of a project (no native functions)                            |
| `run -r`, `--root`       | the root directory used with `-m` (default: the working directory)                                    |
| `run -d`, `--debug`      | runs with the command line debugger attached (see [debuggers](writing_debuggers.md))                  |
| `run --debug-port <port>`| runs controlled by a debugger that connects to this port                                              |
| `run --package <dir>`    | adds a package to the project (repeatable)                                                            |
| `self install`           | installs this runtime into the Tscript home                                                           |

Source files can also be compiled without running them with the compiler `com.tscript.cli.tscriptc`
(`-f <file or directory>`, `-o <output directory>`, `-i` to write inspection files instead).

From Java code a project is run with:
```java
ProjectFile projectFile = ProjectFile.parse("./exampleProject/tscript.toml");
int exitCode = ProjectFileRunner.runTscriptProject(projectFile);
```
