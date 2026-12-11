package com.tscript.compiler.impl.parse;

import com.tscript.compiler.impl.utils.Errors;
import com.tscript.compiler.source.utils.Location;

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;

/**
 * A Lexer for the <em>Tscript programming language</em>.
 * @since 1.0
 * @author Lennart Köhler
 */
public class TscriptScanner implements Lexer<TscriptTokenType> {

    private final Set<Character> BINARY_DIGITS = Set.of('0', '1');
    private final Set<Character> OCTAL_DIGITS = Set.of('0', '1', '2', '3', '4', '5', '6', '7');
    private final Set<Character> DECIMAL_DIGITS = Set.of('0', '1', '2', '3', '4', '5', '6', '7', '8', '9');
    private final Set<Character> HEX_DIGITS =
            Set.of('0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
                    'A', 'B', 'C', 'D', 'E', 'F', 'a', 'b', 'c', 'd', 'e', 'f');

    private int line = 1;
    /** the file being scanned if it is not the compiled file itself (an included file), else null */
    private String file;

    private int startPos = 0, endPos = 0;


    private final UnicodeReader reader;

    private final Deque<Token<TscriptTokenType>> queue = new ArrayDeque<>();

    /** Marks the locations of all tokens as located in the given (included) file. */
    public void setFile(String file) {
        this.file = file;
    }

    public TscriptScanner(UnicodeReader reader) {
        this.reader = reader;
    }

    /**
     * {@inheritDoc}
     * @return {@inheritDoc}
     */
    @Override
    public Token<TscriptTokenType> peek() {
        if (queue.isEmpty())
            queue.add(scan());
        return queue.peek();
    }

    /**
     * {@inheritDoc}
     * @return {@inheritDoc}
     */
    @Override
    public Token<TscriptTokenType> consume() {
        if (queue.isEmpty())
            queue.add(scan());
        return queue.poll();
    }

    /**
     * {@inheritDoc}
     * @param token the new current token
     */
    @Override
    public void pushBack(Token<TscriptTokenType> token) {
        queue.push(token);
    }

    /**
     * {@inheritDoc}
     * @return {@inheritDoc}
     */
    @Override
    public boolean hasNext() {
        return !peek().hasTag(TscriptTokenType.EOF);
    }


    private Location createLocation(){
        return new Location(startPos, endPos, line, file);
    }

    private Token<TscriptTokenType> getEOF(){
        int start = endPos != 0 ? endPos-1 : 0;
        return new SimpleToken<>(new Location(start, endPos, line, file), null, TscriptTokenType.EOF);
    }

    private Token<TscriptTokenType> scan(){
        skipWhitespaceAndComments();

        if (!reader.hasNext())
            return getEOF();

        if (nextIsNumeric())
            return scanNumber();

        else if (nextIsString())
            return scanString();

        else if (nextIsLetter())
            return scanIdentifierOrKeyword();

        Token<TscriptTokenType> token = scanSpecial();
        if (token != null) return token;

        Location location = new Location(endPos-1, endPos, line, file);
        char c = consumeChar();
        throw  Errors.unexpectedToken(location, c);
    }

    private char peekChar(){
        return reader.peek();
    }

    private char consumeChar(){
        char c = reader.consume();
        endPos++;
        return c;
    }

    private void skipWhitespaceAndComments(){
        while (reader.hasNext()) {
            char c = peekChar();
            if (Character.isWhitespace(c)) {
                consumeChar();
                if (c == '\n') line++;
                continue;
            }
            if (c != '#') break;
            consumeChar();
            if (reader.hasNext() && peekChar() == '*') {
                // block comment #* ... *#
                consumeChar();
                char previous = 0;
                while (reader.hasNext()) {
                    char d = consumeChar();
                    if (d == '\n') line++;
                    if (previous == '*' && d == '#') break;
                    previous = d;
                }
            }
            else {
                // line comment: up to (not including) the end of the line
                while (reader.hasNext() && peekChar() != '\n') consumeChar();
            }
        }
        startPos = endPos;
    }

