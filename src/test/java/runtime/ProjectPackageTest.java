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
                """));
        project.addPackage(TDK);
        Assertions.assertEquals("true\ntrue\ntrue\nexit code: 0\n", TestProjects.run(project));
    }

    @Test
    public void missingPackageDirectoryIsReported() throws Exception {
        ProjectFile project = TestProjects.create(Map.of("main.tscript", "module main;"));
        InvalidProjectFileException e = Assertions.assertThrows(InvalidProjectFileException.class,
                () -> project.addPackage("does/not/exist"));
        Assertions.assertTrue(e.getMessage().contains("does not exist"), e.getMessage());
    }
}
