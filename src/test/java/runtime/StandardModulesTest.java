package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.Map;

/** Runs the modules of the tdk (the builtin standard modules). */
public class StandardModulesTest {

    private static void assertPrints(String expected, String program) throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", program));
        Assertions.assertEquals(expected + "exit code: 0\n", output);
    }

    @Test
    public void arrays() throws IOException {
        assertPrints("[1,4,9,16,25]\n[2,4]\n15\n[a,bb,ccc]\n[[1,2],[3,4],[5]]\n[[1,a],[2,b]]\n", """

                import arrays;
                var numbers = arrays.range(1, 6);
                print(arrays.map(numbers, function(x) { return x * x; }));
                print(arrays.filter(numbers, function(x) { return x % 2 == 0; }));
                print(arrays.sum(numbers));
                print(arrays.sortBy(["ccc", "a", "bb"], function(s) { return s.size(); }));
                print(arrays.chunk(numbers, 2));
                print(arrays.zip([1, 2], ["a", "b"]));
                """);
    }

    @Test
    public void strings() throws IOException {
        assertPrints("hi\n007\n2 + 2 = 4\nHello Ada!\nHello Tscript\n3\ntrue\nfalse\n", """

                import strings;
                print(strings.trim("  hi  "));
                print(strings.padStart("7", 3, "0"));
                print(strings.format("{0} + {0} = {1}", [2, 4]));
                print(strings.format("Hello {name}!", {"name": "Ada"}));
                print(strings.title("hello tscript"));
                print(strings.count("banana", "a"));
                print(strings.isNumber("-1.5"));
                print(strings.isDigit("1a"));
                """);
    }

    @Test
    public void collections() throws IOException {
        assertPrints("1\n2\n3\n[[a,3],[b,2]]\nfirst\n3\n[2]\ntrue\n", """

                from collections import PriorityQueue;
                from collections import Counter;
                from collections import Queue;
                from collections import Stack;
                from collections import Set;
                var tasks = PriorityQueue();
                tasks.push(3); tasks.push(1); tasks.push(2);
                while not tasks.isEmpty() do print(tasks.pop());
                var words = Counter("a b a c a b".split(" "));
                print(words.mostCommon(2));
                var queue = Queue();
                queue.push("first"); queue.push("second");
                print(queue.pop());
                var stack = Stack([1, 2, 3]);
                print(stack.pop());
                print(Set([1, 2]).intersection(Set([2, 3])).toArray());
                print(Set([1, 2]).isSubsetOf(Set([2, 1, 3])));
                """);
    }

    @Test
    public void regex() throws IOException {
        assertPrints("true\n2026 3\na#b#\n[a,b,c]\n[1,22]\nA1B22\n", """

                import regex;
                print(regex.matches("2026-12-12", "\\\\d{4}-\\\\d{2}-\\\\d{2}"));
                var date = regex.compile("(?<year>\\\\d{4})-(?<month>\\\\d{2})");
                var m = date.search("on 2026-12-12");
                print(m.group("year") + " " + m.start());
                print(regex.replace("a1b22", "\\\\d+", "#"));
                print(regex.split("a, b,c", ",\\\\s*"));
                print(regex.findAll("a1b22", "\\\\d+"));
                print(regex.compile("[a-z]").replaceWith("a1b22", function(m) { return m.group().toUpperCase(); }));
                """);
    }

    @Test
    public void json() throws IOException {
        assertPrints("{\"name\":\"Ada\",\"list\":[1,2.5,true,null,\"a\\\"b\"]}\nAda\n2.5\na\"b\ncaught\n", """

                import json;
                var text = json.stringify({"name": "Ada", "list": [1, 2.5, true, null, "a\\"b"]});
                print(text);
                var value = json.parse(text);
                print(value["name"]);
                print(value["list"][1]);
                print(value["list"][4]);
                try json.parse("{\\"a\\": }"); catch var e do print("caught");
                """);
    }

    @Test
    public void numbers() throws IOException {
        assertPrints("6\ntrue\n[2,2,3,5]\n3.14\nff\n255\n6227020800\n", """

                import numbers;
                print(numbers.gcd(12, 18));
                print(numbers.isPrime(97));
                print(numbers.factorize(60));
                print(numbers.format(3.14159, 2));
                print(numbers.toBase(255, 16));
                print(numbers.fromBase("ff", 16));
                print(numbers.factorial(13));
                """);
    }

    @Test
    public void randomGeneratorsWithTheSameSeedAreReproducible() throws IOException {
        assertPrints("true\ntrue\ntrue\n", """

                from random import Random;
                import random;
                var a = Random(42);
                var b = Random(42);
                var same = true;
                for 0:100 do if a.integer(1, 6) != b.integer(1, 6) then same = false;
                print(same);
                var inRange = true;
                for 0:1000 do {
                    var x = random.integer(1, 6);
                    if x < 1 or x > 6 then inRange = false;
                }
                print(inRange);
                print(Random(7).shuffle([1, 2, 3, 4]).size() == 4);
                """);
    }

    @Test
    public void time() throws IOException {
        assertPrints("2000-02-29T00:00:00.000\n2\nTuesday\n60\n29.02.2000\n2000-03-31T00:00:00.000\n2001-02-28T00:00:00.000\n29\n3\n", """

                import time;
                var date = time.Date.of(2000, 2, 29);
                print(date);
                print(date.weekday());
                print(date.weekdayName());
                print(date.dayOfYear());
                print(date.format("dd.MM.yyyy"));
                print(time.Date.of(2000, 1, 31).plusMonths(2));
                print(date.plusYears(1));
                print(time.daysInMonth(2000, 2));
                print(time.Date(time.days(-1)).weekday());
                """);
    }

    @Test
    public void filesAndSystem() throws IOException {
        assertPrints("[first line,second line]\ntxt\n[notes.txt]\nfalse\n0\nhello\n", """

                import files;
                import system;
                var dir = files.join(files.temporaryDirectory(), "tscript-files-test-" + Integer(time()));
                files.createDirectory(dir);
                var path = files.join(dir, "notes.txt");
                files.writeText(path, "first line\\n");
                files.appendText(path, "second line\\n");
                print(files.readLines(path));
                print(files.extension(path));
                print(files.list(dir));
                files.deleteTree(dir);
                print(files.exists(dir));
                var result = system.execute(["java", "-version"]);
                print(result["exitCode"]);
                print(system.env("TSCRIPT_TEST_SURELY_UNSET", "hello"));
                """);
    }

    @Test
    public void testing() throws IOException {
        assertPrints("PASS  passes\nFAIL  fails: assertion failed: expected 3, got 2\n1 passed, 1 failed\n1\n", """

                import testing;
                print(testing.run({
                    "passes": function() { testing.assertEqual(1 + 1, 2); },
                    "fails": function() { testing.assertEqual(1 + 1, 3); }
                }));
                """);
    }

    @Test
    public void threadsAndLocks() throws IOException {
        assertPrints("4000\nfalse\ntrue\nfalse\n", """

                from threading import Thread;
                from threading import Lock;
                import threading;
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
                print(count);
                var sleeper = Thread(function() { threading.sleep(2000); }, true);
                sleeper.start();
                print(sleeper.join(50));
                print(sleeper.isAlive());
                print(lock.isLocked());
                """);
    }

    @Test
    public void aServerAnswersAClient() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        assertPrints("hello you\nhello again\ntrue\nfalse\n", """

                import net;
                var server = net.Server(PORT, function(request) {
                    request.respond("hello " + request.message);
                });
                server.start(true);
                print(net.Client("localhost", PORT).request("you"));
                print(net.Client("localhost", PORT).request("again"));
                print(server.isRunning());
                server.stop();
                print(server.isRunning());
                """.replace("PORT", String.valueOf(port)));
    }

    @Test
    public void regexEngineSupportsLookAroundBackReferencesLazinessAndFlags() throws IOException {
        assertPrints("[12,7]\n[a,c]\ntrue\ntrue\n<a>\n<a><b>\ntrue\n0\n[one,two]\ntrue\n[[12,34],5,7]\nsmith, john\n[a,b,c]\n1\\+1=2\\?\nregex: invalid pattern '(ab': missing ')' at position 3\nregex: invalid pattern 'a**': a quantifier can not follow a quantifier (group the repeated part instead) at position 2\n", """

                import regex;
                print(regex.findAll("price: $12, cost: $7", "(?<=\\\\$)\\\\d+"));
                print(regex.findAll("a1 b2 c3", "[a-z](?!2)"));
                print(regex.matches("abcabc", "(abc)\\\\1"));
                print(regex.matches("ab-ab", "(?<w>\\\\w+)-\\\\k<w>"));
                print(regex.search("<a><b>", "<.+?>").group());
                print(regex.search("<a><b>", "<.+>").group());
                print(regex.compile("HELLO", regex.IGNORE_CASE).matches("hello"));
                print(regex.findAll("one\\ntwo", "^\\\\w+$").size());
                print(regex.compile("^\\\\w+$", regex.MULTILINE).findAll("one\\ntwo"));
                print(regex.compile("a.b", regex.DOTALL).matches("a\\nb"));
                var m = regex.search("x 12-34", "(\\\\d+)-(\\\\d+)");
                print([m.groups(), m.start(2), m.end(2)]);
                print(regex.replace("john smith", "(\\\\w+) (\\\\w+)", "$2, $1"));
                print(regex.split("a1b2c", "\\\\d"));
                print(regex.escape("1+1=2?"));
                try regex.compile("(ab");
                catch var e do print(e);
                try regex.compile("a**");
                catch var e do print(e);
                """);
    }

    @Test
    public void stringsAndJsonHandleUnicodeInTscript() throws IOException {
        assertPrints("[65,8364,128512]\ntrue\ntrue\nfalse\n0\n\"tab\\tnew\\nline\\u0001\"\n8364\ntrue\n", """

                import strings;
                import json;
                print([strings.codeOf("A"), strings.codeOf("€"), strings.codeOf("😀")]);
                print(strings.isLetter("日本"));
                print(strings.isLetter("שלום"));
                print(strings.isLetter("a1"));
                print(strings.compareIgnoreCase("Apple", "apple"));
                print(json.stringify("tab\\tnew\\nline\\u0001"));
                print(strings.codeOf(json.parse("\\"\\\\u20AC\\"")));
                print(json.parse("\\"\\\\u20AC\\"") == "€");
                """);
    }

    @Test
    public void locksAreHeldByOneThread() throws IOException {
        assertPrints("true\ntrue\nfalse\nfalse\nthreading.Lock.unlock: the lock is not held by the current thread\n", """

                from threading import Lock;
                from threading import Thread;
                var lock = Lock();
                print(lock.tryLock());
                print(lock.isLocked());
                var other = Thread(function[lock]() { print(lock.tryLock()); });
                other.start();
                other.join();
                lock.unlock();
                print(lock.isLocked());
                try lock.unlock();
                catch var e do print(e);
                """);
    }

    @Test
    public void filesNatives() throws IOException {
        assertPrints("[file,3,directory,null]\n[[a.txt,sub],[c.txt]]\n[true,false,/x/z]\ntrue\ntrue\n", """

                import files;
                var dir = files.join(files.temporaryDirectory(), "tscript-native-test-" + Integer(time()));
                files.createDirectory(files.join(dir, "sub"));
                var path = files.join(dir, "a.txt");
                files.writeText(path, "abc");
                var info = files.info(path);
                print([info["type"], info["size"], files.info(files.join(dir, "sub"))["type"], files.info(files.join(dir, "missing"))]);
                files.copy(path, files.join(dir, "b.txt"));
                files.move(files.join(dir, "b.txt"), files.join(dir, "sub/c.txt"));
                print([files.list(dir), files.entries(files.join(dir, "sub"))]);
                print([files.isAbsolute(dir), files.isAbsolute("a/b"), files.absolute("/x/./y/../z")]);
                try files.delete(dir);
                catch var e do print(e.find("files.delete: the directory is not empty") == 0);
                files.deleteTree(dir);
                try files.readText(path);
                catch var e do print(e.find("files.readText: no such file or directory") == 0);
                """);
    }

    @Test
    public void systemNatives() throws IOException {
        assertPrints("[true,<Type String>,true]\n[0,true]\nsystem.run: can not run 'surely-not-a-program-xyz'\n", """

                import files;
                import system;
                var host = system.host();
                print([host["processors"] > 0, typeof(host["os"]), host["workingDirectory"] == files.workingDirectory()]);
                var run = system.run(["java", "-version"], files.temporaryDirectory());
                print([run["exitCode"], run["output"].find("version") != null]);
                try system.run(["surely-not-a-program-xyz"]);
                catch var e do print(e);
                """);
    }

    @Test
    public void socketsTalkToEachOther() throws IOException {
        assertPrints("PING\n", """

                from threading import Thread;
                import net;
                var listener = net.Listener(0);
                var port = listener.port();
                var server = Thread(function[listener]() {
                    var connection = net.Socket(listener);
                    var text = connection.receiveAll();
                    connection.send(text.toUpperCase());
                    connection.close();
                });
                server.start();
                var client = net.Socket("localhost", port);
                client.send("ping");
                client.finishSending();
                print(client.receiveAll());
                client.close();
                server.join();
                listener.close();
                """);
    }

    @Test
    public void unsignedShift() throws IOException {
        assertPrints("2147483644\n-4\n4\n15\n2147483647\n1\n", """

                print(-8 >>> 1);
                print(-8 >> 1);
                print(16 >>> 2);
                var x = -1;
                x >>>= 28;
                print(x);
                const C = -1 >>> 1;
                print(C);
                print(1 >>> 0 + 1 * 0);
                """);
    }

    @Test
    public void unsignedShiftInCompiledLoops() throws IOException {
        String program = """

                var h = 0;
                for var i in 0:200000 do h = (h xor i) * 31 + ((h xor -i) >>> 3);
                print(h);
                """;
        String interpreted = TestProjects.run(Map.of("main.tscript", program));
        Assertions.assertEquals(interpreted, TestProjects.run(Map.of("main.tscript", program), "jit = true"));
        Assertions.assertTrue(interpreted.endsWith("exit code: 0\n"), interpreted);
    }

    @Test
    public void fromImportOfSeveralNames() throws IOException {
        String output = TestProjects.run(Map.of(
                "main.tscript", """

                        from lib import twice, inner.half,
                            square;
                        from collections import Stack, Queue;
                        print(twice(21));
                        print(half(8));
                        print(square(3));
                        print(Stack([1]).pop() + Queue([2]).pop());
                        """,
                "lib.tscript", """

                        function twice(x) { return 2 * x; }
                        function square(x) { return x * x; }
                        namespace inner { function half(x) { return x // 2; } }
                        """));
        Assertions.assertEquals("42\n4\n9\n3\nexit code: 0\n", output);
    }

    @Test
    public void fromImportWithoutAName() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """

                from collections import Stack, ;
                """));
        Assertions.assertTrue(output.startsWith("compile error: identifier expected"), output);
    }
}
