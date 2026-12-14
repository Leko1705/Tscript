
## What's new?

This section shows all new features this tscript implementation provides.

### Use directives resolved by the compiler
As in the reference implementation, the names imported by `use` are resolved when the program is
compiled: a name imported by `use a.b.c;` is an alias of `a.b.c` (reading and assigning), names that
can not be found and conflicting imports are compile errors, and a `use` in a block or function
applies to the code after it there. In addition to the reference implementation, a path may go
through imported modules and variables, and a `use` on the top level of a module (or in a namespace)
applies to the whole module, also to the functions declared before it, once it was executed:
```javascript
import geometry;
use geometry.area;              # a member of an imported module
function f(x) { return cos(x); }
use namespace math;             # f can use cos once this line was executed
var p = Point(1, 2);
use p.x as px;                  # follows p: px is p.x
```
As in the reference implementation, a super class may be a name imported by a directive before the
class (`use N.C; class D : C {}`, also `use lib.Base;` of an imported module), and a name imported
twice is tolerated if both directives import the same entity, also on different paths
(`use A.B; use A.B.x; use B.x;`).

Only where a name may be used before its directive was executed (as `cos` in `f`) the compiler emits
a check (`CHECK_USED`) of a flag that the directive sets; all names of one directive
(`use a, b;`) share that flag, and a directive that is never checked has none.

### Modules that import each other
Two modules may import each other. A module that is imported while it is still loading (because a
module it imports imports it in turn) hands out what it has defined so far, so a module defines its
functions, and the classes that need no import to be defined, before its imports run:
```javascript
# shapes.tscript                        # scene.tscript
from scene import Scene;                from shapes import Shape;
class Shape { ... }                     class Circle : Shape { ... }
function newScene() { return Scene(); } class Scene { ... }
```
A class needs an import to be defined if its super class is imported (or is such a class), or if the
initializers of its static variables (or its nested classes) use an imported name or call a function
or class of the module, which might use one; it is defined after the imports, as are the variables of
the module, which are assigned when its statements run. Importing
a name that is not defined yet is an error (`a.x is not defined yet: the module a is still loading`)
instead of a `null` that never changes.

### Library roots (TSCRIPT_HOME, TSCRIPT_PATH)
Modules and packages in the Tscript home directory (`TSCRIPT_HOME`, default `~/.tscript`), in its
folders `lib/` (builtins) and `packages/` (installed packages), and in the optional directories of
`TSCRIPT_PATH` can be imported and included by every project, Python style:
```javascript
import geometry;      # ~/.tscript/packages/geometry/__init__.tscript
import geometry.foo;  # ~/.tscript/packages/geometry/foo.tscript
include "colors";     # ~/.tscript/packages/colors.tscript (the extension is optional)
```
Packages bring their natives in jars, registered by a `NativeModule` service instead of a
project file. The builtin modules (`tdk/`, e.g. `threading`, see [the standard modules](docs/standard_modules.md)) are packed into the runtime, so projects
need no `package` line for them, and the install scripts of a release (`install.sh`, `install.ps1`) install
Tscript with its own Java runtime into `~/.tscript` and put `tscript` on the `PATH`. See
[library roots](hotwo/library_roots.md) and [installing Tscript](hotwo/installing.md).

### Packages: tscript install
`tscript install` installs the dependencies of a project, like `pip install`: packages of the
registry by name, git repositories and zip archives, with Cargo's version requirements, checked
hashes and a lock file `tscript.lock`. Each project has its own packages in `.tscript/packages`,
downloaded once into a global cache, and `tscript run` installs what is missing (like `uv run`).
The IDE completes the packages and versions of the registry and underlines packages that do not
exist.
```toml
[dependencies]
colors = "1.2"                                                     # the registry
geometry = { git = "https://github.com/ada/geometry", tag = "v1.0" }
```
```shell
tscript install            # the dependencies of the project
tscript install colors     # installs colors and adds it to tscript.toml
```
The registry is a git repository of package files that are changed by checked pull requests, see
[packages](hotwo/packages.md).

### Standard modules
The builtin modules (the tdk) cover the everyday needs of a program, each documented with doc
strings that the IDE shows:
`arrays`, `collections` (`Stack`, `Queue`, `Set`, `PriorityQueue`, `Counter`), `strings`, `regex`,
`json`, `files`, `system`, `net`, `time`, `threading`, `random`, `numbers`, `testing`, `bits` and
`typing`. They are written in Tscript (the `regex` engine included); only access to files,
programs, sockets, threads and locks is native, and those natives do not depend on Java.
```javascript
import json;
from collections import Counter;

var words = Counter("to be or not to be".split(" "));
print(json.stringify(words.toDictionary()));   # {"to":2,"be":2,"or":1,"not":1}
```
See [the standard modules](docs/standard_modules.md).

