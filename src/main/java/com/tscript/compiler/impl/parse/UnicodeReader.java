package com.tscript.compiler.impl.parse;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.nio.charset.StandardCharsets;

/**
 * A Reader for Reading char by char from an <code>InputStream</code>.
 * This Reader uses the peek and consume pattern.
 * @since 1.0
 * @author Lennart Köhler
 */
public class UnicodeReader {

    private final PushbackReader in;

    /**
     * Creates a new UnicodeReader from the given InputStream, which is decoded as UTF-8.
     * @param in the inputStream this UnicodeReader is based on
     */
    public UnicodeReader(InputStream in) {
        this.in = new PushbackReader(new InputStreamReader(in, StandardCharsets.UTF_8), 2);
    }

    /**
     * Returns weather this reader has a next char to read.
     * @return true if this reader has a next char, else false.
     */
    public boolean hasNext(){
        int i = read();
        if (i == -1) return false;
        unread(i);
        return true;
    }

    /**
     * Returns the current char from this reader without consuming it.
     * @return the current char, or {@code '\0'} at the end of the input
     * @see #consume()
     */
    public char peek(){
        int i = read();
        if (i == -1) return '\0';
        unread(i);
        return (char) i;
    }

    /**
     * Returns the current char of this reader and moves to the next one.
     * @return the current char, or {@code '\0'} at the end of the input
     */
    public char consume(){
        int i = read();
        return i == -1 ? '\0' : (char) i;
    }

    private int read(){
        try {
            return in.read();
        }catch (IOException e){
            throw new RuntimeException(e);
        }
    }

    private void unread(int i){
        try {
            in.unread(i);
        }catch (IOException e){
            throw new RuntimeException(e);
        }
    }

}
