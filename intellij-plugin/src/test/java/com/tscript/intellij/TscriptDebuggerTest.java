package com.tscript.intellij;

import com.intellij.execution.RunManager;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.CapturingProcessHandler;
import com.intellij.execution.process.ProcessOutput;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.util.net.NetUtils;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator;
import com.intellij.xdebugger.frame.XExecutionStack;
import com.intellij.xdebugger.frame.XValue;
import com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider;
import com.tscript.intellij.debugger.TscriptLineBreakpointType;
import com.tscript.intellij.debugger.TscriptStackFrame;
import com.tscript.intellij.debugger.TscriptSuspendContext;
import com.tscript.intellij.debugger.TscriptValue;
import com.tscript.intellij.run.TscriptCommandLineState;
import com.tscript.intellij.run.TscriptRunConfiguration;
import com.tscript.intellij.run.TscriptRunConfigurationType;
import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.Debugger;
import com.tscript.runtime.debugger.StopEvent;
import com.tscript.runtime.debugger.remote.DebugClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class TscriptDebuggerTest extends BasePlatformTestCase {

    private static final String PROGRAM = """
            module main;
            # adds the numbers
            function sum(values) {
                var total = 0;
                for var v in values do {
                    total += v;
                }
                return total;
            }

            print(sum([1, 2, 3]));
            """;

    public void testBreakpointsOnlyOnCode() {
        VirtualFile file = myFixture.configureByText("main.tscript", PROGRAM).getVirtualFile();
        TscriptLineBreakpointType type = new TscriptLineBreakpointType();
        assertFalse(type.canPutAt(file, 1, getProject()));  // comment
        assertTrue(type.canPutAt(file, 3, getProject()));   // var total = 0;
        assertFalse(type.canPutAt(file, 6, getProject()));  // }
        assertFalse(type.canPutAt(file, 9, getProject()));  // empty line
        VirtualFile other = myFixture.configureByText("notes.txt", "text").getVirtualFile();
        assertFalse(type.canPutAt(other, 0, getProject()));
    }

    public void testExpressionsHaveNoErrors() {
        myFixture.configureByText("main.tscript", PROGRAM);
        var fragment = TscriptDebuggerEditorsProvider.INSTANCE.createDocument(getProject(),
                com.intellij.xdebugger.impl.breakpoints.XExpressionImpl.fromText("total + undefinedName"), (XSourcePosition) null,
                com.intellij.xdebugger.evaluation.EvaluationMode.EXPRESSION);
        var psi = com.intellij.psi.PsiDocumentManager.getInstance(getProject()).getPsiFile(fragment);
        assertTrue(TscriptDebuggerEditorsProvider.isDebuggerFragment(psi));
    }

    /** Debugs a program in its own process, as the debug runner does, and inspects it through the plugin's frames and values. */
    public void testDebugProgramInOwnProcess() throws Exception {
        Path project = createProject();
        Path source = project.resolve("src/main.tscript").toRealPath();
        int port = NetUtils.findAvailableSocketPort();

        TscriptRunConfiguration configuration = (TscriptRunConfiguration) RunManager.getInstance(getProject())
                .createConfiguration("debug", TscriptRunConfigurationType.getInstance().getFactory()).getConfiguration();
        configuration.setProjectFile(project.resolve("project.tsrt").toString());
        configuration.setWorkingDirectory(project.toString());
        GeneralCommandLine commandLine = TscriptCommandLineState.createCommandLine(configuration, port);
        assertTrue(commandLine.getCommandLineString(), commandLine.getParametersList().getList().contains("--debug-port"));

        CompletableFuture<ProcessOutput> output = CompletableFuture.supplyAsync(() -> {
            try {
                return new CapturingProcessHandler(commandLine).runProcess(120_000);
            }
            catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        BlockingQueue<Object> events = new LinkedBlockingQueue<>();
        Debugger debugger = new Debugger() {
            @Override
            public void onStop(StopEvent event, DebugSession session) {
                events.add(event);
            }

            @Override
            public void onExit(int exitCode) {
                events.add("exit " + exitCode);
            }
        };
        DebugClient client = connect(port, debugger, output);
        try {
            client.addBreakPoint(BreakPoint.of(source.toString(), 6));
            client.run();

            StopEvent stop = (StopEvent) events.poll(60, TimeUnit.SECONDS);
            assertNotNull("no stop: " + (output.isDone() ? output.get().getStderr() : ""), stop);
            assertEquals(StopEvent.Reason.BREAKPOINT, stop.reason());

            TscriptSuspendContext context = new TscriptSuspendContext(client, stop);
            XExecutionStack stack = context.getActiveExecutionStack();
            assertNotNull(stack);
            TscriptStackFrame top = (TscriptStackFrame) stack.getTopFrame();
            assertNotNull(top);
            assertEquals("sum", top.getInfo().name());
            XSourcePosition position = top.getSourcePosition();
            assertNotNull(position);
            assertEquals(5, position.getLine());
            assertEquals(LocalFileSystem.getInstance().findFileByNioFile(source), position.getFile());

            List<DebugSession.Variable> variables = client.getVariables(stop.threadId(), 0);
            DebugSession.Variable total = variables.stream().filter(v -> v.name().equals("total")).findFirst().orElseThrow();
            assertEquals("0", total.value().display());
            DebugSession.Variable values = variables.stream().filter(v -> v.name().equals("values")).findFirst().orElseThrow();
            assertTrue(values.value().hasChildren());
            assertNotNull(new TscriptValue(client, total, TscriptValue.Owner.frame(stop.threadId(), 0)).getModifier());
            assertNull(new TscriptValue(client, total, TscriptValue.Owner.none()).getModifier());

            CompletableFuture<String> evaluated = new CompletableFuture<>();
            XDebuggerEvaluator evaluator = top.getEvaluator();
            assertNotNull(evaluator);
            evaluator.evaluate("values[2] * 10;", new XDebuggerEvaluator.XEvaluationCallback() {
                @Override
                public void evaluated(XValue result) {
                    evaluated.complete(((TscriptValue) result).getVariable().value().display());
                }

                @Override
                public void errorOccurred(String errorMessage) {
                    evaluated.complete("error: " + errorMessage);
                }
            }, null);
            assertEquals("30", evaluated.get(30, TimeUnit.SECONDS));

            client.setVariable(stop.threadId(), 0, "total", "100");
            client.removeBreakPoint(BreakPoint.of(source.toString(), 6));
            client.resume();

            ProcessOutput result = output.get(60, TimeUnit.SECONDS);
            assertEquals(result.getStderr(), 0, result.getExitCode());
            assertEquals("106", result.getStdout().strip());
        }
        finally {
            client.close();
        }
    }

    private static DebugClient connect(int port, Debugger debugger, CompletableFuture<ProcessOutput> output) throws Exception {
        long deadline = System.currentTimeMillis() + 60_000;
        while (true) {
            try {
                return DebugClient.connect(port, 500, debugger);
            }
            catch (IOException e) {
                if (output.isDone()) fail("program ended: " + output.get().getStderr());
                if (System.currentTimeMillis() > deadline) throw e;
            }
        }
    }

    private Path createProject() throws IOException {
        Path dir = Files.createTempDirectory("tscript-debug");
        Files.createDirectories(dir.resolve("src"));
        Files.writeString(dir.resolve("src/main.tscript"), PROGRAM);
        Files.writeString(dir.resolve("project.tsrt"), """
                src src
                out out

                run main

                jit off
                """);
        return dir;
    }
}
