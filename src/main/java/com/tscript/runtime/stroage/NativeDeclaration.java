package com.tscript.runtime.stroage;

import com.tscript.runtime.typing.Parameters;
import com.tscript.runtime.typing.TObject;
import com.tscript.runtime.utils.Conversion;
import com.tscript.runtime.utils.Tuple;

/**
 * A {@code native function} declared in a module: the name of the implementation and the
 * parameters with their default values as declared in Tscript. {@code LOAD_NATIVE} refers
 * to it by its index in the module's native table.
 */
public final class NativeDeclaration {

    private final String name;
    private final Tuple<String, Integer>[] parameterRefs;
    private volatile Parameters parameters;

    /**
     * @param name the name of the native function
     * @param parameterRefs the parameter names with the pool addresses of their default
     *                      values ({@code -1} if a parameter has no default value)
     */
    public NativeDeclaration(String name, Tuple<String, Integer>[] parameterRefs) {
        this.name = name;
        this.parameterRefs = parameterRefs;
    }

    public String getName() {
        return name;
    }

    /** The declared parameters; the default values are loaded from the pool on first use. */
    public Parameters getParameters(Pool pool) {
        Parameters p = parameters;
        if (p == null) {
            p = Parameters.newInstance();
            for (Tuple<String, Integer> parameter : parameterRefs) {
                TObject defaultValue = null;
                if (parameter.getSecond() != -1) {
                    byte[] addr = Conversion.to2Bytes(parameter.getSecond());
                    defaultValue = pool.loadConstant(addr[0], addr[1]);
                }
                p.add(parameter.getFirst(), defaultValue);
            }
            parameters = p;
        }
        return p;
    }
}
