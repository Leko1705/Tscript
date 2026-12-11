package com.tscript.intellij;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.docs.TscriptDocsToolWindowFactory;
import com.tscript.intellij.export.RunnableJarExporter;
import com.tscript.intellij.graphics.TscriptGraphicsService;
import com.tscript.intellij.run.TscriptCommandLineState;
import com.tscript.intellij.tdk.TscriptTdk;
import com.tscript.runtime.view.View;
import com.tscript.runtime.view.ViewProtocol;

import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** The documentation, graphics and export features of the IDE. */
public class TscriptIdeToolsTest extends BasePlatformTestCase {

    public void testLanguageReferenceTopics() {
        List<TscriptDocsToolWindowFactory.Topic> topics = TscriptDocsToolWindowFactory.languageTopics();
        assertTrue(topics.size() >= 8);
        assertEquals("Getting started", topics.get(0).title());
        assertTrue(topics.stream().anyMatch(t -> t.title().equals("Operators") && t.html().contains("-2^2")));
    }

    /** A program connects to the graphics service, gets the size of the canvas and streams its views. */
    public void testGraphicsServiceReceivesFrames() throws Exception {
        TscriptGraphicsService service = TscriptGraphicsService.getInstance(getProject());
        int port = service.getPort();
        try (Socket program = new Socket(InetAddress.getLoopbackAddress(), port)) {
            DataInputStream in = new DataInputStream(program.getInputStream());
            assertEquals(ViewProtocol.RESIZE, in.readByte());
            assertTrue(in.readInt() > 0);
            assertTrue(in.readInt() > 0);

            BufferedImage image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(1, 1, 0xFF00FF00);
            DataOutputStream out = new DataOutputStream(program.getOutputStream());
            ViewProtocol.writeFrame(out, View.TURTLE, image);
            out.flush();

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (service.getImage(View.TURTLE) == null && System.nanoTime() < deadline) Thread.sleep(20);
            BufferedImage received = service.getImage(View.TURTLE);
            assertNotNull(received);
            assertEquals(0xFF00FF00, received.getRGB(1, 1));
        }
    }

    /** The exported JAR runs the program with 'java -jar'. */
    public void testExportRunnableJar() throws Exception {
        Path project = Files.createTempDirectory("tscript-export");
        Files.createDirectories(project.resolve("src"));
        Files.writeString(project.resolve("src/main.tscript"), "import std.Thread;\nprint(math.sqrt(16) + 1);\n");
        Files.writeString(project.resolve("project.tsrt"), "src src\nout out\nrun main\njit off\n");
        List<Path> classpath = new ArrayList<>();
        for (String entry : TscriptCommandLineState.runtimeClasspath().split(File.pathSeparator)) {
            if (!entry.isBlank()) classpath.add(Path.of(entry));
        }
        Path jar = project.resolve("program.jar");
        RunnableJarExporter.export(project.resolve("project.tsrt"), project, classpath, TscriptTdk.getDirectory(), jar);

        String java = TscriptCommandLineState.findJavaExecutable(null);
        Process process = new ProcessBuilder(java, "-Djava.awt.headless=true", "-jar", jar.toString())
                .redirectErrorStream(true).start();
        assertTrue(process.waitFor(60, TimeUnit.SECONDS));
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(output, 0, process.exitValue());
        assertTrue(output, output.lines().anyMatch(line -> line.equals("5")));
    }
}
