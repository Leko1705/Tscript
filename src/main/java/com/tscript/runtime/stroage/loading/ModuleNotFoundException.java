package com.tscript.runtime.stroage.loading;

/** No root has a module with the name. */
public class ModuleNotFoundException extends ModuleLoadingException {

    public ModuleNotFoundException(String message) {
        super(message);
    }
}