    private Token<TscriptTokenType> scanSpecial(){
        char c = peekChar();
        return switch (c){
            case '[', ']', '(', ')', '{', '}', ';', ',', ':', '|' -> {
                consumeChar();
                String lexeme = Character.toString(c);
                yield new SimpleToken<>(createLocation(), lexeme, TscriptTokenType.fromLexeme(lexeme));
            }
            case '+', '-', '*', '/', '%', '^', '<', '>', '=', '!', '.'
                // all characters where a '=' can follow e.g. '+=' or '!='
                    -> scanPossibleExtendedOperation(c);
            default -> null;
        };
    }

    private Token<TscriptTokenType> scanPossibleExtendedOperation(char c){
        String lexeme = Character.toString(c);
        consumeChar();

        if (c == '.' && nextIsNumeric()){
            return scanNumberByRadixSet(new StringBuilder("0."), DECIMAL_DIGITS, false);
        }
        else if (c == '<' && peekChar() == '<') {
            lexeme += consumeChar();
            if (peekChar() == '<')
                lexeme += consumeChar();
        }
        else if (c == '>' && peekChar() == '>'){
            lexeme += consumeChar();
            if (peekChar() == '>') {
                lexeme += consumeChar();
                if (peekChar() == '>')
                    lexeme += consumeChar();
            }
        }
        else if (c == '/' && peekChar() == '/') {
            lexeme += consumeChar();
        }

        if (peekChar() == '=')
            lexeme += consumeChar();

        return new SimpleToken<>(createLocation(), lexeme, TscriptTokenType.fromLexeme(lexeme));
    }

    private boolean nextIsLetter(){
        char c = peekChar();
        return Character.isLetter(c) || c == '_';
    }

    private Token<TscriptTokenType> scanIdentifierOrKeyword(){
        StringBuilder buffer = new StringBuilder();
        char c = peekChar();

        // the first character is a letter or '_' (see nextIsLetter), the following ones may also be digits
        while (Character.isLetterOrDigit(c) || c == '_'){
            buffer.append(c);
            consumeChar();
            if (!reader.hasNext()) break;
            c = peekChar();
        }

        String lexeme = buffer.toString();
        return new SimpleToken<>(createLocation(), lexeme, TscriptTokenType.fromLexeme(lexeme));
    }

    private boolean nextIsString(){
        return peekChar() == '"';
    }

    private Token<TscriptTokenType> scanString(){
        consumeChar(); // opening quote
        StringBuilder buffer = new StringBuilder();

        while (true) {
            if (!reader.hasNext())
                throw Errors.missingSymbol(new Location(Math.max(0, endPos-1), endPos, line, file), "\"");
            char c = peekChar();
            if (c == '\n' || c == '\r')
                throw Errors.unterminatedString(new Location(startPos, endPos, line, file));
            consumeChar();
            if (c == '"')
                return new SimpleToken<>(createLocation(), buffer.toString(), TscriptTokenType.STRING);
            if (c == '\\')
                buffer.append(scanEscapeSequence());
            else
                buffer.append(c);
        }
    }

    /**
     * Scans the part of an escape sequence after the backslash:
     * {@code \\ \" \/ \b \f \n \r \t} and {@code \\uXXXX} (four hex digits).
     */
    private char scanEscapeSequence() {
        if (!reader.hasNext())
            throw Errors.missingSymbol(new Location(Math.max(0, endPos-1), endPos, line, file), "\"");
        int escapeStart = endPos - 1;
        char c = consumeChar();
        return switch (c) {
            case '\\' -> '\\';
            case '"' -> '"';
            case '/' -> '/';
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> {
                int code = 0;
                for (int i = 0; i < 4; i++) {
                    char d = peekChar();
                    int digit = Character.digit(d, 16);
                    if (digit < 0 || !reader.hasNext())
                        throw Errors.invalidUnicodeEscape(new Location(escapeStart, endPos, line, file));
                    consumeChar();
                    code = code * 16 + digit;
                }
                yield (char) code;
            }
            default -> throw Errors.invalidEscapeCharacter(new Location(escapeStart, endPos, line, file), c);
        };
    }

