package com.tscript.intellij;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.psi.codeStyle.CodeStyleManager;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

public class TscriptFormatterTest extends BasePlatformTestCase {

    private void assertFormatted(String before, String after) {
        myFixture.configureByText("test.tscript", before);
        WriteCommandAction.runWriteCommandAction(getProject(),
                (Runnable) () -> CodeStyleManager.getInstance(getProject()).reformat(myFixture.getFile()));
        myFixture.checkResult(after);
    }

    public void testIndentationAndSpacing() {
        assertFormatted("""
                class A:B{
                public:
                var x,y;
                constructor(x,y=1):super(x){
                this.x=x+y*2;
                }
                function f( a ){
                if a>0 then
                return a;
                else if a==0 then return 0;
                for var i in 0 : 10 do{
                print( i );
                }
                return [ 1,2 ] ;
                }
                }
                var d={1 : true,"k" : 2};
                """, """
                class A: B {
                    public:
                    var x, y;
                    constructor(x, y = 1): super(x) {
                        this.x = x + y * 2;
                    }
                    function f(a) {
                        if a > 0 then
                            return a;
                        else if a == 0 then return 0;
                        for var i in 0:10 do {
                            print(i);
                        }
                        return [1, 2];
                    }
                }
                var d = {1: true, "k": 2};
                """);
    }

    public void testTypeHintsAndNamedArguments() {
        assertFormatted("var x :Integer|Null=1;\nfunction f(a , b=2):String{ return g(a,b=b); }\n",
                "var x: Integer | Null = 1;\nfunction f(a, b = 2): String { return g(a, b = b); }\n");
    }

    public void testKeywordOperators() {
        assertFormatted("var r=not  a and(b  or c)xor d;\nif x typeof   String then print(typeof x);\n",
                "var r = not a and (b or c) xor d;\nif x typeof String then print(typeof x);\n");
    }
}
