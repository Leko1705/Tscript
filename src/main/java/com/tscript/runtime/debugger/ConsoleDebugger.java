package com.tscript.runtime.debugger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A command line debugger: stops at the first line of the program and then reads
 * commands (type {@code help}).
 */
public class ConsoleDebugger implements Debugger {

    private static final String YELLOW = "\u001B[33m";
    private static final String RESET = "\u001B[0m";

    private final BufferedReader in;
    private final PrintStream out;

    public ConsoleDebugger() {
        this(System.in, System.out);
    }

    public ConsoleDebugger(InputStream in, PrintStream out) {
        this.in = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        this.out = out;
    }

    @Override
    public void onStart(DebugSession session) {
        // stop at the first line
        session.pause();
    }

    @Override
    public void onStop(StopEvent event, DebugSession session) {
        out.print(YELLOW);
        out.println("stopped (" + event.reason().name().toLowerCase() + ") in thread " + event.threadId()
                + " at " + event.module() + ":" + event.line()
                + (event.error() == null ? "" : " with error: " + event.error()));
        out.println("type 'help' for the commands");

        long thread = event.threadId();
        int frame = 0;
        while (true) {
            out.print("~ ");
            String line;
            try {
                line = in.readLine();
            }
            catch (IOException e) {
                line = null;
            }
            if (line == null) {
                out.print(RESET);
                session.resume();
                return;
            }
            line = line.strip();
            String command = line.contains(" ") ? line.substring(0, line.indexOf(' ')) : line;
            String argument = line.substring(command.length()).strip();

            try {
                switch (command) {
                    case "s", "step", "over" -> {
                        out.print(RESET);
                        session.stepOver(thread);
                        return;
                    }
                    case "i", "into" -> {
                        out.print(RESET);
                        session.stepInto(thread);
                        return;
                    }
                    case "o", "out" -> {
                        out.print(RESET);
                        session.stepOut(thread);
                        return;
                    }
                    case "r", "resume" -> {
                        out.print(RESET);
                        session.resume();
                        return;
                    }
                    case "q", "quit" -> {
                        out.print(RESET);
                        session.terminate();
                        return;
                    }
                    case "t", "threads" -> {
                        for (DebugSession.ThreadInfo info : session.getThreads())
                            out.println((info.id() == thread ? "* " : "  ") + info.id() + " " + info.name());
                    }
                    case "thread" -> {
                        thread = Long.parseLong(argument);
                        frame = 0;
                        printFrames(session, thread, frame);
                    }
                    case "bt", "frames" -> printFrames(session, thread, frame);
                    case "f", "frame" -> {
                        frame = Integer.parseInt(argument);
                        printVariables(session.getVariables(thread, frame), "");
                    }
                    case "v", "vars" -> printVariables(session.getVariables(thread, frame), "");
                    case "x", "expand" -> printVariables(session.getChildren(Integer.parseInt(argument)), "");
                    case "e", "eval" -> {
                        DebugSession.Value value = session.evaluate(thread, frame, argument);
                        out.println(describe(value));
                    }
                    case "b", "break" -> {
                        BreakPoint breakPoint = parseBreakPoint(argument, event.module());
                        session.addBreakPoint(breakPoint);
                        out.println("breakpoint at " + breakPoint);
                    }
                    case "d", "delete" -> {
                        BreakPoint breakPoint = parseBreakPoint(argument, event.module());
                        session.removeBreakPoint(breakPoint);
                        out.println("removed breakpoint at " + breakPoint);
                    }
                    case "bl", "breakpoints" -> session.getBreakPoints().forEach(out::println);
                    case "h", "help" -> help();
                    case "" -> { }
                    default -> out.println("unknown command '" + command + "'; type 'help'");
                }
            }
            catch (EvaluationException e) {
                out.println("error: " + e.getMessage());
            }
            catch (RuntimeException e) {
                out.println("invalid command: " + e.getMessage());
            }
        }
    }

    @Override
    public void onExit(int exitCode) {
        out.print(RESET);
    }

    /** {@code 12} (in the current module) or {@code module:12} */
    private static BreakPoint parseBreakPoint(String argument, String currentModule) {
        int colon = argument.lastIndexOf(':');
        if (colon < 0) return BreakPoint.of(currentModule, Integer.parseInt(argument));
        return BreakPoint.of(argument.substring(0, colon), Integer.parseInt(argument.substring(colon + 1)));
    }

    private void printFrames(DebugSession session, long thread, int current) {
        for (DebugSession.FrameInfo info : session.getFrames(thread)) {
            out.println((info.index() == current ? "* " : "  ") + info.index() + " " + info.name()
                    + (info.isNative() ? " (native)" : " (" + info.module() + ":" + info.line() + ")"));
        }
    }

    private void printVariables(List<DebugSession.Variable> variables, String indent) {
        for (DebugSession.Variable variable : variables) {
            out.println(indent + variable.name() + " = " + describe(variable.value()));
        }
    }

    private static String describe(DebugSession.Value value) {
        return value.display() + " (" + value.type() + ")" + (value.hasChildren() ? " [x " + value.id() + "]" : "");
    }

    private void help() {
        out.print("""
                s/step/over     step over: to the next line of this function
                i/into          step into called functions
                o/out           step out of this function
                r/resume        continue the program
                q/quit          end the program
                t/threads       list the threads; 'thread <id>' selects one
                bt/frames       show the frames of the selected thread
                f/frame <n>     select a frame and show its variables
                v/vars          show the variables of the selected frame
                x/expand <id>   show the children of a value ([x <id>])
                e/eval <expr>   evaluate an expression in the selected frame
                b/break [module:]<line>   add a breakpoint
                d/delete [module:]<line>  remove a breakpoint
                bl/breakpoints  list the breakpoints
                """);
    }
}
