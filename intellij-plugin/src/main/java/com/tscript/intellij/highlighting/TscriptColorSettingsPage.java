package com.tscript.intellij.highlighting;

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

import static java.util.Map.entry;

public class TscriptColorSettingsPage implements ColorSettingsPage {

    private static final AttributesDescriptor[] DESCRIPTORS = {
            new AttributesDescriptor("Keywords//Keyword", TscriptColors.KEYWORD),
            new AttributesDescriptor("Keywords//Operator keyword (and, or, not, typeof, ...)", TscriptColors.OPERATOR_KEYWORD),
            new AttributesDescriptor("Keywords//Visibility label", TscriptColors.VISIBILITY_LABEL),
            new AttributesDescriptor("Literals//String", TscriptColors.STRING),
            new AttributesDescriptor("Literals//Valid escape sequence", TscriptColors.VALID_ESCAPE),
            new AttributesDescriptor("Literals//Invalid escape sequence", TscriptColors.INVALID_ESCAPE),
            new AttributesDescriptor("Literals//Number", TscriptColors.NUMBER),
            new AttributesDescriptor("Comments//Line comment", TscriptColors.LINE_COMMENT),
            new AttributesDescriptor("Comments//Block comment", TscriptColors.BLOCK_COMMENT),
            new AttributesDescriptor("Braces and Operators//Operator sign", TscriptColors.OPERATOR),
            new AttributesDescriptor("Braces and Operators//Parentheses", TscriptColors.PARENTHESES),
            new AttributesDescriptor("Braces and Operators//Brackets", TscriptColors.BRACKETS),
            new AttributesDescriptor("Braces and Operators//Braces", TscriptColors.BRACES),
            new AttributesDescriptor("Braces and Operators//Dot", TscriptColors.DOT),
            new AttributesDescriptor("Braces and Operators//Comma", TscriptColors.COMMA),
            new AttributesDescriptor("Braces and Operators//Semicolon", TscriptColors.SEMICOLON),
            new AttributesDescriptor("Identifiers//Default", TscriptColors.IDENTIFIER),
            new AttributesDescriptor("Identifiers//Function declaration", TscriptColors.FUNCTION_DECLARATION),
            new AttributesDescriptor("Identifiers//Function call", TscriptColors.FUNCTION_CALL),
            new AttributesDescriptor("Identifiers//Method declaration", TscriptColors.METHOD_DECLARATION),
            new AttributesDescriptor("Identifiers//Method call", TscriptColors.METHOD_CALL),
            new AttributesDescriptor("Identifiers//Static method declaration", TscriptColors.STATIC_METHOD_DECLARATION),
            new AttributesDescriptor("Identifiers//Static method call", TscriptColors.STATIC_METHOD),
            new AttributesDescriptor("Identifiers//Builtin function", TscriptColors.BUILTIN_FUNCTION),
            new AttributesDescriptor("Identifiers//Operator function (__str__)", TscriptColors.OPERATOR_FUNCTION),
            new AttributesDescriptor("Identifiers//Unquoted dictionary key (web-tscript mode)", TscriptColors.WEB_DICTIONARY_KEY),
            new AttributesDescriptor("Identifiers//Class", TscriptColors.CLASS_NAME),
            new AttributesDescriptor("Identifiers//Builtin type", TscriptColors.BUILTIN_TYPE),
            new AttributesDescriptor("Identifiers//Namespace", TscriptColors.NAMESPACE),
            new AttributesDescriptor("Identifiers//Module", TscriptColors.MODULE),
            new AttributesDescriptor("Identifiers//Enum constant", TscriptColors.ENUM_CONSTANT),
            new AttributesDescriptor("Identifiers//Parameter", TscriptColors.PARAMETER),
            new AttributesDescriptor("Identifiers//Named argument", TscriptColors.NAMED_ARGUMENT),
            new AttributesDescriptor("Identifiers//Local variable", TscriptColors.LOCAL_VARIABLE),
            new AttributesDescriptor("Identifiers//Global variable", TscriptColors.GLOBAL_VARIABLE),
            new AttributesDescriptor("Identifiers//Constant", TscriptColors.CONSTANT),
            new AttributesDescriptor("Identifiers//Field", TscriptColors.FIELD),
            new AttributesDescriptor("Identifiers//Static field", TscriptColors.STATIC_FIELD),
            new AttributesDescriptor("Bad character", TscriptColors.BAD_CHARACTER),
    };

