package com.tscript.runtime.tni.natfuncs.std.system;

import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeRegistry;
import com.tscript.runtime.tni.natfuncs.std.HostFunction;
import com.tscript.runtime.typing.*;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The natives of the module {@code system} (system.tscript of the tdk): the environment
 * variables, facts about the host and running programs. The functions built on them are
 * written in Tscript.
 */
public final class SystemNatives implements NativeModule {

    private static final String MODULE = "system";

    @Override
    public String module() {
        return MODULE;
    }

    @Override
    public void register(NativeRegistry registry) {
        registry.function(new HostFunction(MODULE, "environment", (env, args) -> {
            Map<TObject, TObject> variables = new LinkedHashMap<>();
            new TreeMap<>(System.getenv()).forEach((name, value) -> variables.put(new TString(name), new TString(value)));
            return new TDictionary(variables);
        }));
        registry.function(new HostFunction(MODULE, "host", (env, args) -> host()));
        registry.function(new HostFunction(MODULE, "run", (env, args) -> run(args)));
    }

    /** Facts about the computer and the user. */
    private static TObject host() {
        Map<TObject, TObject> facts = new LinkedHashMap<>();
        put(facts, "os", System.getProperty("os.name", ""));
        put(facts, "user", System.getProperty("user.name", ""));
        put(facts, "home", System.getProperty("user.home", ""));
        put(facts, "workingDirectory", System.getProperty("user.dir", ""));
        put(facts, "temporaryDirectory", System.getProperty("java.io.tmpdir", ""));
        put(facts, "lineSeparator", System.lineSeparator());
        put(facts, "pathSeparator", File.separator);
        facts.put(new TString("processors"), new TInteger(Runtime.getRuntime().availableProcessors()));
        return new TDictionary(facts);
    }

    private static void put(Map<TObject, TObject> facts, String name, String value) {
        facts.put(new TString(name), new TString(value));
    }

    /**
     * {@code run(arguments, directory)}: runs the program (the first argument) and waits until
     * it ended; {@code {"exitCode": ..., "output": ...}} with its standard output and error.
     */
    private static TObject run(List<TObject> args) throws IOException, InterruptedException {
        if (!(args.get(0) instanceof TArray array) || array.getValue().isEmpty())
            throw new HostFunction.Failure("the program and its arguments must be a non-empty Array");
        List<String> command = new ArrayList<>();
        for (TObject argument : array.getValue()) command.add(argument.getDisplayName());

        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        if (!HostFunction.isNull(args, 1)) builder.directory(new File(HostFunction.string(args, 1, "the directory")));
        Process process;
        try {
            process = builder.start();
        }
        catch (IOException e) {
            throw new HostFunction.Failure("can not run '" + command.get(0) + "'");
        }
        String output;
        try (InputStream in = process.getInputStream()) {
            output = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        int exitCode = process.waitFor();

        Map<TObject, TObject> result = new LinkedHashMap<>();
        result.put(new TString("exitCode"), new TInteger(exitCode));
        result.put(new TString("output"), new TString(output));
        return new TDictionary(result);
    }
}