### The project file tscript.toml
A project is described by a `tscript.toml` (paths relative to it), like Python's
`pyproject.toml` or Rust's `Cargo.toml`:
```toml
[package]
name = "tetris"
version = "0.1.0"

[dependencies]
geometry = "1.2"                # an installed package
mylib = { path = "../mylib" }   # a project in a directory

[run]
main = "tetris"
```
`[package]` and `[dependencies]` are also read from dependencies; `[run]` and `[build]` only from
the project that is run. `tscript run` runs the project of the working directory (or of a directory above it) and
`tscript run <dir>` the one of another directory. `tscript init` asks for a name and creates a new project
(`tscript.toml`, `src/main.tscript` and a `.gitignore`), like the project wizard of the IntelliJ plugin. See [project setup](hotwo/project_setup.md).

### Dictionaries
Dictionaries now allow other key types than `String`, for example:
```javascript
var x = {1: true, null: "text"};
print(x[null]); # prints: text
```


### typeof Keyword
The new Tscript version now supports the `typeof` keyword, which can be used
in two scenarios:<br>
For type checking:
```javascript
if x typeof String then {
    # x is a string
}
```
which is equivalent to:
```javascript
if Type(x) == String then {
    # x is a string
}
```
<p>

Or for accessing the type:
```javascript
var type = typeof x;
```
which is equivalent to:
```javascript
var type = Type(x);
```

### Switch Case Statement
Tscript now supports switch-case statements:

```javascript
switch "Tommy" then {
    case "Tommy" do print("I love Cake!");
    case "Jane" do {
        print("I love Chocolate!");
        print("Really!");
        break; # skip all remaining cases + default
    }

    # Evaluated at the end.
    # The evaluation of the cases has no effect on the default evaluation.
    default print("no one selected :(");
}
```

### Abstract Types

Types now can be declared as abstract, preventing instantiations of that Type directly.
```javascript
abstract class A {
    public: constructor(){
        ...
    }
}

class B: A {
    public: constructor(): super(){
        ...
    }
}

var b = B(); # OK
var a = A(); # ERROR
```

As part of this abstract methods are also supported.
```javascript
abstract class A {
    public: function foo(){
        bar();
    }
    public: abstract function bar;
}

class B: A {
    public: overridden function bar(){
        print("hello world!");
    }
}

var b = B();
b.foo(); # prints: hello world!
```

Abstract methods can only be defined in abstract Types.
They also can be overridden via native functions.

```javascript
class C: A {
    public: native function bar(); # overrides abstract function bar in A
}
```

### Enums
Tscript now supports enums. For example:
```javascript
enum LogType {
    NORMAL,
    WARNING,
    INFO,
    ERROR
}

print(LogType.NORMAL); # prints: NORMAL
```

### Operator Functions

Classes can define operator functions with the `operator` keyword. Currently
there is one operator function, `__str__`: an object of a class that defines it
is printed (and converted to a string) as the return value of `__str__`.
```javascript
class Point {
public:
    var x, y;
    constructor(x, y) { this.x = x; this.y = y; }
    operator function __str__() { return "(" + x + ", " + y + ")"; }
}
print(Point(1, 2)); # prints: (1, 2)
```
Operator functions are overridden like other methods
(`overridden operator function __str__()`) and can be called explicitly
(`p.__str__()`). Unknown operator functions, operator functions with wrong
parameters and static operator functions are compile errors. A `__str__`
method defined without `operator` still works.

### Type Hints

Parameters, results of functions and variables can have optional type hints:
```javascript
function area(width: Integer | Real, height: Integer | Real = 1): Real {
    return width * height;
}
var name: String | Null = null;
var f = function(x: Integer): threading.Thread { ... };
```
A hint is a type name, possibly qualified (`threading.Thread`), or a union of type
names (`Integer | Null`). `Any` allows every type, a union containing `Any`
is `Any`. The compiler only checks the syntax of hints: they are not part of
the bytecode and not checked at runtime. IDEs use them for their type
analysis.

### Native Functions

With the new Tscript implementation the `native` keyword is
introduced. It allows to define functions that are implemented
and executed by the underlying execution engine (here: Java). <p>

example.tscript:
```javascript
native function greet(name = "world");

greet("Tscript"); # prints: hello Tscript!
```

NativeGreet.java:
```java
public class NativeGreet extends NativeFunction {

    public String getName() {
        return "greet";
    }

    public TObject evaluate(Environment env, List<TObject> arguments) {
        String name = TNIUtils.toString(env, arguments.get(0));
        if (name == null) return null; // error occurred
        env.getCurrentThread().getVM().getOut().println("hello " + name + "!");
        return Null.INSTANCE;
    }
}
```

