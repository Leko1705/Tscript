package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

public class ObjectAndConstantTest {

    @Test
    public void constantContainersAsDefaultValues() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                function f(a = [1, [2, 3]], d = {"k": 4, 5: "v"}, r = 2:300, e = [], s = "after") {
                    print([a, d, r, e, s]);
                }
                f();
                class C { public: constructor(bg_ = [255, 255, 255]) { print(bg_); } }
                C();
                C([0, 0, 0]);
                """));
        Assertions.assertEquals("[[1,[2,3]],{k:4,5:v},2:300,[],after]\n[255,255,255]\n[0,0,0]\nexit code: 0\n", output);
    }

    @Test
    public void thisIsTheCompleteObject() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                var registry = [];
                class Shape {
                public:
                    constructor() { registry.push(this); print(Type(this)); }
                    function draw() { print("Shape"); }
                    function self() { return this; }
                }
                class Circle : Shape {
                public:
                    constructor() : super() {}
                    function draw() { print("Circle"); }
                }
                class Dot : Circle { }
                var c = Circle();
                var d = Dot();
                for var s in registry do s.draw();
                print(c.self() == c);
                print(Type(d.self()));
                """));
        Assertions.assertEquals("<Type Circle>\n<Type Dot>\nCircle\nCircle\ntrue\n<Type Dot>\nexit code: 0\n", output);
    }

    @Test
    public void abstractMethodsCallTheMostDerivedImplementation() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                abstract class A { public: function foo() { bar(); } protected: abstract function bar; }
                class B : A { protected: overridden function bar() { print("B"); } }
                class C : B { protected: overridden function bar() { print("C"); } }
                C().foo();
                B().foo();
                """));
        Assertions.assertEquals("C\nB\nexit code: 0\n", output);
    }
}
