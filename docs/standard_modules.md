# Standard modules

Tscript comes with a set of standard modules, the *tdk* (`tdk/` in this repository).
They are packed into the runtime, so every project can import them without
declaring anything in `tscript.toml`:

```
import strings;
from collections import Stack;

print(strings.padStart("7", 3, "0"));   # 007
```

Every function and class of the tdk has a doc string (`#* ... *#`), which the IntelliJ
plugin shows in its quick documentation (Ctrl+Q / F1). This page gives an overview of
the modules.

| Module | Contents |
|---|---|
| [`arrays`](#arrays) | Functions on Arrays: `map`, `filter`, `reduce`, `sorted`, `zip`, `groupBy`, ... |
| [`bits`](#bits) | The `Bits` class: bit manipulation on 32-bit Integers |
| [`collections`](#collections) | `Stack`, `Queue`, `Set`, `PriorityQueue`, `Counter` |
| [`files`](#files) | Reading and writing files, directories and paths |
| [`java`](#java) | The bridge to Java classes and objects |
| [`json`](#json) | Converting values to JSON and back |
| [`net`](#net) | TCP `Server` and `Client` |
| [`numbers`](#numbers) | `gcd`, `isPrime`, `factorial`, `format`, `toBase`, ... |
| [`random`](#random) | Random numbers, seeded `Random` generators, shuffling, sampling |
| [`regex`](#regex) | Regular expressions |
| [`strings`](#strings) | Functions on Strings: `trim`, `padStart`, `format`, `isDigit`, ... |
| [`system`](#system) | Environment variables, system properties, running commands |
| [`testing`](#testing) | Assertions and a small test runner |
| [`threading`](#threading) | `Thread`, `Lock` and `sleep` |
| [`time`](#time) | The `Date` class, durations, `Stopwatch`, `measure` |
| [`typing`](#typing) | Type checks at run time |

A few notes that hold for all modules:

- A module is imported as a whole (`import json;`) or one name at a time
  (`from json import parse;`, one `from` import per name).
- Functions that work on values return new values and leave their arguments unchanged,
  except where the name says otherwise (`arrays.swap`, `random.shuffle`, the `push`/`pop`
  methods of the collections).
- Errors are thrown as Strings and can be caught with `try ... catch`.

---

## arrays

Functions on Arrays, in addition to the methods of `Array` (`size`, `push`, `pop`, `insert`,
`remove`, `sort`, `keys`, ...).

```
import arrays;

var numbers = arrays.range(1, 6);                              # [1,2,3,4,5]
print(arrays.map(numbers, function(x) { return x * x; }));     # [1,4,9,16,25]
print(arrays.filter(numbers, function(x) { return x % 2 == 0; }));  # [2,4]
print(arrays.sum(numbers));                                    # 15
print(arrays.sortBy(["ccc", "a", "bb"], function(s) { return s.size(); }));  # [a,bb,ccc]
```

| Function | Description |
|---|---|
| `range(start, end, step=1)` | The numbers from `start` up to (excluding) `end` |
| `generate(size, fn)` | `[fn(0), fn(1), ...]` |
| `map`, `filter`, `reduce(array, fn, initial=null)` | The usual higher-order functions |
| `forEach`, `forEachIndexed` | Call a function for every element (with its index) |
| `any`, `all`, `count`, `find`, `findIndex` | Tests with a predicate |
| `indexOf`, `contains` | Search for a value |
| `sum`, `product`, `average`, `min(array, key=null)`, `max(array, key=null)` | Aggregates |
| `sorted(array, comparator=null)`, `sortBy(array, key)`, `compare(a, b)`, `reversed` | Ordering |
| `unique`, `flatten`, `zip`, `enumerate`, `chunk`, `groupBy` | Restructuring |
| `take`, `drop`, `first`, `last` | Parts of an Array |
| `swap(array, i, j)` | Swaps two elements in place |

## bits

The `Bits` class wraps a 32-bit Integer. Its operations return new `Bits` objects.

```
from bits import Bits;

var b = Bits(5);
print(b.setBit(1).getValue());   # 7
print(b.getBit(2));              # 1
print(Bits.parseInt("1010"));    # 10
print(Bits(-1).getUnsigned());   # 4294967295
```

Methods: `getValue`, `getUnsigned`, `equals`, `clear`, `shiftLeft`, `shiftRight`, `add`, `sub`,
`NOT`, `AND`, `OR`, `XOR`, `lsb`, `lsbFlip`, `getBit`, `setBit`, `setBits`, `removeBit`,
`flipBit`, `bitSet`, `lastBitIndex`; static `allSet` and `parseInt`.

The language itself has the bitwise operators `and`, `or`, `xor`, `not`, `<<` and `>>` on
Integers. There is no `>>>`: use `(x >> n) and mask`.

## collections

```
from collections import Counter;
from collections import Queue;

var words = Counter();
for var w in "a b a c a b".split(" ") do words.add(w);
print(words.mostCommon(2));   # [[a,3],[b,2]]

var queue = Queue();
queue.push("first"); queue.push("second");
print(queue.pop());           # first
```

| Class | Methods |
|---|---|
| `Stack()` | `push`, `pop`, `peek`, `size`, `isEmpty`, `clear`, `toArray` |
| `Queue()` | `push`, `pop`, `peek`, `size`, `isEmpty`, `clear`, `toArray` |
| `Set(elements=[])` | `add`, `remove`, `contains`, `size`, `isEmpty`, `clear`, `toArray`, `union`, `intersection`, `difference`, `isSubsetOf`, `equals` |
| `PriorityQueue(comparator=null)` | `push`, `pop` (smallest first), `peek`, `size`, `isEmpty`, `clear` |
| `Counter(values=[])` | `add(value, times=1)`, `get`, `values`, `total`, `mostCommon(n=null)`, `toDictionary` |

## files

Paths are Strings.

```
import files;

var path = files.join(files.temporaryDirectory(), "notes.txt");
files.writeText(path, "first line\n");
files.appendText(path, "second line\n");
print(files.readLines(path));   # [first line,second line]
print(files.extension(path));   # txt
files.delete(path);
```

| Function | Description |
|---|---|
| `readText`, `readLines` | Read a file |
| `writeText`, `appendText`, `writeLines` | Write a file (created if missing) |
| `exists`, `isFile`, `isDirectory`, `size`, `modified` | Information about a path |
| `list(path=".")` | The names in a directory, sorted |
| `createDirectory` (with parents), `delete`, `deleteTree` | Create and delete |
| `copy(source, target)`, `move(source, target)` | Copy and move (replacing the target) |
| `join`, `absolute`, `name`, `parent`, `extension` | Path handling |
| `workingDirectory`, `temporaryDirectory` | Well-known directories |

## java

Loads Java classes. Calling a loaded class creates a Java object; its public methods and
fields are used like those of Tscript objects. Integers, Reals, Booleans, Strings, `null`
and Arrays are converted between Tscript and Java.

```
import java;

var StringBuilder = java.loadClass("java.lang.StringBuilder");
var sb = StringBuilder();
sb.append("Hello, ").append("Java");
print(sb.toString());   # Hello, Java
```

| Function | Description |
|---|---|
| `loadClass(name)` | The Java class with the fully qualified name |
| `dropClass(classOrName)` | Releases a loaded class |
| `isJavaType(value)` | Whether the value is a loaded Java class |
| `toJavaString(value)` | The value as a Java String object, e.g. to call `String.matches` |

Most other modules (`files`, `net`, `regex`, `system`, ...) are built on this bridge.

## json

```
import json;

var text = json.stringify({"name": "Ada", "languages": ["Tscript", "Java"]});
print(text);                          # {"name":"Ada","languages":["Tscript","Java"]}
print(json.parse(text)["name"]);      # Ada
print(json.stringify([1, 2], 2));     # indented with 2 spaces
```

`stringify(value, indent=null)` converts `null`, Booleans, Integers, Reals, Strings, Arrays and
Dictionaries. `parse(text)` throws an error with the position of invalid JSON. Whole numbers
that fit into 32 bits become Integers, other numbers Reals.

## net

A TCP server that answers messages, and a client that sends them.

```
import net;

var server = net.Server(8080, function(request) {
    request.respond("hello " + request.message);
});
server.start(true);   # in the background

print(net.Client("localhost", 8080).request("you"));   # hello you
server.stop();
```

| Class | Members |
|---|---|
| `Server(port, handler)` | `start(inBackground=false)`, `stop`, `isRunning`, `port` |
| `Request` (passed to the handler) | `message`, `address()`, `respond(msg)` |
| `Client(host, port)` | `connect`, `isConnected`, `send`, `receive`, `request(msg)`, `close` |

An error in the handler is printed and the server goes on with the next connection.

## numbers

```
import numbers;

print(numbers.gcd(12, 18));         # 6
print(numbers.isPrime(97));         # true
print(numbers.factorize(60));       # [2,2,3,5]
print(numbers.format(3.14159, 2));  # 3.14
print(numbers.toBase(255, 16));     # ff
```

`gcd`, `lcm`, `clamp`, `isPrime`, `primes(limit)`, `factorize`, `factorial`, `binomial`,
`fibonacci`, `isEven`, `isOdd`, `roundTo(x, decimals=0)`, `format(x, decimals=2)`,
`toBase(n, base)`, `fromBase(text, base)`. `factorial` and `binomial` return Reals when the
result does not fit into an Integer.

## random

```
import random;
from random import Random;

print(random.integer(1, 6));             # a die roll
print(random.choice(["a", "b", "c"]));
var r = Random(42);                       # reproducible
print(r.shuffle([1, 2, 3, 4]));
```

The module functions use a shared generator; `Random(seed=null)` creates one with its own
seed. Both offer `next`, `integer(min, max)` (inclusive), `real(min=0.0, max=1.0)`,
`chance(p=0.5)`, `choice`, `shuffle` (in place, returns the array), `sample(array, k)`,
`gaussian(mean=0.0, deviation=1.0)` and `string(length, alphabet=...)`; `Random` also has
`setSeed`.

## regex

Regular expressions with the syntax of Java's `java.util.regex`. A backslash in a Tscript
string is written as `\\`.

```
import regex;

print(regex.matches("2026-12-12", "\\d{4}-\\d{2}-\\d{2}"));   # true
var date = regex.compile("(?<year>\\d{4})-(?<month>\\d{2})");
var m = date.search("on 2026-12-12");
print(m.group("year") + " " + m.start());                    # 2026 3
print(regex.replace("a1b22", "\\d+", "#"));                  # a#b#
```

| | |
|---|---|
| Functions | `compile(pattern, flags=0)`, `matches`, `find`, `search`, `findAll`, `replace`, `split`, `escape` |
| Flags | `IGNORE_CASE`, `MULTILINE`, `DOTALL` (combine with `or`) |
| `Pattern` | `pattern`, `matches` (whole string), `find`, `fullMatch`, `search(str, start=0)`, `findAll`, `replace(str, replacement, count=null)`, `replaceWith(str, fn)`, `split` |
| `Match` | `group(index or name)`, `groups`, `namedGroups`, `start`, `end` |

## strings

```
import strings;

print(strings.trim("  hi  "));                           # hi
print(strings.format("{0} + {0} = {1}", [2, 4]));        # 2 + 2 = 4
print(strings.format("Hello {name}!", {"name": "Ada"})); # Hello Ada!
print(strings.title("hello tscript"));                   # Hello Tscript
```

| | |
|---|---|
| Constants | `WHITESPACE`, `DIGITS`, `LOWERCASE`, `UPPERCASE` |
| Trimming and padding | `trim`, `trimStart`, `trimEnd`, `padStart`, `padEnd`, `center` |
| Searching | `startsWith`, `endsWith`, `contains`, `count` |
| Transforming | `repeat`, `reverse`, `capitalize`, `title`, `replaceAll`, `format` |
| Splitting | `lines`, `words` |
| Classifying | `isBlank`, `isWhitespace`, `isDigit`, `isLetter`, `isAlphanumeric`, `isUpperCase`, `isLowerCase`, `isNumber`, `consistsOf` |
| Characters and ordering | `codeOf`, `codes`, `compare`, `compareIgnoreCase` |

## system

```
import system;

print(system.platform());                     # linux, windows or mac
print(system.env("HOME", "unknown"));
var result = system.execute(["git", "--version"]);
print(result["exitCode"]);                    # 0
print(result["output"]);
```

`env(name, fallback=null)`, `environment()`, `property(name, fallback=null)`, `platform()`,
`user()`, `home()`, `processors()`, `lineSeparator()`, and
`execute(command, directory=null)`, which runs a command (an Array of the program and its
arguments) and returns a Dictionary with `exitCode` and `output`.

## testing

```
import testing;

testing.run({
    "addition": function() { testing.assertEqual(1 + 1, 2); },
    "division by zero": function() {
        testing.assertThrows(function() { return 1 // 0; });
    }
});
```

Assertions: `assertTrue`, `assertFalse`, `assertEqual`, `assertNotEqual`,
`assertClose(actual, expected, tolerance)`, `assertNull`, `assertNotNull`,
`assertThrows(fn)` (returns the exception), `fail`. Each takes an optional message.
`run(tests, quiet=false)` runs a Dictionary of named test functions, prints the results
and returns the number of failed tests.

## threading

```
from threading import Thread;
from threading import Lock;

var lock = Lock();
var count = 0;
var workers = [];
for 0:4 do {
    var t = Thread(function[lock]() {
        for 0:1000 do lock.synchronized(function() { count += 1; });
    });
    t.start();
    workers.push(t);
}
for var t in workers do t.join();
print(count);   # 4000
```

| | |
|---|---|
| `Thread(runnable, daemon=false)` | `start`, `stop`, `join(timeout=null)` (returns whether the thread ended), `isAlive`, `name`, `id`; static `currentThread` |
| `Lock()` | `lock`, `tryLock`, `unlock`, `isLocked`, `synchronized(fn)` (runs `fn` holding the lock) |
| `sleep(milliseconds)` | Pauses the current thread |

## time

```
import time;

var today = time.now();
print(today);                                  # 2026-12-12T14:55:00.000
print(today.format("dd.MM.yyyy"));             # 12.12.2026
print(time.Date.of(2000, 2, 29).weekdayName()); # Tuesday
print(today.plus(time.days(7)).day());
print(time.measure(function() { time.sleep(50); }));  # about 50
```

Times are milliseconds since 1970-01-01 00:00 UTC, as returned by the builtin `time()`.

| | |
|---|---|
| `Date(time=null, local=false)`, `Date.of(year, month, day, ...)`, `Date.parse(text)` | Create dates (UTC, or the local time zone) |
| Fields | `timestamp`, `year`, `month`, `day`, `hour`, `minute`, `second`, `millisecond`, `weekday` (1 = Monday), `weekdayName`, `monthName`, `dayOfYear`, `isLeapYear` |
| Arithmetic | `plus(ms)`, `plusMonths`, `plusYears`, `until(other)`, `startOfDay` |
| Comparison | `isBefore`, `isAfter`, `equals`, `compare` |
| Formatting | `format(pattern)` with `yyyy`, `MM`, `M`, `MMMM`, `dd`, `d`, `EEEE`, `HH`, `H`, `mm`, `ss`, `SSS` and `'quoted text'`; printing gives ISO 8601 |
| Functions | `now(local=false)`, `today`, `isLeap`, `daysInMonth`, `seconds`, `minutes`, `hours`, `days`, `sleep`, `measure(fn)` |
| `Stopwatch()` | `start`, `stop`, `reset`, `isRunning`, `elapsed` |

## typing

`requireType(value, type)` throws an error if the value is not of the type:

```
import typing;

typing.requireType(42, Integer);     # fine
typing.requireType("42", Integer);   # throws: type mismatch
```

For simple checks, parameters can also carry type hints: `function f(x: Integer) { ... }`.
