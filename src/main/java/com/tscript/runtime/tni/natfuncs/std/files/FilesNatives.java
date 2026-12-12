package com.tscript.runtime.tni.natfuncs.std.files;

import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeRegistry;
import com.tscript.runtime.tni.natfuncs.std.HostFunction;
import com.tscript.runtime.typing.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static com.tscript.runtime.tni.natfuncs.std.HostFunction.string;

/**
 * The natives of the module {@code files} (files.tscript of the tdk): the operations of the
 * file system. Everything else (lines, paths, existence checks, deleting trees, ...) is
 * written in Tscript.
 */
public final class FilesNatives implements NativeModule {

    private static final String MODULE = "files";

    @Override
    public String module() {
        return MODULE;
    }

    @Override
    public void register(NativeRegistry registry) {
        registry.function(new HostFunction(MODULE, "readText", (env, args) ->
                new TString(Files.readString(path(args, 0), StandardCharsets.UTF_8))));
        registry.function(new HostFunction(MODULE, "writeText", (env, args) ->
                write(args, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)));
        registry.function(new HostFunction(MODULE, "appendText", (env, args) ->
                write(args, StandardOpenOption.CREATE, StandardOpenOption.APPEND)));
        registry.function(new HostFunction(MODULE, "info", (env, args) -> info(path(args, 0))));
        registry.function(new HostFunction(MODULE, "entries", (env, args) -> entries(path(args, 0))));
        registry.function(new HostFunction(MODULE, "createDirectory", (env, args) -> {
            Files.createDirectories(path(args, 0));
            return null;
        }));
        registry.function(new HostFunction(MODULE, "delete", (env, args) -> {
            Files.delete(path(args, 0));
            return null;
        }));
        registry.function(new HostFunction(MODULE, "copy", (env, args) -> {
            Files.copy(path(args, 0), path(args, 1), StandardCopyOption.REPLACE_EXISTING);
            return null;
        }));
        registry.function(new HostFunction(MODULE, "move", (env, args) -> {
            Files.move(path(args, 0), path(args, 1), StandardCopyOption.REPLACE_EXISTING);
            return null;
        }));
    }

    private static Path path(List<TObject> args, int index) {
        String path = string(args, index, index == 0 ? "the path" : "the target");
        try {
            return Path.of(path);
        }
        catch (InvalidPathException e) {
            throw new HostFunction.Failure("invalid path: " + path);
        }
    }

    private static TObject write(List<TObject> args, OpenOption... options) throws IOException {
        Files.writeString(path(args, 0), args.get(1).getDisplayName(), StandardCharsets.UTF_8, options);
        return null;
    }

    /** {@code {"type": "file" | "directory" | "other", "size": ..., "modified": ...}}, or null if nothing is there. */
    private static TObject info(Path path) throws IOException {
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(path, BasicFileAttributes.class);
        }
        catch (NoSuchFileException e) {
            return Null.INSTANCE;
        }
        String type = attributes.isRegularFile() ? "file" : attributes.isDirectory() ? "directory" : "other";
        long size = attributes.size();
        Map<TObject, TObject> info = new LinkedHashMap<>();
        info.put(new TString("type"), new TString(type));
        info.put(new TString("size"), size <= Integer.MAX_VALUE ? new TInteger((int) size) : new TReal(size));
        info.put(new TString("modified"), new TReal(attributes.lastModifiedTime().toMillis()));
        return new TDictionary(info);
    }

    /** The names in the directory, in the order of the file system. */
    private static TObject entries(Path directory) throws IOException {
        List<TObject> names = new ArrayList<>();
        try (Stream<Path> stream = Files.list(directory)) {
            stream.forEach(entry -> names.add(new TString(entry.getFileName().toString())));
        }
        return new TArray(names);
    }
}
