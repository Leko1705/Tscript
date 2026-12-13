package com.tscript.compiler.impl.utils;

import com.tscript.compiler.source.tree.Modifier;
import com.tscript.compiler.source.tree.Operation;
import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.source.utils.Location;

import java.util.List;

/**
 * Helper class for fast accessing the different compile time errors.
 * @since 1.0
 * @author Lennart Köhler
 */
public class Errors {

    private Errors(){}

    public static CompileException alreadyDefinedError(String name, Location location){
        return new CompileException("'" + name + "' already defined", location, Phase.CHECKING);
    }

    public static CompileException operatorFunctionCanNotBeStatic(Location location){
        return new CompileException("operator functions can not be static", location, Phase.CHECKING);
    }

    public static CompileException unknownOperatorFunction(String name, java.util.Collection<String> known, Location location){
        return new CompileException("'" + name + "' is no operator function (operator functions: "
                + String.join(", ", new java.util.TreeSet<>(known)) + ")", location, Phase.CHECKING);
    }

    public static CompileException invalidOperatorSignature(String name, int parameterCount, Location location){
        return new CompileException("operator function '" + name + "' must have "
                + (parameterCount == 0 ? "no parameters" : parameterCount + " parameters"), location, Phase.CHECKING);
    }

    public static CompileException nativeClassCanNotExtend(Location location){
        return new CompileException("native classes can not extend other classes", location, Phase.CHECKING);
    }

    public static CompileException nativeConstructorOutsideOfNativeClass(Location location){
        return new CompileException("native constructors are only allowed in native classes", location, Phase.CHECKING);
    }

    public static CompileException nativeFieldOutsideOfNativeClass(Location location){
        return new CompileException("native fields are only allowed in native classes", location, Phase.CHECKING);
    }

    public static CompileException nativeFieldCanNotBeInitialized(Location location){
        return new CompileException("native fields can not be initialized", location, Phase.CHECKING);
    }

    public static CompileException nativeClassConstructorMustCallSuper(Location location){
        return new CompileException("the constructor of a native class must call the native constructor with ': super(...)'", location, Phase.CHECKING);
    }

    public static CompileException canNotAccessOuterLocal(String name, Location location){
        return new CompileException("can not access '" + name + "': local variables of an enclosing function are not accessible (pass it as a parameter or use a closure)", location, Phase.CHECKING);
    }

    public static CompileException invalidAssignmentTarget(Location location){
        return new CompileException("can not assign to this expression (only to variables, members and items of containers)", location, Phase.CHECKING);
    }

    public static CompileException assignmentIsNotAnExpression(Location location){
        return new CompileException("an assignment is a statement and can not be used as a value (e.g. in x = y = 1)", location, Phase.CHECKING);
    }

    public static CompileException canNotAssignToBuiltin(String name, Location location){
        return new CompileException("can not assign to the builtin '" + name + "'", location, Phase.CHECKING);
    }

    public static CompileException constantMustBeInitialized(Location location){
        return new CompileException("constant must be initialized", location, Phase.CHECKING);
    }

    public static CompileException canNotBreakOutOfLoop(Location location){
        return new CompileException("can not break out of loop", location, Phase.CHECKING);
    }

    public static CompileException canNotContinueOutOfLoop(Location location){
        return new CompileException("can not continue out of loop", location, Phase.CHECKING);
    }

    public static CompileException canNotReturnOutOfFunction(Location location){
        return new CompileException("can not return out of Function", location, Phase.CHECKING);
    }

    public static CompileException canNotUseThisOutOfClassOrFunction(Location location){
        return new CompileException("can not use 'this' out of class or unbound-function", location, Phase.CHECKING);
    }

    public static CompileException canNotUseSuperOutOfClass(Location location){
        return new CompileException("can not use 'super' out of class", location, Phase.CHECKING);
    }

    public static CompileException notIterable(String type, Location location){
        return new CompileException("<" + type + "> is not iterable", location, Phase.CHECKING);
    }

    public static CompileException notAccessible(String type, Location location){
        return new CompileException("<" + type + "> is not accessible", location, Phase.CHECKING);
    }

    public static CompileException notCallable(String type, Location location){
        return new CompileException("<" + type + "> is not callable", location, Phase.CHECKING);
    }

    public static CompileException requiredButGotType(List<String> requiredType, String gotType, Location location){
        StringBuilder sb = new StringBuilder();
        for (String type : requiredType)
            sb.append("<").append(type).append("> ");
        return new CompileException(sb + "expected but got <" + gotType + ">", location, Phase.CHECKING);
    }

    public static CompileException canNotOperate(String left, String right, Operation operation, Location location){
        String msg = canNotOperateMessage(left, right, operation);
        return new CompileException(msg, location, Phase.CHECKING);
    }

    private static String canNotOperateMessage(String left, String right, Operation operation){
        return "can not perform '" + operation.encoding + "' on <" + left + "> and <" + right + ">";
    }

    public static CompileException canNotAccessInstanceMemberOfEnclosingClass(String name, Location location){
        return new CompileException("can not access '" + name + "': only the static members of an enclosing class are accessible in a nested class", location, Phase.CHECKING);
    }

    public static CompileException canNotUseVariableBeforeDeclaration(String name, Location location){
        return new CompileException("variable '" + name + "' is used before its declaration", location, Phase.CHECKING);
    }

    public static CompileException canNotUseVariableInItsInitializer(String name, Location location){
        return new CompileException("variable '" + name + "' is used in its own initializer", location, Phase.CHECKING);
    }

    public static CompileException canNotFindSymbol(String name, Location location){
        return new CompileException("can not find symbol '" + name + "'", location, Phase.CHECKING);
    }