The parameters are declared in Tscript, like for every other function; the Java
implementation receives the arguments in the declared order. The same holds for the
builtins (`print`, `String.find`, ...), which are declared in the
[prelude](src/main/resources/tscript/prelude.tscript).
The implementation is registered in the project file with `native com.example.NativeGreet`.
See [How to write Native Functions](hotwo/writing_native_functions.md) for the details.

Native Functions can also be defined in classes.
```javascript
class A {
    public: native function greet(name = "world");
}
```

### Native Classes

Whole classes can be implemented in Java: a `native class` declares its native
constructor, native fields (`native var`) and native methods, which are
provided by the Java implementation. Native classes can also have non-native
methods and fields, and non-native classes can extend them:
```javascript
native class Counter {
public:
    native constructor(start = 0);
    native var count;
    native function increment(by = 1);

    function twice() { increment(); increment(); }
}

class NamedCounter : Counter {
public:
    var name;
    constructor(name) : super(0) { this.name = name; }
}
```
A non-native constructor of a native class must call the native constructor
with `super(...)` (e.g. to check the arguments before). `native var` and
`native constructor` are only allowed in native classes, native methods in all
classes. Native classes can not extend other classes. The Java implementation
(a `NativeClass`) is registered in the project file like a native function,
see [How to write Native Functions](hotwo/writing_native_functions.md).
The `Thread`, `Lock`, `net.Listener` and `net.Socket` classes of the tdk are native classes.

### const Keyword
In Tscript the `const` keyword is now supported.
It prevents variables from getting reassigned.
Every constant must be initialized immediately.

```javascript
var x = 1;
x = 2; # OK

const y = 2;
y = 3; # ERROR

const z; # ERROR constant is not initialized
```

Constants that are defined in classes are checked at runtime.
```javascript
class A {
    public: const x = 3;
}

var a = A();
a.x = 4; # ERROR at runtime
```


### Imports
Tscript now supports the `import` keyword, allowing the usage of other files.<p>
utils.tscript
```javascript
function hello(name="") {
    print("hello " + name);
}
```
main.tscript
```javascript
import utils;
import utils.hello; # This is also possible!

utils.hello("you!");
hello("again!");
```

You also may use the keyword `from` to specify your import.
```javascript
from utils import hello;

hello("there");
```
Several names of a module are imported with a comma separated list:
```javascript
from utils import hello, goodbye;
```

It's important to note that an import of a module, which is
not imported yet, triggers the main function of that imported module
for initialization, similar to Python.

