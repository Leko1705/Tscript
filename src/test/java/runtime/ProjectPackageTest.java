package runtime;

import com.tscript.projectfile.InvalidProjectFileException;
import com.tscript.projectfile.ProjectFile;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

public class ProjectPackageTest {

    private static final String TDK = Path.of("exampleProject/tdk").toAbsolutePath().toString();

    @Test
    public void packagesCanBeAddedToAProjectFile() throws Exception {
        ProjectFile project = TestProjects.create(Map.of("main.tscript", """
                module main;
                import std.Thread;
                var t = Thread(function() { print("in thread"); });
                t.start();
                """));
        project.addPackage(TDK);
        Assertions.assertEquals("in thread\nexit code: 0\n", TestProjects.run(project));
    }

    @Test
    public void currentThreadIsTheThreadObject() throws Exception {
        ProjectFile project = TestProjects.create(Map.of("main.tscript", """
                from std import Thread;
                var x = Thread(function() {
                    print(x == Thread.currentThread());
                    print(same(x, Thread.currentThread()));
                    print(Thread.currentThread().name() == x.name());
                });
                x.start();
                print(Type(x) == Thread);
                print(Type(Thread.currentThread()) == Thread);
                print(Thread.currentThread());

                # a subclass of the native class Thread
                class Worker : Thread {
                public:
                    var task;
                    constructor(task) : super(function() { print("working on " + Thread.currentThread().task); }) {
                        this.task = task;
                    }
                }
                var w = Worker("w");
                w.start();
                try Thread(42); catch var e do print(e);
                """));
        project.addPackage(TDK);
        String output = TestProjects.run(project);
        Assertions.assertTrue(output.contains("true\ntrue\nMain-Thread\n"), output);
        for (String line : new String[]{"working on w", "IllegalTypeError for runnable: <Type Function> expected; got <Type Integer>"})
            Assertions.assertTrue(output.contains(line + "\n"), output);
        Assertions.assertEquals(5, output.split("true\n", -1).length - 1, output);
        Assertions.assertFalse(output.contains("false"), output);
        Assertions.assertTrue(output.endsWith("exit code: 0\n"), output);
    }

    @Test
    public void missingPackageDirectoryIsReported() throws Exception {
        ProjectFile project = TestProjects.create(Map.of("main.tscript", "module main;"));
        InvalidProjectFileException e = Assertions.assertThrows(InvalidProjectFileException.class,
                () -> project.addPackage("does/not/exist"));
        Assertions.assertTrue(e.getMessage().contains("does not exist"), e.getMessage());
    }
}
