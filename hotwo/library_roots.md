# Library roots: TSCRIPT_HOME and TSCRIPT_PATH

Modules and packages that should be available to every project, without copying them into it
or naming them in its project file, live in a **library root**. Like a Python installation, with
its standard library and `site-packages`, the Tscript home directory has two of them:

```
$TSCRIPT_HOME/              default: ~/.tscript
  lib/                      builtin modules, shipped with Tscript (e.g. threading.tscript)
  packages/                 installed packages
  storage.json              the storage of save/load (no library root; -Dtscript.storage=<file> to move it)
```

| Setting        | Meaning                                                                                              |
|----------------|------------------------------------------------------------------------------------------------------|
| `TSCRIPT_HOME` | the home directory; optional, it defaults to `~/.tscript`                                            |
| `TSCRIPT_PATH` | optional further roots, e.g. packages you are developing (like `PYTHONPATH`): one or more directories, separated by `:` (`;` on Windows) |

The system properties `tscript.home` and `tscript.path` (`java -Dtscript.home=...`) take
precedence over the environment variables; an empty value switches the setting off (also the
default home). Directories that do not exist are ignored.

"Installing" a package means copying its folder (or its file) into `$TSCRIPT_HOME/packages`
(or, for a project, into its `.tscript/packages`, a library root of that project only);
`tscript install` does that for packages of the registry, of git and of urls, and keeps their versions
in `packages/.installed` (see [packages](packages.md)).
Updating Tscript replaces `lib/` and leaves `packages/` alone (see [installing Tscript](#installing-tscript)).


## Structure

The name of a module is its path in the root. A folder is a package; its own module is the
file `__init__.tscript`:

```
$TSCRIPT_HOME/packages/       (the same in lib/ and in the directories of TSCRIPT_PATH)
  colors.tscript              module colors             import colors;              include "colors";
  colors.jar                  natives of colors (optional)
  geometry/
    __init__.tscript          module geometry           import geometry;            include "geometry";
    geometry.tscript          module geometry.geometry  import geometry.geometry;   include "geometry/geometry";
    foo.tscript               module geometry.foo       import geometry.foo;        include "geometry/foo";
    re/
      __init__.tscript        module geometry.re        import geometry.re;         include "geometry/re";
      bar.tscript             module geometry.re.bar    import geometry.re.bar;     include "geometry/re/bar";
    bin/
      geometry.jar            natives of the package geometry (any *.jar in the package folder)
```

- `x.tscript` is module `x`, `x/__init__.tscript` is module `x` too: a root must not have both
  (that is reported as an error).
- `__init__` is never part of a name: `import geometry.__init__;` does not work.
- A folder without `__init__.tscript` only groups files: `import geometry.re.bar;` works, but
  `import geometry.re;` does not.
- A file is named after its location; there is no `module` declaration (a `module x;` line is a
  compile error). The source directories of a project follow the same rule.
- As always, `import a.b;` binds the name `b`: `import geometry.foo;` is used as `foo.name()`.
  `import a.b.c;` imports the longest prefix that is a module and loads the rest as members, so
  `import threading.Thread;` still imports the member `Thread` of the module `threading`.


## Search order

Imports and includes are searched in this order; the first one that has the module (or file)
wins:

1. the directory of the including file (`include` only; the extension `.tscript` may be left out)
2. the `src` directories of the project
3. the `package` directories of the project
4. `$TSCRIPT_HOME/lib` (builtins)
5. `.tscript/packages` of the project (installed by `tscript install` in the project)
6. `$TSCRIPT_HOME/packages` (installed globally, `tscript install -g`)
7. `TSCRIPT_PATH`, in the order of its entries
8. the builtin modules packed into the runtime (so `import threading;` works without an installation;
   the IDE plugin uses its own copy, only if no library root has a `threading`)

So a project can replace a module of a library root with its own copy, and an installed package
can not replace a builtin one by accident.

When a project is run, the modules of the library roots it imports (also indirectly) are
compiled into `out/lib`.


## Packages with natives

A package (or single-file module) can bring Java implementations of its `native` declarations.
Nothing has to be registered in a project file:

- a package folder: every `*.jar` in it (in any sub folder, e.g. `bin/` or `natives/`)
- a single-file module `x.tscript`: `x.jar` next to it. If a module needs more than one jar,
  make it a package folder (`x/__init__.tscript`), it is still imported as `import x;`.

The jars of a package get a class loader of their own, so packages may use different versions of
the same Java library. A jar registers its natives with a `NativeModule` service (the counterpart
of the `PyInit_<name>` function of a Python extension module):

```java
package org.example.geometry;

import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeRegistry;

public final class GeometryNatives implements NativeModule {

    @Override
    public String module() {
        return "geometry"; // the package (or one of its modules, e.g. "geometry.foo")
    }

    @Override
    public void register(NativeRegistry registry) {
        registry.function(new NativeMatches());   // a NativeFunction
        registry.nativeClass(new PatternClass()); // a NativeClass
    }
}
```

and lists the class in the file `META-INF/services/com.tscript.runtime.tni.NativeModule` of the
jar:

```
org.example.geometry.GeometryNatives
```

Compile the jar against the Tscript runtime, but do not put the runtime into it (`compileOnly`
in Gradle, `provided` in Maven).

The natives of a package belong to the package: a `native function matches(pattern, text);` in
`geometry/foo.tscript` uses the implementation registered for `geometry.foo` or `geometry`, and two
packages may both have a native called `matches`. The natives of library files that a module
includes are those of their packages.

The natives of the builtin modules (e.g. `threading` and `files`) are part of the runtime, so the tdk needs no project files for them. The
natives of a project itself are jars in `natives` of its `tscript.toml`.


## Builtin modules and installing Tscript

The builtin modules are the folder [`tdk/`](../tdk) of the repository, laid out like
`$TSCRIPT_HOME/lib`:

```
tdk/
  threading.tscript           import threading;
  time.tscript                import time;
  collections.tscript         import collections;
  ...
```

A builtin can also be a package folder with an `__init__.tscript`, like the packages above. All
builtin modules are described in [the standard modules](../docs/standard_modules.md).

To add a builtin, put a module or package folder into `tdk/`. Its natives belong into the runtime,
like those of `threading` (`ThreadingNatives`): a `NativeModule` in `src/main/java` and a line in
`src/main/resources/META-INF/services/com.tscript.runtime.tni.NativeModule`. They are part of the
runtime jar then; a jar in the package folder works as well.

The build packs `tdk/` into the runtime, so every runtime brings its builtins: without an
installation they are used directly (the last library root). An installation (see [installing Tscript](installing.md)) copies them to
`$TSCRIPT_HOME/lib`, where they can be seen and are found first:

```shell
./gradlew installTscript                       # from the repository (-PtscriptHome=<dir> for another home,
                                               # -PnoModifyPath to leave the PATH alone)
java -jar build/libs/tscript.jar self install --modify-path  # the same with the runtime jar (./gradlew tscriptJar)
tscript self install                           # an installed runtime installs itself again
```

`--modify-path` puts `tscript` on the `PATH` as the install scripts do: nothing if `bin/` is on it
already, else a link `~/.local/bin/tscript` if `~/.local/bin` is on the `PATH`, else a block
`# >>> tscript >>>` in the startup file of the shell (`.zshrc`, `.bashrc`, fish's `config.fish`,
`.profile`); on Windows `bin\` is added to the user's `Path`. `install.sh --uninstall` removes them.

```
$TSCRIPT_HOME/                 ~/.tscript, or --home <dir>
  bin/tscript, tscript.bat     launch scripts: add bin/ to the PATH, then run 'tscript run' in a project
  runtime/tscript.jar          the runtime with its dependencies
  runtime/java/                the bundled Java runtime (release archives only)
  runtime/java-home.txt        else: the Java that installed it (Java 21 with ./gradlew installTscript)
  lib/                         = tdk/, replaced on every installation (lib/VERSION: its version)
  packages/                    installed packages, never changed by an installation
```

The launch scripts use the bundled Java runtime if there is one, else the Java that installed
the runtime (`runtime/java-home.txt`, if it still exists), else `JAVA_HOME` if it is set (else
`java` of the `PATH`); the runtime needs Java 21. They pass `TSCRIPT_OPTS`
for further JVM options. They pass their installation as `tscript.home` unless `TSCRIPT_HOME`
is set.


## IDE

The IntelliJ plugin uses the `TSCRIPT_HOME` (default `~/.tscript`) and `TSCRIPT_PATH` of the
IDE's environment (or `-Dtscript.home=...` and `-Dtscript.path=...` in the IDE's VM options): the
roots are shown under *External Libraries*, their modules are resolved and completed, and
programs run with them. If `$TSCRIPT_HOME/lib` has a `threading`, it replaces the bundled tdk.

Note that an IDE started from the desktop (instead of a terminal) often does not see variables
set in shell profiles; with the default home `~/.tscript` no variable is needed, else use the VM
options.

*Export as Runnable JAR* copies the packages of the library roots the program uses (with their
jars) into the JAR, so the exported program does not depend on the library roots of the machine
it runs on.
