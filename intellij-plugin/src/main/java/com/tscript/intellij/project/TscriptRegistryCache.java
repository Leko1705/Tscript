package com.tscript.intellij.project;

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManager;
import com.tscript.pkg.PackageRegistry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the IDE knows of the registry (see {@link PackageRegistry}), for completions and checks of
 * {@code tscript.toml}: the names of all packages ({@code names.json}) and the files of the packages
 * that are used ({@code index/<name>.json}). Everything is loaded in the background and kept for
 * {@value #FRESH_MINUTES} minutes: callers get what is loaded and never wait for the network; when
 * something new arrives, the open files are checked again. Without network (or registry) nothing
 * is known, and nothing is reported as missing.
 */
public final class TscriptRegistryCache {

    static final int FRESH_MINUTES = 30;
    /** after a failure (e.g. offline) the registry is asked again after this time */
    static final int RETRY_MINUTES = 5;

    /** What is known of a package. */
    public enum State {
        /** not loaded (yet), or the registry can not be read or has no list of names ({@value PackageRegistry#NAMES_FILE}) */
        UNKNOWN,
        /** the registry has no such package */
        MISSING,
        /** the registry has it: see {@link #entry} */
        KNOWN
    }

    private record Loaded<T>(long time, @Nullable T value, boolean failed) {
        boolean fresh() {
            long age = System.currentTimeMillis() - time;
            return age < (failed ? RETRY_MINUTES : FRESH_MINUTES) * 60_000L;
        }
    }

    private static final Map<String, Loaded<Map<String, String>>> NAMES = new ConcurrentHashMap<>();
    private static final Map<String, Loaded<PackageRegistry.Entry>> ENTRIES = new ConcurrentHashMap<>();
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();

    private TscriptRegistryCache() {
    }

    /** The registry of the IDE's environment ({@code TSCRIPT_REGISTRY}, or the one of Tscript). */
    public static @NotNull String url() {
        return PackageRegistry.configuredUrl();
    }

    /** The names of all packages with their newest versions; empty until they are loaded. */
    public static @NotNull Map<String, String> names() {
        String url = url();
        Loaded<Map<String, String>> loaded = NAMES.get(url);
        if (loaded == null || !loaded.fresh()) load("names " + url, () -> {
            try {
                NAMES.put(url, new Loaded<>(System.currentTimeMillis(), new PackageRegistry(url).names(work()), false));
            }
            catch (IOException e) {
                NAMES.put(url, new Loaded<>(System.currentTimeMillis(), loaded != null ? loaded.value() : null, true));
            }
        });
        return loaded != null && loaded.value() != null ? loaded.value() : Map.of();
    }

    /** What is known of a package (loads it in the background if it is not known yet). */
    public static @NotNull State state(@NotNull String name) {
        // without a list of names the registry is not there (not set up, no network): nothing is missing then
        if (names().isEmpty()) return State.UNKNOWN;
        Loaded<PackageRegistry.Entry> loaded = entry0(name);
        if (loaded == null || loaded.failed() && loaded.value() == null) return State.UNKNOWN;
        return loaded.value() == null ? State.MISSING : State.KNOWN;
    }

    /** The file of a package of the registry, or null if it is not (yet) known. */
    public static @Nullable PackageRegistry.Entry entry(@NotNull String name) {
        Loaded<PackageRegistry.Entry> loaded = entry0(name);
        return loaded == null ? null : loaded.value();
    }

    private static @Nullable Loaded<PackageRegistry.Entry> entry0(@NotNull String name) {
        String url = url();
        String key = url + "\u0000" + name;
        Loaded<PackageRegistry.Entry> loaded = ENTRIES.get(key);
        if (loaded == null || !loaded.fresh()) load("entry " + key, () -> {
            try {
                ENTRIES.put(key, new Loaded<>(System.currentTimeMillis(), new PackageRegistry(url).entry(name, work()), false));
            }
            catch (IOException e) {
                ENTRIES.put(key, new Loaded<>(System.currentTimeMillis(), loaded != null ? loaded.value() : null, true));
            }
        });
        return loaded;
    }

    /** Loads in the background (once at a time per key), then checks the open files again. */
    private static void load(@NotNull String key, @NotNull Runnable loader) {
        if (ApplicationManager.getApplication() == null || !LOADING.add(key)) return;
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                loader.run();
            }
            finally {
                LOADING.remove(key);
            }
            ApplicationManager.getApplication().invokeLater(() -> {
                for (Project project : ProjectManager.getInstance().getOpenProjects()) {
                    if (!project.isDisposed()) DaemonCodeAnalyzer.getInstance(project).restart();
                }
            });
        });
    }

    private static Path work;

    private static synchronized Path work() throws IOException {
        if (work == null || !Files.isDirectory(work)) work = Files.createTempDirectory("tscript-registry");
        return work;
    }

    /** Forgets everything (e.g. after packages were published). */
    public static void clear() {
        NAMES.clear();
        ENTRIES.clear();
    }
}
