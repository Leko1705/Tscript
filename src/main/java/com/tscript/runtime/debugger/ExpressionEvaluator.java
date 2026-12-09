package com.tscript.runtime.debugger;

import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.tools.ToolFactory;
import com.tscript.runtime.core.TThread;
import com.tscript.runtime.core.VirtualFunction;
import com.tscript.runtime.stroage.Module;
import com.tscript.runtime.stroage.loading.ModuleLoaderImpl;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.Null;
import com.tscript.runtime.typing.TArray;
import com.tscript.runtime.typing.TBoolean;
import com.tscript.runtime.typing.TObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Evaluates Tscript expressions in the scope of a frame.
 * <p>
 * The expression becomes the body of a function whose parameters are the names visible in
 * the frame ({@code this} is passed as {@code __this__}); the function is compiled,
 * loaded and called with the current values. Errors are caught inside the function, so
 * they never unwind the frames of the thread the expression runs on.
 */
final class ExpressionEvaluator {

    static final String THIS = "__this__";
    private static final String FUNCTION = "__debugger_eval__";

    /** The names and values visible in a frame. */
    record Scope(TObject self, Map<String, TObject> names) {

        Scope {
            names = new LinkedHashMap<>(names);
        }
    }

    /** compiled functions by parameter names and expression */
    private final Map<String, VirtualFunction> cache = new ConcurrentHashMap<>();

    /**
     * Evaluates the expression on the given thread, which must be the thread that is
     * currently running (it executes the expression).
     */
    TObject evaluate(TThread thread, Scope scope, String expression) throws EvaluationException {
        if (expression == null || expression.isBlank())
            throw new EvaluationException("empty expression");

        List<String> parameters = new ArrayList<>();
        List<TObject> arguments = new ArrayList<>();
        parameters.add(THIS);
        arguments.add(scope.self() == null ? Null.INSTANCE : scope.self());
        scope.names().forEach((name, value) -> {
            parameters.add(name);
            arguments.add(value == null ? Null.INSTANCE : value);
        });

        String key = String.join(",", parameters) + "\n" + expression;
        VirtualFunction function = cache.get(key);
        if (function == null) {
            function = compile(parameters, expression);
            cache.put(key, function);
        }

        TObject result = thread.call(function, arguments);
        if (!(result instanceof TArray array) || array.getValue().size() != 2)
            throw new EvaluationException("the expression could not be evaluated");
        TObject value = array.getValue().get(1);
        if (array.getValue().get(0) == TBoolean.of(true)) return value;
        String message = TNIUtils.toString(thread, value);
        throw new EvaluationException(message == null ? "error" : message);
    }

    private static VirtualFunction compile(List<String> parameters, String expression) throws EvaluationException {
        String code = "function " + FUNCTION + "(" + String.join(", ", parameters) + ") {\n"
                + "var __result__ = null;\n"
                + "try __result__ = [true, (\n" + replaceThis(expression) + "\n)];\n"
                + "catch var __error__ do __result__ = [false, __error__];\n"
                + "return __result__;\n"
                + "}\n";

        ByteArrayOutputStream bytecode = new ByteArrayOutputStream();
        try {
            ToolFactory.createDefaultTscriptCompiler().run(
                    new ByteArrayInputStream(code.getBytes(StandardCharsets.UTF_8)), bytecode, null);
        }
        catch (CompileException e) {
            throw new EvaluationException(e.message);
        }
        catch (RuntimeException e) {
            throw new EvaluationException("invalid expression");
        }

        File file = null;
        try {
            file = File.createTempFile("tscript-debugger", ".tscriptc");
            Files.write(file.toPath(), bytecode.toByteArray());
            Module module = new ModuleLoaderImpl(null).loadModule(file);
            VirtualFunction function = module.getFunctionArea().findFunction(FUNCTION);
            if (function == null) throw new EvaluationException("invalid expression");
            function.setOwner(function);
            return function;
        }
        catch (IOException e) {
            throw new EvaluationException("can not load the expression: " + e.getMessage());
        }
        finally {
            if (file != null) //noinspection ResultOfMethodCallIgnored
                file.delete();
        }
    }

    /** Replaces the keyword {@code this} by {@link #THIS}, outside of strings and comments. */
    static String replaceThis(String expression) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        int n = expression.length();
        while (i < n) {
            char c = expression.charAt(i);
            if (c == '"') {
                int start = i++;
                while (i < n && expression.charAt(i) != '"') {
                    if (expression.charAt(i) == '\\') i++;
                    i++;
                }
                i = Math.min(i + 1, n);
                sb.append(expression, start, i);
            }
            else if (c == '#') {
                int start = i;
                while (i < n && expression.charAt(i) != '\n') i++;
                sb.append(expression, start, i);
            }
            else if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < n && (Character.isLetter(expression.charAt(i)) || expression.charAt(i) == '_')) i++;
                String word = expression.substring(start, i);
                sb.append(word.equals("this") ? THIS : word);
            }
            else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }
}