    private static final Map<String, TextAttributesKey> TAGS = Map.ofEntries(
            entry("fd", TscriptColors.FUNCTION_DECLARATION),
            entry("fc", TscriptColors.FUNCTION_CALL),
            entry("md", TscriptColors.METHOD_DECLARATION),
            entry("mc", TscriptColors.METHOD_CALL),
            entry("smd", TscriptColors.STATIC_METHOD_DECLARATION),
            entry("sm", TscriptColors.STATIC_METHOD),
            entry("bf", TscriptColors.BUILTIN_FUNCTION),
            entry("of", TscriptColors.OPERATOR_FUNCTION),
            entry("cn", TscriptColors.CLASS_NAME),
            entry("bt", TscriptColors.BUILTIN_TYPE),
            entry("ns", TscriptColors.NAMESPACE),
            entry("mod", TscriptColors.MODULE),
            entry("ec", TscriptColors.ENUM_CONSTANT),
            entry("p", TscriptColors.PARAMETER),
            entry("na", TscriptColors.NAMED_ARGUMENT),
            entry("lv", TscriptColors.LOCAL_VARIABLE),
            entry("gv", TscriptColors.GLOBAL_VARIABLE),
            entry("c", TscriptColors.CONSTANT),
            entry("f", TscriptColors.FIELD),
            entry("sf", TscriptColors.STATIC_FIELD),
            entry("vl", TscriptColors.VISIBILITY_LABEL),
            entry("ve", TscriptColors.VALID_ESCAPE)
    );

    @Override
    public @Nullable Icon getIcon() {
        return TscriptIcons.FILE;
    }

    @Override
    public @NotNull SyntaxHighlighter getHighlighter() {
        return new TscriptSyntaxHighlighter();
    }

    @Override
    public @NotNull String getDemoText() {
        return """
                module <mod>demo</mod>;

                import <mod>utils</mod>;

                #* A block comment *#
                const <c>LIMIT</c> = 0xFF;
                var <gv>counter</gv> = 0;

                enum <cn>Color</cn> { <ec>RED</ec>, <ec>GREEN</ec>, <ec>BLUE</ec> }

                namespace <ns>geometry</ns> {
                    function <fd>square</fd>(<p>x</p>) { return <p>x</p> ^ 2; }
                }

                abstract class <cn>Shape</cn> {
                <vl>public</vl>:
                    static var <sf>count</sf> = 0;
                    var <f>name</f>;

                    constructor(<p>name</p>) {
                        this.<f>name</f> = <p>name</p>;
                        <sf>count</sf> += 1;
                    }

                    abstract function <md>area</md>;

                    static function <smd>describe</smd>(<p>shape</p>) {
                        return "Shape " + <p>shape</p>.<f>name</f> + "<ve>\\n</ve>";
                    }
                }

                class <cn>Circle</cn> : <cn>Shape</cn> {
                <vl>public</vl>:
                    var <f>radius</f>;
                    constructor(<p>radius</p> = 1.5) : super("circle") {
                        this.<f>radius</f> = <p>radius</p>;
                    }
                    overridden function <md>area</md>(): <bt>Real</bt> {
                        return 3.14159 * <ns>geometry</ns>.<fc>square</fc>(<f>radius</f>);
                    }
                    operator function <of>__str__</of>() { return "circle " + <f>radius</f>; }
                }

                function <fd>main</fd>() {
                    var <lv>shapes</lv> = [<cn>Circle</cn>(<na>radius</na> = 2), <cn>Circle</cn>()];
                    for var <lv>s</lv> in <lv>shapes</lv> do {
                        if <lv>s</lv> typeof <cn>Circle</cn> and not (<lv>s</lv>.<mc>area</mc>() > <c>LIMIT</c>) then
                            <bf>print</bf>(<bt>String</bt>(<lv>s</lv>.<mc>area</mc>()));
                        <bf>print</bf>(<cn>Shape</cn>.<sm>describe</sm>(<lv>s</lv>));
                    }
                    var <lv>f</lv> = function [<p>k</p> = 2](<p>x</p>) { return <p>x</p> * <p>k</p>; };
                    try <bf>print</bf>({1: true, null: "text"}[null]); catch var <lv>e</lv> do <bf>print</bf>(<lv>e</lv>);
                    switch <gv>counter</gv> then {
                        case 0 do <bf>print</bf>("zero");
                        default <bf>print</bf>("many");
                    }
                }
                """;
    }

    @Override
    public @Nullable Map<String, TextAttributesKey> getAdditionalHighlightingTagToDescriptorMap() {
        return TAGS;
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
        return "Tscript";
    }
}
