package com.tscript.compiler.impl.generation.compiled;

import java.util.List;

/**
 * A {@code native function} declaration of a module: the name the runtime looks the
 * implementation up by, and the parameters (with default values) declared in Tscript.
 */
public record CompiledNative(String name, List<CompiledFunction.Parameter> parameters) {
}
