package com.tscript.runtime.tni;

/**
 * The natives of a module: the Java implementations of its {@code native function} and
 * {@code native class} declarations, the counterpart of the {@code PyInit_<name>} function of
 * a Python extension module.
 * <p>
 * A package of a library root ships its natives in jars (e.g. {@code regex/bin/regex.jar}),
 * which register their implementations of this interface as Java services: the jar lists the
 * implementing classes in {@code META-INF/services/com.tscript.runtime.tni.NativeModule}.
 * Natives are looked up in the registry of the module that declares them, then in the
 * registries of the packages it is part of ({@code regex} for the module {@code regex.foo}).
 * <pre>
 * public final class RegexNatives implements NativeModule {
 *     public String module() { return "regex"; }
 *     public void register(NativeRegistry registry) {
 *         registry.function(new NativeMatches());
 *     }
 * }
 * </pre>
 */
public interface NativeModule {

    /**
     * @return the module whose natives these are, e.g. {@code regex}: the package of the jar
     * or a module of it (e.g. {@code regex.foo})
     */
    String module();

    /** Registers the natives of the module. */
    void register(NativeRegistry registry);
}
