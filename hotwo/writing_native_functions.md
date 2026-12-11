
# How to write Native Functions

Sometimes it is not possible to do certain tasks in Tscript itself
but only in its underlying implementation language. Functions that do so we call
'native'. Functions that are not native we call 'virtual'.
In Tscript it is possible to call native Functions.<p>

In this Section it is shown how to implement native functions,
by looking at the example of a `greet` function.

Note that common functions like `print` are already built into the VM
and do not need to be declared or registered. They are declared in the
[prelude](../src/main/resources/tscript/prelude.tscript), the same way as described here.


### Step 1: Define the native function in Tscript

The first step is to tell the tscript compiler that a specific
function is native, together with its parameters:
```javascript
native function greet(name = "world");
```

The parameters and their default values are always declared in Tscript, exactly
like for any other function, and the parameter list is required (write `()` for none).
Callers can use positional and named arguments (`greet(name = "you")`) as usual.

Native functions can also be declared inside classes, for example to implement an abstract method:
```javascript
class A {
    public: native function greet(name = "world");
}
```


### Step 2: Define the native implementation

Every native implementation is encapsulated in a java class, that inherits
`com.tscript.runtime.tni.NativeFunction`. For example:

```java
package com.example;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.Null;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public class NativeGreet extends NativeFunction {

    @Override
    public String getName() {
        // the name of the declaration this class implements,
        // also shown at runtime, e.g. prints: Function<greet>
        return "greet";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        // the arguments in the order of the Tscript declaration,
        // default values are already filled in: arguments.get(0) is 'name'
        String name = TNIUtils.toString(env, arguments.get(0));
        if (name == null) return null; // error occurred
        env.getCurrentThread().getVM().getOut().println("hello " + name + "!");
        return Null.INSTANCE;
    }
}
```

The implementation does not declare any parameters: the runtime binds it to the
declaration when the declaration is loaded, so `arguments` always has exactly one
entry per declared parameter, in the declared order, even when the call used named
arguments in another order.

Returning `null` from `evaluate` signals that an error occurred. Errors are reported with
`env.reportRuntimeError("message")` (followed by `return null;`) and can be caught
in Tscript like any other error.

The class must have a public no-argument constructor and must be on the classpath of the VM.

### Step 3: Register the Native Implementation

After defining the native implementation we have to register it for the module that declares
it, with a `NativeModule`:
```java
package com.example;

import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeRegistry;

public final class GreetNatives implements NativeModule {
    public String module() { return "main"; }   // the module with 'native function greet'
    public void register(NativeRegistry registry) { registry.function(new NativeGreet()); }
}
```
The jar with the classes names it in `META-INF/services/com.tscript.runtime.tni.NativeModule`
(one line: `com.example.GreetNatives`) and is listed in the `tscript.toml`:
```toml
[package]
natives = ["libs/greet.jar"]
```
(In a project file of the former format (`.tsrt`), a native is registered by its class on the
classpath of the VM: `native com.example.NativeGreet`.)

### Step 4: Done!

After these three steps you should be able to call your native function
from the tscript side:
```javascript
greet("Tscript"); # prints: hello Tscript!
greet();          # prints: hello world!
```


### Important
Natives registered by `native` lines of former `.tsrt` files work purely <b>by name</b>. This means
defining two different native functions with the same name won't work, not even across included
project files. Natives of a `NativeModule` belong to their module.

Packages of the library roots ship their natives in jars instead, registered by a
`NativeModule` service and scoped to the package, so no project file is needed and two packages
may use the same names. See [library roots](library_roots.md#packages-with-natives).


## Native Classes

A class can be implemented in Java as a whole. The Tscript declaration names
the native constructor, the native fields and the native methods; it may also
contain non-native members:
```javascript
native class Counter {
public:
    native constructor(start = 0);
    native var count;
    native function increment(by = 1);

    function twice() { increment(); increment(); }
}
```

The Java implementation extends `com.tscript.runtime.tni.NativeClass`. Its
`construct` method is the native constructor: it creates the instance, an object
implementing `com.tscript.runtime.tni.NativeObject`, and defines the native fields
and native methods of the instance. The parameters of the native constructor and
of the native methods are taken from the Tscript declaration, like for native
functions:
```java
public class CounterClass extends NativeClass {

    public String getName() {
        return "Counter"; // the name of the Tscript class
    }

    public NativeObject construct(Environment env, List<TObject> arguments) {
        return new Counter(((TInteger) arguments.get(0)).getValue());
    }
}

public class Counter implements NativeObject {

    private final Members members = new Members();

    Counter(int start) {
        members.defineField("count", new TInteger(start));
        members.defineMethod(new NativeFunction() {
            public String getName() { return "increment"; }
            public TObject evaluate(Environment env, List<TObject> arguments) {
                int count = ((TInteger) members.getField("count")).getValue();
                int by = ((TInteger) arguments.get(0)).getValue();
                members.setField("count", new TInteger(count + by));
                return Null.INSTANCE;
            }
        });
    }

    public Members nativeMembers() {
        return members;
    }
}
```
The implementation is registered with `native com.example.CounterClass`. The
runtime gives the native members the visibility of their declaration, adds the
non-native members to the instance and reports an error if the implementation
does not define a declared native field or method. Static native methods of
native classes are native functions (registered by their name), their owner is
the class.
