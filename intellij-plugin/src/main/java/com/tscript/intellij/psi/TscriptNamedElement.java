package com.tscript.intellij.psi;

import com.intellij.psi.PsiNameIdentifierOwner;

/** A declaration with a name: function, class, variable, parameter, ... */
public interface TscriptNamedElement extends PsiNameIdentifierOwner {

    /** A short human readable kind like "function" or "class", used in UI texts. */
    String getKindName();
}
