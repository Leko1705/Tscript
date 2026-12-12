package com.tscript.runtime.tni;

import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.*;

/**
 * Finds {@link NativeModule}s: the builtin ones of the runtime (e.g. of {@code threading}) and the
 * ones in the jars of library packages.
 */
public final class NativeModules {

    private NativeModules() {
    }

    private static volatile Map<String, ModuleNatives> builtins;

    /**
     * The natives that are part of the runtime itself (the counterpart of Python's builtin
     * modules such as {@code sys}): the {@link NativeModule} services on the runtime's class path.
     */
    public static Map<String, ModuleNatives> builtins() {
        Map<String, ModuleNatives> result = builtins;
        if (result == null) {
            synchronized (NativeModules.class) {
                result = builtins;
                if (result == null) {
                    Map<String, ModuleNatives> loaded = new HashMap<>();
                    ClassLoader loader = NativeModules.class.getClassLoader();
                    for (NativeModule module : ServiceLoader.load(NativeModule.class, loader)) {
                        register(loaded, module);
                    }
                    builtins = result = Collections.unmodifiableMap(loaded);
                }
            }
        }
        return result;
    }

    /**
     * Loads the natives of a package from its jars, with a class loader of its own (the jars of
     * different packages do not see each other's classes).
     * @param packageName the package, e.g. {@code regex}; the {@link NativeModule}s in the jars
     *                    must be of it or of its modules
     * @param jars the jars of the package
     * @param into the registries by module name to add the natives to
     * @throws IllegalStateException if a {@link NativeModule} is not of the package or registers a native twice
     */
    public static void loadPackage(String packageName, List<Path> jars, Map<String, ModuleNatives> into) {
        loadPackage(packageName, packageName, jars, into);
    }

    /**
     * Like {@link #loadPackage(String, List, Map)}, for the natives of a project.
     * @param name a name of the jars (of their class loader)
     * @param packageName the package the {@link NativeModule}s must be of, or null for any module
     */
    public static void loadPackage(String name, String packageName, List<Path> jars, Map<String, ModuleNatives> into) {
        if (jars.isEmpty()) return;
        URL[] urls = new URL[jars.size()];
        for (int i = 0; i < urls.length; i++) {
            try {
                urls[i] = jars.get(i).toUri().toURL();
            }
            catch (MalformedURLException e) {
                throw new UncheckedIOException(e);
            }
        }
        URLClassLoader loader = new URLClassLoader("tscript-package-" + name, urls, NativeModules.class.getClassLoader());
        ServiceLoader<NativeModule> services = ServiceLoader.load(NativeModule.class, loader);
        Iterator<ServiceLoader.Provider<NativeModule>> providers = services.stream().iterator();
        try {
            while (providers.hasNext()) {
                ServiceLoader.Provider<NativeModule> provider = providers.next();
                // services of the runtime itself are visible through the parent: they are builtins
                if (provider.type().getClassLoader() != loader) continue;
                NativeModule module = provider.get();
                String moduleName = module.module();
                if (moduleName == null || packageName != null && !(moduleName.equals(packageName) || moduleName.startsWith(packageName + "."))) {
                    throw new IllegalStateException("the natives " + provider.type().getName() + " in the package '" + packageName
                            + "' are for the module '" + moduleName + "', which is not part of the package");
                }
                register(into, module);
            }
        }
        catch (ServiceConfigurationError e) {
            throw new IllegalStateException("can not load the natives of '" + name + "': " + e.getMessage(), e);
        }
    }

    /** Adds the natives of a module to the registries by module name. */
    public static void register(Map<String, ModuleNatives> into, NativeModule module) {
        into.computeIfAbsent(module.module(), ModuleNatives::new).register(module);
    }

    /**
     * Searches the natives of a module: those of the module itself, then those of the packages
     * it is part of ({@code a.b.c}: {@code a.b.c}, {@code a.b}, {@code a}).
     */
    public static <T> T lookup(Map<String, ModuleNatives> registries, String module, java.util.function.Function<ModuleNatives, T> getter) {
        if (module == null) return null;
        String name = module;
        while (true) {
            ModuleNatives natives = registries.get(name);
            if (natives != null) {
                T result = getter.apply(natives);
                if (result != null) return result;
            }
            int dot = name.lastIndexOf('.');
            if (dot < 0) return null;
            name = name.substring(0, dot);
        }
    }

    /**
     * A builtin native of any module, by name only: the natives of the tdk were registered for
     * all modules by its project files before natives were scoped to modules, so programs may
     * declare them in their own modules.
     */
    public static <T> T anyBuiltin(java.util.function.Function<ModuleNatives, T> getter) {
        for (ModuleNatives natives : builtins().values()) {
            T result = getter.apply(natives);
            if (result != null) return result;
        }
        return null;
    }
}
