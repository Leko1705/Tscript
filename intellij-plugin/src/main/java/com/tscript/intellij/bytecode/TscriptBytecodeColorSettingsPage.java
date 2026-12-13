package com.tscript.intellij.bytecode;

import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.fileTypes.SyntaxHighlighter;
import com.intellij.openapi.options.colors.AttributesDescriptor;
import com.intellij.openapi.options.colors.ColorDescriptor;
import com.intellij.openapi.options.colors.ColorSettingsPage;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.Map;

import static com.tscript.intellij.bytecode.TscriptBytecodeSyntaxHighlighter.*;

public class TscriptBytecodeColorSettingsPage implements ColorSettingsPage {

    private static final AttributesDescriptor[] DESCRIPTORS = {
            new AttributesDescriptor("Section", SECTION),
            new AttributesDescriptor("Header value", HEADER_VALUE),
            new AttributesDescriptor("Opcode", OPCODE),
            new AttributesDescriptor("Constant pool tag", POOL_TAG),
            new AttributesDescriptor("Modifier", MODIFIER),
            new AttributesDescriptor("Function or class", DECLARATION),
            new AttributesDescriptor("Attribute (stack=, ref:, ...)", ATTRIBUTE),
            new AttributesDescriptor("Builtin", BUILTIN),
            new AttributesDescriptor("String", STRING),
            new AttributesDescriptor("Number", NUMBER),
            new AttributesDescriptor("Identifier", IDENTIFIER),
            new AttributesDescriptor("Braces and Operators//Parentheses", PARENTHESES),
            new AttributesDescriptor("Braces and Operators//Brackets", BRACKETS),
            new AttributesDescriptor("Braces and Operators//Braces", BRACES),
            new AttributesDescriptor("Braces and Operators//Comma", COMMA),
            new AttributesDescriptor("Braces and Operators//Operator sign", OPERATOR),
            new AttributesDescriptor("Empty marker", COMMENT),
    };

    static final String DEMO = """
            magic: 0xDEAD
            module-name: main
            source: src/main.tscript
            minor: 0
            major: 14
            entrypoint: 1

            globals:
            \tconst square PUBLIC
            \tvar use#0 PRIVATE

            constant-pool:
            \t0 STRING "squares: "
            \t1 INTEGER 10

            0 square stack=2, locals=1, params=[x]
            \t0 NEW_LINE 1
            \t1 STORE_LOCAL 0
            \t2 LOAD_LOCAL 0
            \t3 LOAD_LOCAL 0
            \t4 MUL
            \t5 RETURN
            \tlocals:
            \t\t0 x [2, 6)

            1 __main__ stack=3, locals=0, params=[]
            \t0 LOAD_VIRTUAL 0
            \t1 STORE_GLOBAL 0
            \t2 NEW_LINE 3
            \t3 LOAD_CONST 0
            \t4 LOAD_BUILTIN Function<print>
            \t5 CALL_INPLACE 1
            \t6 POP
            \t7 PUSH_NULL
            \t8 RETURN

            0 Point: -1 {
            \tconstructor:[ref:2, PUBLIC]
            \tstaticBlock:[ref=-1]
            \tx PUBLIC
            \tstatic origin PRIVATE
            }
            """;

    @Override
    public @Nullable Icon getIcon() {
        return TscriptIcons.FILE;
    }

    @Override
    public @NotNull SyntaxHighlighter getHighlighter() {
        return new TscriptBytecodeSyntaxHighlighter();
    }

    @Override
    public @NotNull String getDemoText() {
        return DEMO;
    }

    @Override
    public @Nullable Map<String, TextAttributesKey> getAdditionalHighlightingTagToDescriptorMap() {
        return null;
    }

    @Override
    public AttributesDescriptor @NotNull [] getAttributeDescriptors() {
        return DESCRIPTORS;
    }

    @Override
    public ColorDescriptor @NotNull [] getColorDescriptors() {
        return ColorDescriptor.EMPTY_ARRAY;
    }

    @Override
    public @NotNull String getDisplayName() {
        return "Tscript Bytecode";
    }
}
