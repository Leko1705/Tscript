package runtime;

import java.io.IOException;
import java.util.Map;

/** Access to {@link TestProjects} for tests in other packages. */
public final class TestProjectsAccess {

    private TestProjectsAccess() {
    }

    public static String run(Map<String, String> sources, String... extraLines) throws IOException {
        return TestProjects.run(sources, extraLines);
    }
}
