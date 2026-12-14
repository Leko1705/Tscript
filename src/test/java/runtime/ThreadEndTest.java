package runtime;

import com.tscript.projectfile.ProjectFile;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

/**
 * The VM waits for all threads at the end of the program, while they end and remove themselves:
 * it must not fail when the last one ends during the wait.
 */
public class ThreadEndTest {

    private static final String TDK = Path.of("tdk").toAbsolutePath().toString();

    @Test
    public void manyShortThreadsEndWhileTheProgramEnds() throws Exception {
        ProjectFile project = TestProjects.create(Map.of("main.tscript", """
                from threading import Thread;
                for var i in 0:40 do Thread(function() { var x = 1; }).start();
                print("started");
                """));
        project.addPackage(TDK);
        for (int run = 0; run < 100; run++) {
            String output = TestProjects.run(project);
            Assertions.assertEquals("started\nexit code: 0\n", output, "run " + run);
        }
    }
}
