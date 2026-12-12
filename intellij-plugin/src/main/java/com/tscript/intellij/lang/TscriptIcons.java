package com.tscript.intellij.lang;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.util.IconLoader;

import javax.swing.*;

public final class TscriptIcons {

    public static final Icon FILE = IconLoader.getIcon("/icons/tscript.svg", TscriptIcons.class);
    public static final Icon PROJECT_FILE = IconLoader.getIcon("/icons/tscriptProject.svg", TscriptIcons.class);
    public static final Icon RUN_CONFIGURATION = IconLoader.getIcon("/icons/tscriptRun.svg", TscriptIcons.class);

    public static final Icon FUNCTION = AllIcons.Nodes.Function;
    public static final Icon METHOD = AllIcons.Nodes.Method;
    public static final Icon ABSTRACT_METHOD = AllIcons.Nodes.AbstractMethod;
    public static final Icon CLASS = AllIcons.Nodes.Class;
    public static final Icon ABSTRACT_CLASS = AllIcons.Nodes.AbstractClass;
    public static final Icon ENUM = AllIcons.Nodes.Enum;
    public static final Icon NAMESPACE = AllIcons.Nodes.Package;
    /** A module is a Tscript file: it has the icon of the files. */
    public static final Icon MODULE = FILE;
    /** A folder with an {@code __init__.tscript}. */
    public static final Icon PACKAGE = AllIcons.Nodes.Package;
    public static final Icon FIELD = AllIcons.Nodes.Field;
    public static final Icon CONSTANT = AllIcons.Nodes.Constant;
    public static final Icon VARIABLE = AllIcons.Nodes.Variable;
    public static final Icon PARAMETER = AllIcons.Nodes.Parameter;
    public static final Icon LAMBDA = AllIcons.Nodes.Lambda;
    public static final Icon CONSTRUCTOR = AllIcons.Nodes.ClassInitializer;

    /** The file of a package's own module. */
    private static final String PACKAGE_MODULE_FILE = com.tscript.intellij.psi.TscriptFile.INIT_FILE_NAME;

    /** The icon of the module of a file: the package icon for a package's {@code __init__.tscript}, else the Tscript icon. */
    public static Icon moduleIcon(@org.jetbrains.annotations.Nullable com.intellij.psi.PsiFile file) {
        if (file == null) return MODULE;
        com.intellij.psi.PsiFile original = file.getOriginalFile();
        return PACKAGE_MODULE_FILE.equals(original.getName()) ? PACKAGE : MODULE;
    }

    private TscriptIcons() {
    }
}