    public static CompileException useConflictsWithDeclaration(String name, Location location){
        return new CompileException("use of '" + name + "' conflicts with a declaration of the same name in this scope", location, Phase.CHECKING);
    }

    public static CompileException useConflictsWithUse(String name, Location location){
        return new CompileException("use of '" + name + "' conflicts with another use directive importing '" + name + "' in this scope", location, Phase.CHECKING);
    }

    public static CompileException useConflictsWithBuiltin(String name, Location location){
        return new CompileException("use of '" + name + "' conflicts with the builtin '" + name + "'", location, Phase.CHECKING);
    }

    public static CompileException notANamespace(String name, Location location){
        return new CompileException("'" + name + "' is not a namespace", location, Phase.CHECKING);
    }

    public static CompileException canNotUseNamespaceOfImport(String name, Location location){
        return new CompileException("can not use all names of '" + name + "': its members are not known at compile time"
                + " (it belongs to an imported module), use the names individually (e.g. 'use " + name + ".f;')", location, Phase.CHECKING);
    }

    public static CompileException usedBeforeUseDirective(String name, Location location){
        return new CompileException("'" + name + "' is used before the use directive that imports it", location, Phase.CHECKING);
    }

    public static CompileException canNotFindClass(String name, Location location) {
        return new CompileException("can not find class '" + name + "'", location, Phase.CHECKING);
    }

    public static CompileException canNotAccessFromStaticContext(Location location) {
        return new CompileException("can not access non static member from static imageKey", location, Phase.CHECKING);
    }

    public static CompileException canNotUseThisFromStaticContext(Location location) {
        return new CompileException("can not use keyword 'this' from static imageKey", location, Phase.CHECKING);
    }

    public static CompileException canNotUseSuperFromStaticContext(Location location) {
        return new CompileException("can not use keyword 'super' from static imageKey", location, Phase.CHECKING);
    }

    public static CompileException missingDigitOnRadixSpecs(Location location){
        return new CompileException("missing digit while using radix on integer", location, Phase.PARSING);
    }

    public static CompileException invalidDigitOnRadixSpecs(Location location){
        return new CompileException("invalid digit while using radix on integer", location, Phase.PARSING);
    }

    public static CompileException invalidFraction(Location location){
        return new CompileException("invalid fraction", location, Phase.PARSING);
    }

    public static CompileException missingSymbol(Location location, String s) {
        return new CompileException("missing symbol '" + s + "'", location, Phase.PARSING);
    }

    public static CompileException invalidEscapeCharacter(Location location) {
        return new CompileException("invalid escape character", location, Phase.PARSING);
    }

    public static CompileException invalidEscapeCharacter(Location location, char c) {
        return new CompileException("invalid escape sequence '\\" + c + "' (valid are \\\\, \\\", \\/, \\b, \\f, \\n, \\r, \\t and \\uXXXX)", location, Phase.PARSING);
    }

    public static CompileException invalidUnicodeEscape(Location location) {
        return new CompileException("invalid unicode escape sequence: '\\u' must be followed by four hexadecimal digits", location, Phase.PARSING);
    }

    public static CompileException unterminatedString(Location location) {
        return new CompileException("string literal not terminated before the end of the line", location, Phase.PARSING);
    }

    public static CompileException missingExponentDigits(Location location) {
        return new CompileException("missing digits in the exponent of a number", location, Phase.PARSING);
    }

    public static CompileException integerLiteralTooLarge(Location location) {
        return new CompileException("integer literal too large (Integers have 32 bits; write a Real like 3000000000.0 instead)", location, Phase.PARSING);
    }

    public static CompileException unexpectedToken(Location location, char c) {
        return new CompileException("unexpected token '" + c + "'", location, Phase.PARSING);
    }

    public static CompileException canNotReturnFromConstructor(Location location) {
        return new CompileException("can not return from constructor", location, Phase.CHECKING);
    }

    public static CompileException invalidSuperAccessFound(Location location, String currentClassName) {
        return new CompileException("can out use 'super' because '" + currentClassName + "' has no super class", location, Phase.CHECKING);
    }

    public static CompileException noSuchMemberFound(Location location, String className, String memberName){
        return new CompileException("<" + className + "> has no member '" + memberName + "'", location, Phase.CHECKING);
    }

    public static CompileException memberIsNotVisible(Location location, Modifier givenVisibility, String memberName) {
        return new CompileException("member '" + memberName + "' has " + givenVisibility.name + " access", location, Phase.CHECKING);
    }

    public static CompileException hasInfiniteInheritance(Location location) {
        return new CompileException("infinite inheritance cycle", location, Phase.CHECKING);
    }

    public static CompileException canNotDefineOutOfAbstractClass(Location location) {
        return new CompileException("can not define abstract function out of abstract class", location, Phase.CHECKING);
    }

    public static CompileException canNotUsePrivateOnAbstract(Location location) {
        return new CompileException("abstract function must not be private", location, Phase.CHECKING);
    }

    public static CompileException canNotUseStaticOnAbstract(Location location) {
        return new CompileException("abstract method must not be static", location, Phase.CHECKING);
    }

    public static CompileException canNotAssignToCallResult(Location location) {
        return new CompileException("can not assign to a call value", location, Phase.CHECKING);
    }

    public static CompileException canNotReassignToConstant(Location location) {
        return new CompileException("can not reassign to constant", location, Phase.CHECKING);
    }

    public static CompileException canNotUseBeforeConstructorCalled(Location location, String what){
        return new CompileException("can not use '" + what + "' before constructor", location, Phase.CHECKING);
    }
}
