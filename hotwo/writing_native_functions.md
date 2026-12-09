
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

After defining the native implementation we have to register it.
To do so we navigate to the `project.tsrt` file.
Here we add the line `native com.example.NativeGreet`.
Note that the fully qualified name with the dotted notation is required.

### Step 4: Done!

After these three steps you should be able to call your native function
from the tscript side:
```javascript
greet("Tscript"); # prints: hello Tscript!
greet();          # prints: hello world!
```


### Important
The native api purely works <b>by name</b>. This means defining two different
native functions with the same name won't work, not even across included project files.
