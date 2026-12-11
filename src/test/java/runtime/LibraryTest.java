package runtime;

import com.tscript.runtime.view.GraphicsContext;
import com.tscript.runtime.view.View;
import com.tscript.runtime.view.ViewProtocol;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** The builtin namespaces and functions of the reference implementation's standard library. */
public class LibraryTest {

    private static String run(String code) throws IOException {
        return TestProjects.run(Map.of("main.tscript", code));
    }

    @Test
    public void storage() throws IOException {
        Path file = Files.createTempFile("tscript-storage", ".json");
        Files.delete(file);
        String old = System.setProperty("tscript.storage", file.toString());
        try {
            Assertions.assertEquals("false\n[]\nexit code: 0\n", run("print(exists(\"k\")); print(listKeys());"));
            Assertions.assertEquals("exit code: 0\n", run("save(\"k\", {\"best\": [1, 2.5, \"x\\\"\", null, true]});"));
            Assertions.assertEquals("true\n[k]\n{best:[1,2.5,x\",null,true]}\nexit code: 0\n",
                    run("print(exists(\"k\")); print(listKeys()); print(load(\"k\"));"));
            Assertions.assertTrue(run("save(\"f\", print);").contains("can not save"));
            Assertions.assertTrue(run("load(\"missing\");").contains("no saved value"));
        }
        finally {
            if (old == null) System.clearProperty("tscript.storage");
            else System.setProperty("tscript.storage", old);
            Files.deleteIfExists(file);
        }
    }

    @Test
    public void storageIsInTscriptHome() throws IOException {
        Path home = Files.createTempDirectory("tscript-home");
        String oldStorage = System.clearProperty("tscript.storage");
        String oldHome = System.setProperty("tscript.home", home.toString());
        try {
            Assertions.assertEquals(home.resolve("storage.json"), com.tscript.runtime.tni.natfuncs.lib.Storage.file());
            Assertions.assertEquals("exit code: 0\n", run("save(\"k\", 42);"));
            Assertions.assertTrue(Files.readString(home.resolve("storage.json")).contains("42"));

            // a disabled home (an exported jar): the user's ~/.tscript
            System.setProperty("tscript.home", "");
            Assertions.assertEquals(Path.of(System.getProperty("user.home"), ".tscript", "storage.json"),
                    com.tscript.runtime.tni.natfuncs.lib.Storage.file());
        }
        finally {
            if (oldHome == null) System.clearProperty("tscript.home");
            else System.setProperty("tscript.home", oldHome);
            if (oldStorage != null) System.setProperty("tscript.storage", oldStorage);
            Files.deleteIfExists(home.resolve("storage.json"));
            Files.deleteIfExists(home);
        }
    }

    @Test
    public void canvasDrawing() throws IOException {
        Assertions.assertEquals("""
                [255,0,0,255]
                [0,0,0,0]
                800 600
                [0,0,255,255]
                20 10
                [0,0,255,255]
                [1,2,3,4]
                exit code: 0
                """, run("""
                canvas.setFillColor(1, 0, 0);
                canvas.fillRect(10, 10, 5, 5);
                print(canvas.getPixel(12, 12));
                print(canvas.getPixel(20, 20));
                print(canvas.width() + " " + canvas.height());
                var bitmap = canvas.Bitmap(20, 10);
                canvas.setDrawingTarget(bitmap);
                canvas.setFillColor(0, 0, 1);
                canvas.clear();
                print(canvas.getPixel(5, 5));
                print(canvas.width() + " " + canvas.height());
                canvas.setDrawingTarget(null);
                canvas.paintImage(100, 100, bitmap);
                print(canvas.getPixel(105, 105));
                canvas.setPixel(0, 0, [1, 2, 3, 4]);
                print(canvas.getPixel(0, 0));
                """));
        Assertions.assertTrue(run("canvas.line(1, 2, \"x\", 3);").contains("argument 'x2' of canvas.line must be a number"));
        Assertions.assertTrue(run("canvas.setTextAlign(\"up\");").contains("\"left\", \"center\" or \"right\""));
    }

