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

    @Test
    public void thisAccessesStaticAndInheritedMembers() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                class A { public: var a1 = 5; static var sa = 7; function f() { return "A.f"; } }
                class B : A {
                public:
                    var b = 1;
                    static var s = [10, 20];
                    constructor() : super() {
                        print(this.s[this.b]);
                        print([this.a1, this.sa, this.f()]);
                        this.s = [1]; this.a1 = 6; this.sa = 8; this.b += 2;
                        print([B.s, a1, A.sa, this.b]);
                    }
                }
                B();
                abstract class C { public: function h() { return this.g(); } protected: abstract function g; }
                class D : C { protected: function g() { return "D.g"; } }
                print(D().h());
                """));
        Assertions.assertEquals("20\n[5,7,A.f]\n[[1],6,8,3]\nD.g\nexit code: 0\n", output);
    }

    @Test
    public void thisCanNotAccessPrivateMembersOfTheSuperClass() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                class A { private: var p = 1; }
                class B : A { public: function f() { return this.p; } }
                """));
        Assertions.assertTrue(output.contains("private"), output);
    }

    @Test
    public void abstractClassesDoNotShareTheAddressOfOtherGlobals() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                class A { public: static var sa = 7; }
                print(A.sa);
                abstract class C { protected: abstract function g; }
                print(A);
                """));
        Assertions.assertEquals("7\n<Type A>\nexit code: 0\n", output);
    }
}
