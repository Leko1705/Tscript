package compiler.impl.parse;

import com.tscript.compiler.impl.parse.TscriptTokenType;
import com.tscript.compiler.impl.parse.Token;
import com.tscript.compiler.impl.parse.TscriptScanner;
import com.tscript.compiler.impl.parse.UnicodeReader;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

import static com.tscript.compiler.impl.parse.TscriptTokenType.*;

public class TscriptLexerTest {

    @Test
    public void test(){
        List<TestFeature> features = new ArrayList<>();

        features.add(new TestFeature(List.of(EOF), "", true)); // test empty source
        features.add(new TestFeature(List.of(EOF), " \t", true)); // test empty source (only whitespace)
        features.add(new TestFeature(List.of(FUNCTION, IDENTIFIER), "\tfunction\n\nfoo ", true)); // test keywords and whitespaces
        features.add(new TestFeature(List.of(STRING), "\"\"", true)); // test empty string
        features.add(new TestFeature(List.of(STRING), "\"hello world\"", true)); // test non-empty string

        features.add(new TestFeature(List.of(INTEGER), "12", true)); // test integer
        features.add(new TestFeature(List.of(INTEGER), "0b011", true)); // test binary integer
        features.add(new TestFeature(List.of(INTEGER), "0b021", false)); // test invalid binary integer
        features.add(new TestFeature(List.of(INTEGER), "0o17", true)); // test octal integer
        features.add(new TestFeature(List.of(INTEGER), "0o19", false)); // test invalid octal integer
        features.add(new TestFeature(List.of(INTEGER), "0xF6A", true)); // test hex integer
        features.add(new TestFeature(List.of(INTEGER), "0xF6L", false)); // test invalid hex integer
        features.add(new TestFeature(List.of(FLOAT), "12.5", true)); // test float
        features.add(new TestFeature(List.of(FLOAT), "12.", true)); // test float
        features.add(new TestFeature(List.of(FLOAT), ".12", true)); // test float
        features.add(new TestFeature(List.of(PLUS), "+", true)); // test add
        features.add(new TestFeature(List.of(PLUS, PLUS), "++", true)); // '++' are two operators, as in the reference implementation
        features.add(new TestFeature(List.of(MINUS, MINUS, INTEGER), "--5", true)); // -(-5)
        features.add(new TestFeature(List.of(IDENTIFIER), "x1", true)); // digits in identifiers
        features.add(new TestFeature(List.of(IDENTIFIER), "_a_1b2", true));
        features.add(new TestFeature(List.of(INTEGER, IDENTIFIER), "1x", true));
        features.add(new TestFeature(List.of(IDENTIFIER), "in", true)); // 'in' is no keyword
        features.add(new TestFeature(List.of(EXPORT, INCLUDE, OPERATOR), "export include operator", true)); // reserved
        features.add(new TestFeature(List.of(STRING), "\"say \\\"hi\\\"\"", true)); // escaped quotes
        features.add(new TestFeature(List.of(STRING), "\"\\r\\f\\/\\b\\n\\t\\\\\"", true)); // escapes
        features.add(new TestFeature(List.of(STRING), "\"\\u00e4\"", true)); // unicode escape
        features.add(new TestFeature(List.of(STRING), "\"\\u00g4\"", false)); // invalid unicode escape
        features.add(new TestFeature(List.of(STRING), "\"\\q\"", false)); // invalid escape
        features.add(new TestFeature(List.of(STRING), "\"a\nb\"", false)); // line break in string
        features.add(new TestFeature(List.of(FLOAT), "1e3", true)); // exponents
        features.add(new TestFeature(List.of(FLOAT), "2.5E-3", true));
        features.add(new TestFeature(List.of(FLOAT), "2e+10", true));
        features.add(new TestFeature(List.of(FLOAT), "2e", false));
        features.add(new TestFeature(List.of(INTEGER), "0xff", true)); // lower case hex digits
        features.add(new TestFeature(List.of(INTEGER), "2147483647", true));
        features.add(new TestFeature(List.of(INTEGER), "2147483648", false)); // too large
        features.add(new TestFeature(List.of(INTEGER), "0xFFFFFFFF", true)); // 32 bits
        features.add(new TestFeature(List.of(INTEGER), "1_000", true));
        features.add(new TestFeature(List.of(PLUS, MINUS), "+-", true)); // test operator difference
        features.add(new TestFeature(List.of(ADD_ASSIGN), "+=", true)); // test op assign

        testFeatures(features);
    }

    private void testFeatures(List<TestFeature> features){
        int index = 0;
        for (TestFeature feature : features){
            var tokenized = tokenize(feature.code);
            if (feature.shouldBeEqual) {
                Assertions.assertIterableEquals(feature.tokenTypes, tokenized,
                        "for feature " + (index + 1) + ": " + feature.code + " got " + tokenized);
            }
            else {
                if (tokenized.equals(feature.tokenTypes)){
                    Assertions.assertIterableEquals(feature.tokenTypes, tokenized,
                            "mutation error failure for feature " + (index + 1) + ": " + feature.code + " got " + tokenized);
                }
            }
            index++;
        }
    }

    @Test
    public void tokenValues(){
        Assertions.assertEquals("say \"hi\"", lexeme("\"say \\\"hi\\\"\""));
        Assertions.assertEquals("\r\f/\b\n\t\\", lexeme("\"\\r\\f\\/\\b\\n\\t\\\\\""));
        Assertions.assertEquals("A\u00e4", lexeme("\"\\u0041\\u00E4\""));
        Assertions.assertEquals("\u00e4\u00f6\u00fc", lexeme("\"\u00e4\u00f6\u00fc\""));
        Assertions.assertEquals("-1", lexeme("0xFFFFFFFF"));
        Assertions.assertEquals("255", lexeme("0xff"));
        Assertions.assertEquals("1000", lexeme("1_000"));
        Assertions.assertEquals("x1", lexeme("x1"));
    }

    private String lexeme(String input){
        TscriptScanner scanner = new TscriptScanner(new UnicodeReader(new ByteArrayInputStream(input.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        return scanner.consume().getLexeme();
    }

    private List<TscriptTokenType> tokenize(String input){
        ByteArrayInputStream bais = new ByteArrayInputStream(input.getBytes());
        UnicodeReader unicodeReader = new UnicodeReader(bais);
        TscriptScanner scanner = new TscriptScanner(unicodeReader);

        List<TscriptTokenType> tokens = new ArrayList<>();
        try {
            if (!scanner.hasNext()) return List.of(EOF);
            while (scanner.hasNext()){
                Token<TscriptTokenType> token = scanner.consume();
                Assertions.assertNotNull(token);
                tokens.add(token.getTag());
            }
        }
        catch (com.tscript.compiler.source.utils.CompileException e){
            tokens.add(ERROR);
        }
        return tokens;
    }

    private record TestFeature(List<TscriptTokenType> tokenTypes, String code, boolean shouldBeEqual){}

}
