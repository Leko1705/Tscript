package com.tscript.intellij.psi;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Declarations that act as types: classes, enums and namespaces. */
public interface TscriptTypeDeclaration extends TscriptNamedElement {

    /** The members declared directly in this type (no inherited members, no constructor). */
    @NotNull List<TscriptNamedElement> getMembers();
}