A module is named after its file (in a project: after its path in the source directory,
see [Modules are named after their path](#modules-are-named-after-their-path)).
Modules are always imported and run by their module name.<p>

Imports are resolved dynamically at runtime.

### Custom Main Function

If you do want to have a specified main function you can simply define your own.
```javascript
function __main__(){
    print("hi");
}
```
This is equivalent to
```javascript
print("hi");
```
Keep in mind that there can only be one main function per module.

### Based Integers

Integers can now be written in binary, octal and hexadecimal format:
```javascript
var decimal = 8;
var binary = 0b1000; # equal to 8
var octal = 0o10; # equal to 8
var hex = 0xF; # equal to 15
```

### Shift Operators

With the new Integer representation also come the new shift operators:
```javascript
print(1 << 1);    # prints: 2
print(4 >> 1);    # prints: 2
print(-8 >> 1);   # prints: -4 (keeps the sign)
print(-8 >>> 1);  # prints: 2147483644 (fills with zeros)
```
All of them also exist as assignments: `x <<= 1;`, `x >>= 1;`, `x >>>= 1;`.


### Qualified Function Names

A function is printed and shown in stack traces with the namespaces, classes and functions it is
declared in, e.g. `<Function N.C.m>`, `<Function outer.inner>`, `<Function math.sin>` or
`<Function Array.push>`. An anonymous function is named after its line: `anonymous:12` on the top
level, `outer.anonymous:12` inside the function `outer` (a second one in the same line is
`anonymous:12#2`). The reference implementation prints only the name (`<Function m>`).


### JIT Compiler

The virtual machine now contains a tracing just-in-time compiler. Frequently executed
functions and loops are recorded, optimized (e.g. type specialization, inlining,
removal of temporary objects, tail recursion to loops) and compiled to JVM bytecode,
which makes hot code several times faster than in the interpreter.
The JIT does not change the behaviour of a program: if an assumption of the compiled code
does not hold any more, execution simply continues in the interpreter.

The JIT is enabled by default and can be disabled in the project file:
```
jit off
```

See [JIT Compiler](docs/jit_compiler.md) for how it works, its configuration and benchmarks.


### Modules are named after their path

There is no `module <name>;` declaration (any more). In a project, a module is named after its
path in the source directory (`src` of the `tscript.toml`), the same as in the
[library roots](hotwo/library_roots.md):

```
src/
  main.tscript                module main            import main;
  games/
    tetris.tscript            module games.tetris    import games.tetris;
    __init__.tscript          module games           import games;     (the package games)
```

A folder is a package; its own module is the file `__init__.tscript`. A file outside of a project
(or whose path is no module name: letters, digits and `_`, not starting with a digit, no keyword)
is named after the file: `main.tscript` is the module `main`.

Module declarations were removed: a file that still starts with `module <name>;` does not compile
(`module declarations were removed: a module is named after its path in the source directory
(src/games/tetris.tscript is the module games.tetris); remove this line`). The IntelliJ plugin
offers a quick fix that removes the line. `module` stays a reserved word.


### Standalone Programs

A program can be exported with the IntelliJ plugin (*Tools | Export Tscript Program as Runnable
JAR*) into a JAR that contains the Tscript runtime and runs with `java -jar program.jar`
(the counterpart of the standalone HTML export of the reference implementation).


## Compatibility with the reference implementation

Apart from the extensions above, programs behave as in the
[reference implementation](https://github.com/TGlas/tscript):

- the operator precedences: `-2^2 == -4`, `not a == b` is `not (a == b)`, `and` binds stronger
  than `or`/`xor`, and `a+1:b` is the range `(a+1):b`
- `//` and `%` round towards minus infinity (`-7 // 2 == -4`, `-7 % 3 == 2`), `2^-1 == 0.5`,
  numbers compare by value (`1 == 1.0`), strings and arrays are ordered lexicographically
- values are printed in the same format (`[1,2]`, `{a:1}`, `1.5`, `<Function f>`, `<Type Integer>`)
- `use a.b, c as d, namespace e;`, `from x use b;` and `include "file";`
- a method called through `this` (`this.m()`) is the one of the most derived class (an override
  in a subclass, like a virtual call in Java); a bare `m()` calls the method of the class it is
  written in, unless it is abstract. Private methods of subclasses do not override. Fields are not
  dispatched: `this.x` is the field of the class the code is written in (the reference implementation
  reads a field of the same name of a subclass)
- members that are not accessible are skipped when a member is looked up: `obj.who()` calls the
  public `who` of a superclass if the class of `obj` declares a private `who`
- static members can be used through an instance (`a.s`, `a.sf()`, `a.s = 5`)
- a class declared in a class belongs to the class, not to its instances: `A.B()` creates an
  instance of the nested class `B`, which uses the static members of `A` (also private ones)
- a namespace can be declared more than once in the same scope; its members are merged
- a block can declare a variable with the name of a variable outside of it (`var a = 1; { var a = 2; }`),
  but not with the name of a parameter of its function
- a namespace can contain statements (`namespace N { for var i in 0:3 do print(i); }`); they run
  with the initializers when the namespace is initialized, which is before the statements of the
  program (as the namespace itself)
- a variable can not be used above its declaration (`print(a); var a = 3;` and `var a = a;` are
  compile errors; in a block, such a use is the variable outside of the block); functions, classes
  and namespaces can be used above their declaration, and a function called before a variable
  is declared sees `null`
- the values a lambda captures (`function[c]() {...}`) are local variables of each call: they can
  be assigned, but every call starts again with the captured value
- an Array or Dictionary default value of a parameter is a new copy in every call
  (`function f(a = []) { a.push(1); return a; }` returns `[1]` every time)
- in a lambda, `this` is the lambda itself: `this.x` in a lambda declared in a method is looked
  up in the lambda (a runtime error), not in the object of the method
- `for x in ...` assigns to an existing variable `x` (`for var x in ...` declares it)
- an assignment is a statement: it can not be chained (`x = y = 1;`) or used as a value
- operands are evaluated from left to right: the arguments of a call, the items of Array and
  Dictionary literals (each key before its value), both sides of an operator, and the
  container before the key in `a[k]`; a called expression is evaluated before the arguments
  (`obj().m(f())` calls `obj` before `f`)
- an assignment evaluates the value first, then the parts of the target: `a[f()] = g()` and
  `f().x = g()` call `g` before `f`; the target of a compound assignment is evaluated once
  (`a[f()] += 1` calls `f` once)
- the builtin namespaces `math`, `turtle`, `canvas` (with `Bitmap` and the canvas events) and
  `audio`, and the builtins `terminate`, `load`, `save`, `exists`, `listKeys`, `Array.slice` and
  `Dictionary.merge`; `save`/`load` store values in `storage.json` of `TSCRIPT_HOME` (`~/.tscript`)
- `Array.sort()` orders like the operator `<` (numbers, strings and arrays); a comparator may
  return any number
- the optional style checks (`checkstyle on` in the project file)

`scripts/reference-tests/run.sh` runs the test programs of the reference implementation
against this implementation and writes a report of the differences.
