
# Welcome to Tscript!

(Teaching Script) Tscript is a dynamically typed programming language,
designed for teaching common programming concepts to newcomers and 
advanced programmers. This implementation is a re-implementation 
of the original implementation which can be found
<a href='https://github.com/TGlas/tscript'>here</a>.
Besides the original features this implementation supports a couple
of new features or feature changes.

## What's new?
A list of all new features can be found [here](whats%20new.md).

The virtual machine also contains a tracing [JIT compiler](docs/jit_compiler.md),
which makes frequently executed code several times faster than the interpreter.

## Getting Started

Requirements: a JDK (developed and tested with Java 21). Gradle is downloaded by the wrapper.

Set up a project as shown [here](hotwo/project_setup.md). You may use [exampleProject](exampleProject) as
a template.

Then run the project:

#### Using Gradle:

```shell
./gradlew run --args="run exampleProject"
```

The project file `exampleProject/tscript.toml` says what to compile and run; its paths are
relative to it (see [project setup](hotwo/project_setup.md)).

#### Installed:

Install the latest release (it brings its own Java runtime, nothing else is needed):

```shell
curl -fsSL https://github.com/Leko1705/Tscript/releases/latest/download/install.sh | sh
```

```powershell
irm https://github.com/Leko1705/Tscript/releases/latest/download/install.ps1 | iex
```

Then, in a new terminal:

```shell
cd exampleProject
tscript
```

This installs Tscript into `~/.tscript` and puts `tscript` on the `PATH` (see
[installing Tscript](hotwo/installing.md)). From a checkout of this repository,
`./gradlew installTscript` installs the current sources instead (with Java 21, which Gradle finds or
downloads, whichever Java runs Gradle) and
puts `tscript` on the `PATH` like the install scripts (`-PnoModifyPath` to leave it alone).

#### From Java Code:
```java
import com.tscript.projectfile.ProjectFile;
import com.tscript.projectfile.ProjectFileRunner;

public class Main {

    public static void main(String[] args) {
        ProjectFile projectFile = ProjectFile.parse(
                "./exampleProject/tscript.toml");
        int exitCode = ProjectFileRunner.runTscriptProject(projectFile);
        System.exit(exitCode);
    }

}
```

The behaviour follows the reference implementation; `scripts/reference-tests/run.sh` runs its
test programs against this implementation.

## Documentation

How to:
- [Set up a project](hotwo/project_setup.md)
- [Library roots, builtin modules and installing Tscript](hotwo/library_roots.md)
- [Install packages (`tscript install`) and publish them](hotwo/packages.md)
- [Use the compiler and VM from Java](hotwo/configure_compiler_and_vm.md)
- [Write native functions](hotwo/writing_native_functions.md)
- [Write a debugger](hotwo/writing_debuggers.md)

Internals:
- [Runtime specifications](docs/runtime_specifications.md)
- [Bytecode instruction set](docs/tscript_bytecode_instructions.md)
- [Object model](docs/object_model.md)
- [JIT compiler](docs/jit_compiler.md)

## Frequently Asked Questions

### Why are namespaces treated as Types?

Namespaces are generated as classes.
Consider the following namespace:

```javascript
namespace math {
    const E = 2.718281828459045;
    
    function abs(x) {
        if x > 0 then return x;
        else return -x;
    }
}
```

This namespace gets compiled like the following class:
```javascript
abstract class math {
    public:

    static const E = 2.718281828459045;

    static function abs(x) {
        if x > 0 then return x;
        else return -x;
    }
}
```

As we can see namespaces are transformed into abstract (non instantiable)
classes with only static members. Therefore `print(math);` prints `Type<math>`.<br>
The same concept of to-Type-conversion also applies to enums, where
the enum constants are static constants in that enum.
