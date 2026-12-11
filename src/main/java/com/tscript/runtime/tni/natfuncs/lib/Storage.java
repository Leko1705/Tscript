package com.tscript.runtime.tni.natfuncs.lib;

import com.tscript.library.TscriptLibraries;
import com.tscript.runtime.typing.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * The persistent key/value storage of {@code save}, {@code load}, {@code exists} and
 * {@code listKeys} (the reference implementation uses the browser's local storage).
 * <p>
 * The values are stored as JSON in one file: the system property {@code tscript.storage},
 * else {@code storage.json} in {@code TSCRIPT_HOME} (default {@code ~/.tscript}; if the home is
 * disabled, e.g. in an exported jar, {@code ~/.tscript/storage.json}).
 * Values that can be stored are null, booleans, numbers, strings, arrays and dictionaries with string keys.
 */
public final class Storage {

    private Storage() {
    }

    public static final String FILE_NAME = "storage.json";

    public static Path file() {
        String configured = System.getProperty("tscript.storage");
        if (configured != null && !configured.isBlank()) return Path.of(configured);
        Path home = TscriptLibraries.home();
        if (home == null) home = Path.of(System.getProperty("user.home"), TscriptLibraries.DEFAULT_HOME);
        return home.resolve(FILE_NAME);
    }

    /** Thrown for values that can not be stored. */
    public static final class NotStorableException extends Exception {
        public NotStorableException(String message) {
            super(message);
        }
    }

    public static synchronized boolean exists(String key) throws IOException {
        return read().containsKey(key);
    }

    public static synchronized List<String> keys() throws IOException {
        return new ArrayList<>(read().keySet());
    }

    /** @return the stored value or null if there is no value for the key */
    public static synchronized TObject load(String key) throws IOException {
        Object json = read().get(key);
        if (json == null && !read().containsKey(key)) return null;
        return toTscript(json);
    }

    public static synchronized void save(String key, TObject value) throws IOException, NotStorableException {
        Map<String, Object> data = read();
        data.put(key, toJson(value, Collections.newSetFromMap(new IdentityHashMap<>())));
        Path file = file();
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        Files.writeString(file, Json.write(data), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> read() throws IOException {
        Path file = file();
        if (!Files.isRegularFile(file)) return new LinkedHashMap<>();
        Object json = Json.parse(Files.readString(file, StandardCharsets.UTF_8));
        if (!(json instanceof Map)) return new LinkedHashMap<>();
        return (Map<String, Object>) json;
    }

    private static Object toJson(TObject value, Set<TObject> containers) throws NotStorableException {
        if (value == Null.INSTANCE) return Json.NULL;
        if (value instanceof TBoolean b) return b.getValue();
        if (value instanceof TInteger i) return (double) i.getValue();
        if (value instanceof TReal r) {
            if (!Double.isFinite(r.getValue())) throw new NotStorableException("infinite numbers and NaN can not be saved");
            return r.getValue();
        }
        if (value instanceof TString s) return s.getValue();
        if (value instanceof TArray array) {
            if (!containers.add(array)) throw new NotStorableException("recursive data structures can not be saved");
            List<Object> list = new ArrayList<>();
            for (TObject item : array.getValue()) list.add(toJson(item, containers));
            containers.remove(array);
            return list;
        }
        if (value instanceof TDictionary dict) {
            if (!containers.add(dict)) throw new NotStorableException("recursive data structures can not be saved");
            Map<String, Object> map = new LinkedHashMap<>();
            for (Map.Entry<TObject, TObject> entry : dict.getValue().entrySet()) {
                if (!(entry.getKey() instanceof TString key))
                    throw new NotStorableException("only dictionaries with String keys can be saved");
                map.put(key.getValue(), toJson(entry.getValue(), containers));
            }
            containers.remove(dict);
            return map;
        }
        throw new NotStorableException("values of type " + value.getType().getName() + " can not be saved");
    }

    @SuppressWarnings("unchecked")
    private static TObject toTscript(Object json) {
        if (json == null || json == Json.NULL) return Null.INSTANCE;
        if (json instanceof Boolean b) return TBoolean.of(b);
        if (json instanceof Double d) {
            // as in the reference implementation: integral numbers become Integers
            if (d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) return new TInteger(d.intValue());
            return new TReal(d);
        }
        if (json instanceof String s) return new TString(s);
        if (json instanceof List<?> list) {
            List<TObject> items = new ArrayList<>();
            for (Object item : list) items.add(toTscript(item));
            return new TArray(items);
        }
        Map<TObject, TObject> map = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : ((Map<String, Object>) json).entrySet())
            map.put(new TString(entry.getKey()), toTscript(entry.getValue()));
        return new TDictionary(map);
    }

    /** A minimal JSON reader and writer (objects, arrays, strings, numbers, booleans, null). */
    static final class Json {

        static final Object NULL = new Object();

        static String write(Object value) {
            StringBuilder sb = new StringBuilder();
            write(value, sb);
            return sb.toString();
        }

        @SuppressWarnings("unchecked")
        private static void write(Object value, StringBuilder sb) {
            if (value == null || value == NULL) sb.append("null");
            else if (value instanceof Boolean b) sb.append(b);
            else if (value instanceof Double d) {
                if (d == Math.rint(d) && Math.abs(d) < 1e15) sb.append(d.longValue());
                else sb.append(d);
            }
            else if (value instanceof String s) writeString(s, sb);
            else if (value instanceof List<?> list) {
                sb.append('[');
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) sb.append(',');
                    write(list.get(i), sb);
                }
                sb.append(']');
            }
            else {
                sb.append('{');
                boolean first = true;
                for (Map.Entry<String, Object> entry : ((Map<String, Object>) value).entrySet()) {
                    if (!first) sb.append(',');
                    first = false;
                    writeString(entry.getKey(), sb);
                    sb.append(':');
                    write(entry.getValue(), sb);
                }
                sb.append('}');
            }
        }

        private static void writeString(String s, StringBuilder sb) {
            sb.append('"');
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                        else sb.append(c);
                    }
                }
            }
            sb.append('"');
        }

        static Object parse(String text) throws IOException {
            Json.Parser parser = new Json.Parser(text);
            Object value = parser.value();
            parser.skipWhitespace();
            if (parser.pos != text.length()) throw new IOException("invalid storage file " + file());
            return value;
        }

        private static final class Parser {
            private final String s;
            private int pos;

            Parser(String s) {
                this.s = s;
            }

            void skipWhitespace() {
                while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
            }

            Object value() throws IOException {
                skipWhitespace();
                if (pos >= s.length()) throw error();
                char c = s.charAt(pos);
                if (c == '{') {
                    pos++;
                    Map<String, Object> map = new LinkedHashMap<>();
                    skipWhitespace();
                    if (peek('}')) return map;
                    do {
                        skipWhitespace();
                        String key = string();
                        skipWhitespace();
                        expect(':');
                        map.put(key, value());
                        skipWhitespace();
                    } while (consume(','));
                    expect('}');
                    return map;
                }
                if (c == '[') {
                    pos++;
                    List<Object> list = new ArrayList<>();
                    skipWhitespace();
                    if (peek(']')) return list;
                    do {
                        list.add(value());
                        skipWhitespace();
                    } while (consume(','));
                    expect(']');
                    return list;
                }
                if (c == '"') return string();
                if (s.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
                if (s.startsWith("false", pos)) { pos += 5; return Boolean.FALSE; }
                if (s.startsWith("null", pos)) { pos += 4; return NULL; }
                int start = pos;
                while (pos < s.length() && "+-0123456789.eE".indexOf(s.charAt(pos)) >= 0) pos++;
                try {
                    return Double.parseDouble(s.substring(start, pos));
                }
                catch (NumberFormatException e) {
                    throw error();
                }
            }

            private boolean peek(char c) {
                if (pos < s.length() && s.charAt(pos) == c) {
                    pos++;
                    return true;
                }
                return false;
            }

            private boolean consume(char c) {
                return peek(c);
            }

            private void expect(char c) throws IOException {
                if (!peek(c)) throw error();
            }

            private String string() throws IOException {
                expect('"');
                StringBuilder sb = new StringBuilder();
                while (pos < s.length()) {
                    char c = s.charAt(pos++);
                    if (c == '"') return sb.toString();
                    if (c != '\\') {
                        sb.append(c);
                        continue;
                    }
                    if (pos >= s.length()) break;
                    char e = s.charAt(pos++);
                    switch (e) {
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'u' -> {
                            if (pos + 4 > s.length()) throw error();
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            pos += 4;
                        }
                        default -> sb.append(e);
                    }
                }
                throw error();
            }

            private IOException error() {
                return new IOException("invalid storage file " + file() + " at position " + pos);
            }
        }
    }
}
