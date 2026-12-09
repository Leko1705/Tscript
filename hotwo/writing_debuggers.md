# How to write a Debugger

In this section it is shown how one can write and attach their own custom debugger.

### Step 1: Define the Debugger

Implement `com.tscript.runtime.debugger.Debugger`. Only `onStop` is required; `onStart` and
`onExit` are optional:
```java
import com.tscript.runtime.debugger.*;

public class MyDebugger implements Debugger {

    @Override
    public void onStart(DebugSession session) {
        // called before the program runs: set breakpoints, or call session.pause()
        session.addBreakPoint(BreakPoint.of("main", 12));
    }

    @Override
    public void onStop(StopEvent event, DebugSession session) {
        // the program stopped: event.reason() is BREAKPOINT, STEP, PAUSE or ERROR
        for (DebugSession.FrameInfo frame : session.getFrames(event.threadId())) {
            System.out.println(frame.name() + " at line " + frame.line());
        }
        session.stepOver(event.threadId()); // or resume(), stepInto(...), stepOut(...), terminate()
    }

    @Override
    public void onExit(int exitCode) {
        // the program ended
    }
}
```

`onStop` is called on a thread of its own: it may return at once and continue the program
later (from a UI, a socket, ...). While stopped, every thread of the program is suspended and
the `DebugSession` can inspect it:

- `getThreads()`, `getFrames(threadId)`: the threads and their frames (frame `0` is the top)
- `getVariables(threadId, frame)`: `this` or the closure variables, the locals visible at the
  current line and the module
- `getChildren(valueId)`: the elements, entries or fields of a value, loaded on demand
- `evaluate(threadId, frame, expression)`: evaluates a Tscript expression in the scope of a frame
- `setVariable(...)`, `setChild(...)`: assign the value of an expression

Breakpoints, `pause()` and `terminate()` work at any time. A breakpoint is located by a module
name or a source file path, and may have a condition: `BreakPoint.of("main", 12, "i > 3")`.

A ready-to-use command line debugger is provided by `com.tscript.runtime.debugger.ConsoleDebugger`.


### Step 2: Attach the Debugger

To run the Virtual Machine with your custom debugger you have to attach it
<b>before</b> the VM is started:
```java
TscriptVM vm = ...;
vm.setDebugger(new MyDebugger());
```

While a debugger is attached, the code is executed by the bytecode interpreter only;
the [JIT compiler](../docs/jit_compiler.md) does not compile anything.
The bytecode has to be compiled with debug information (bytecode version 0.4 or newer), which
the compiler always emits.


### Alternative: Using Project Files

In order to attach a debugger to a running project use:
```java
ProjectFileRunner.runDebugTscriptProject(projectFile, new MyDebugger(), new HashSet<>());
```

From the command line, a project can be run with the `ConsoleDebugger` attached
by passing the `-d` flag:
```shell
tscript -p project.tsrt -d
```


### Debugging from another process

`com.tscript.runtime.debugger.remote.SocketDebugger` lets another process control the program
over a local socket (line based JSON, see `Protocol`):
```shell
tscript -p project.tsrt --debug-port 5005
```
The program waits (up to `--debug-timeout` seconds, default 60) for a client to connect.
`DebugClient` is that client in Java: it implements `DebugSession` and reports the stops to
a `Debugger`:
```java
DebugClient client = DebugClient.connect(5005, 10_000, new MyDebugger());
client.addBreakPoint(BreakPoint.of("/path/to/main.tscript", 12));
client.run(); // starts the program
```
The IntelliJ plugin debugs Tscript programs this way.