    private boolean nextIsNumeric(){
        return Character.isDigit(peekChar());
    }

    private Token<TscriptTokenType> scanNumber(){
        StringBuilder buffer = new StringBuilder();
        Set<Character> radixSet = DECIMAL_DIGITS;

        char c = consumeChar();

        if (c == '0' && isValidRadixIdentifier(peekChar())){
            radixSet = getDigitSet(consumeChar());
            c = scanDigit(radixSet);
        }

        buffer.append(c);

        return scanNumberByRadixSet(buffer, radixSet, true);
    }

    private Token<TscriptTokenType> scanNumberByRadixSet(StringBuilder buffer, Set<Character> radixSet, boolean allowFraction){
        boolean fractionFound = !allowFraction;
        char c = peekChar();
        while (radixSet.contains(c) || c == '_' || c == '.'){

            if (c == '_'){
                consumeChar();
                c = peekChar();
                continue;
            }

            if (c == '.'){
                if (radixSet != DECIMAL_DIGITS) {
                    throw Errors.invalidFraction(createLocation());
                }
                if (fractionFound) break;
                fractionFound = true;
            }

            buffer.append(c);
            consumeChar();
            c = peekChar();
        }

        if (radixSet == DECIMAL_DIGITS && (c == 'e' || c == 'E')) {
            // exponent: 1e3, 2.5E-3
            buffer.append(consumeChar());
            c = peekChar();
            if (c == '+' || c == '-') {
                buffer.append(consumeChar());
                c = peekChar();
            }
            if (!DECIMAL_DIGITS.contains(c))
                throw Errors.missingExponentDigits(createLocation());
            while (DECIMAL_DIGITS.contains(c)) {
                buffer.append(consumeChar());
                c = peekChar();
            }
            return new SimpleToken<>(createLocation(), buffer.toString(), TscriptTokenType.FLOAT);
        }

        return completeToNumericToken(buffer, fractionFound, radixSet);
    }

    private Token<TscriptTokenType> completeToNumericToken(StringBuilder buffer, boolean fractionFound, Set<Character> radixSet){
        Location location = createLocation();

        if(radixSet == DECIMAL_DIGITS && fractionFound)
            return new SimpleToken<>(location, buffer.toString(), TscriptTokenType.FLOAT);

        int radix = radixSet == HEX_DIGITS ? 16 : radixSet.size();
        BigInteger parsed = new BigInteger(buffer.toString(), radix);
        if (radixSet == DECIMAL_DIGITS) {
            // as in the reference implementation, decimal integer literals must fit into 32 bits
            if (parsed.compareTo(BigInteger.valueOf(Integer.MAX_VALUE)) > 0)
                throw Errors.integerLiteralTooLarge(location);
            return new SimpleToken<>(location, parsed.toString(), TscriptTokenType.INTEGER);
        }
        // binary, octal and hexadecimal literals describe the 32 bits of the integer: 0xFFFFFFFF is -1
        if (parsed.bitLength() > 32)
            throw Errors.integerLiteralTooLarge(location);
        return new SimpleToken<>(location, Integer.toString(parsed.intValue()), TscriptTokenType.INTEGER);
    }

    private char scanDigit(Set<Character> radixSet){
        char c = peekChar();
        if (c != '_'){
            if (!HEX_DIGITS.contains(c)) {
                throw Errors.missingDigitOnRadixSpecs(createLocation());
            }
            if (!radixSet.contains(c)){
                throw Errors.invalidDigitOnRadixSpecs(createLocation());
            }
        }
        consumeChar();
        return c;
    }

    private boolean isValidRadixIdentifier(char c){
        return switch (c){
            case 'b', 'B', 'x', 'X', 'o', 'O' -> true;
            default -> false;
        };
    }

    private Set<Character> getDigitSet(char c){
        return switch (c){
            case 'b', 'B' -> BINARY_DIGITS;
            case 'o', 'O' -> OCTAL_DIGITS;
            case 'x', 'X' -> HEX_DIGITS;
            default -> DECIMAL_DIGITS;
        };
    }
}