    @Test
    public void eventMode() throws IOException {
        Assertions.assertEquals("5\n50\nexit code: 0\n", run("""
                var count = 0;
                function tick(event) {
                    count += 1;
                    if count == 5 then quitEventMode(count * 10);
                }
                setEventHandler("timer", tick);
                var result = enterEventMode();
                print(count);
                print(result);
                """));
        Assertions.assertTrue(run("setEventHandler(\"canvas.click\", print);").contains("unknown event"));
        Assertions.assertTrue(run("quitEventMode();").contains("only be called in event mode"));
    }

    @Test
    public void audio() throws IOException {
        Assertions.assertEquals("false\ntrue\nfalse\n<Type audio.Sound>\nexit code: 0\n", run("""
                var sound = audio.Sound([[0, 0.5, -0.5], [0, -0.5, 0.5]], 8000);
                print(sound.looping());
                sound.startLoop();
                print(sound.looping());
                sound.stopLoop();
                print(sound.looping());
                print(Type(sound));
                """).replaceAll("audio: no audio output available[^\\n]*\\n", ""));
        Assertions.assertTrue(run("audio.Sound([[0, 1], [0]], 8000);").contains("same length"));
    }

    /**
     * The views are streamed to an IDE listening on the port given by tscript.view.port, and
     * the IDE sends input events back.
     */
    @Test
    @Timeout(30)
    public void viewsAreStreamedToTheIde() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            String old = System.setProperty(GraphicsContext.VIEW_PORT_PROPERTY, Integer.toString(server.getLocalPort()));
            List<ViewProtocol.Frame> frames = new ArrayList<>();
            Thread ide = new Thread(() -> {
                try (Socket socket = server.accept();
                     DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
                     DataOutputStream out = new DataOutputStream(socket.getOutputStream())) {
                    boolean clicked = false;
                    while (true) {
                        byte type = in.readByte();
                        if (type == ViewProtocol.ENDED) return;
                        if (type == ViewProtocol.SHOW) {
                            in.readByte();
                            continue;
                        }
                        ViewProtocol.Frame frame = ViewProtocol.readFrame(in);
                        synchronized (frames) {
                            frames.add(frame);
                        }
                        if (!clicked && frame.view() == View.CANVAS) {
                            clicked = true;
                            out.writeByte(ViewProtocol.RESIZE);
                            out.writeInt(300);
                            out.writeInt(200);
                            out.writeByte(ViewProtocol.MOUSE);
                            out.writeByte(ViewProtocol.MOUSE_DOWN);
                            out.writeInt(42);
                            out.writeInt(17);
                            out.writeByte(0);
                            out.writeInt(1);
                            out.writeByte(1);
                            out.writeByte(ViewProtocol.KEY);
                            out.writeByte(ViewProtocol.KEY_DOWN);
                            out.writeUTF("ArrowLeft");
                            out.writeByte(0);
                            out.flush();
                        }
                    }
                }
                catch (IOException ignored) {
                }
            });
            ide.start();
            try {
                String output = run("""
                        turtle.move(50);
                        canvas.setFillColor(0, 1, 0);
                        canvas.fillRect(0, 0, 10, 10);
                        var events = 0;
                        function onResize(e) { print("resize " + e.width + " " + e.height); }
                        function onDown(e) { print("down " + e.x + " " + e.y + " " + e.button + " " + e.buttons + " " + e.shift); events += 1; }
                        function onKey(e) { print("key " + e.key); events += 1; if events == 2 then quitEventMode(); }
                        setEventHandler("canvas.resize", onResize);
                        setEventHandler("canvas.mousedown", onDown);
                        setEventHandler("canvas.keydown", onKey);
                        enterEventMode();
                        print(canvas.width() + " " + canvas.height());
                        """);
                Assertions.assertEquals("resize 300 200\ndown 42 17 left [left] true\nkey ArrowLeft\n300 200\nexit code: 0\n", output);
            }
            finally {
                if (old == null) System.clearProperty(GraphicsContext.VIEW_PORT_PROPERTY);
                else System.setProperty(GraphicsContext.VIEW_PORT_PROPERTY, old);
            }
            ide.join(TimeUnit.SECONDS.toMillis(10));
            synchronized (frames) {
                Assertions.assertTrue(frames.stream().anyMatch(f -> f.view() == View.TURTLE
                        && (f.image().getRGB(300, 280) >>> 24) != 0), "the turtle drew a line upwards from the center");
                Assertions.assertTrue(frames.stream().anyMatch(f -> f.view() == View.CANVAS
                        && f.image().getRGB(5, 5) == 0xFF00FF00), "the canvas shows the green rectangle");
            }
        }
    }

    /**
     * In event mode the IDE only gets frames of finished event handlers: a handler that clears
     * the canvas and redraws it is never shown half drawn (no flicker).
     */
    @Test
    @Timeout(30)
    public void onlyFinishedFramesAreStreamedInEventMode() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            String old = System.setProperty(GraphicsContext.VIEW_PORT_PROPERTY, Integer.toString(server.getLocalPort()));
            List<ViewProtocol.Frame> frames = new ArrayList<>();
            Thread ide = new Thread(() -> {
                try (Socket socket = server.accept();
                     DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
                    while (true) {
                        byte type = in.readByte();
                        if (type == ViewProtocol.ENDED) return;
                        if (type == ViewProtocol.SHOW) {
                            in.readByte();
                            continue;
                        }
                        ViewProtocol.Frame frame = ViewProtocol.readFrame(in);
                        synchronized (frames) {
                            frames.add(frame);
                        }
                    }
                }
                catch (IOException ignored) {
                }
            });
            ide.start();
            try {
                String output = run("""
                        canvas.setFillColor(0, 0, 1);
                        canvas.fillRect(0, 0, canvas.width(), canvas.height());
                        var ticks = 0;
                        function onTimer() {
                            # half drawn: red, finished: blue
                            canvas.setFillColor(1, 0, 0);
                            canvas.fillRect(0, 0, canvas.width(), canvas.height());
                            wait(15);
                            canvas.setFillColor(0, 0, 1);
                            canvas.fillRect(0, 0, canvas.width(), canvas.height());
                            ticks += 1;
                            if ticks == 30 then quitEventMode();
                        }
                        setEventHandler("timer", onTimer);
                        enterEventMode();
                        """);
                Assertions.assertEquals("exit code: 0\n", output);
            }
            finally {
                if (old == null) System.clearProperty(GraphicsContext.VIEW_PORT_PROPERTY);
                else System.setProperty(GraphicsContext.VIEW_PORT_PROPERTY, old);
            }
            ide.join(TimeUnit.SECONDS.toMillis(10));
            synchronized (frames) {
                List<ViewProtocol.Frame> canvasFrames = frames.stream().filter(f -> f.view() == View.CANVAS).toList();
                Assertions.assertTrue(canvasFrames.size() > 3, "frames: " + canvasFrames.size());
                Assertions.assertTrue(canvasFrames.stream().noneMatch(f -> f.image().getRGB(5, 5) == 0xFFFF0000),
                        "a half drawn frame was streamed");
            }
        }
    }

    /**
     * As in the reference implementation, quitEventMode leaves event mode at once, so a handler
     * can enter event mode again (a nested event loop, e.g. a pause screen of a game).
     */
    @Test
    @Timeout(30)
    public void nestedEventMode() throws IOException {
        Assertions.assertEquals("outer tick\ninner done\nback in outer handler\ninner done\nend, ticks 3\nexit code: 0\n", run("""
                var ticks = 0;
                function inner() { ticks += 1; if ticks == 3 then quitEventMode("inner done"); }
                function outer() {
                    print("outer tick");
                    quitEventMode("outer done");
                    setEventHandler("timer", inner);
                    print(enterEventMode());
                    print("back in outer handler");
                }
                setEventHandler("timer", outer);
                print(enterEventMode());
                print("end, ticks " + ticks);
                """));
        Assertions.assertTrue(run("""
                setEventHandler("timer", function() { enterEventMode(); });
                enterEventMode();
                """).contains("enterEventMode can not be called while the program is in event mode"));
    }
}
