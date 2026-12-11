package runtime;

import com.tscript.library.TscriptLibraries;
import com.tscript.projectfile.InvalidProjectFileException;
import com.tscript.projectfile.ProjectFile;
import com.tscript.projectfile.ProjectFileMigration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The project file tscript.toml: its tables, dependencies and errors, and the migration of .tsrt files. */
public class ProjectTomlTest {

    private Path tscriptHome;
    private Path packages;
    private Path workspace;

    @BeforeEach
    public void createDirectories() throws IOException {
        tscriptHome = Files.createTempDirectory("tscript-home");
        packages = Files.createDirectories(tscriptHome.resolve("packages"));
        workspace = Files.createTempDirectory("tscript-workspace");
        System.setProperty(TscriptLibraries.HOME_PROPERTY, tscriptHome.toString());
        System.setProperty(TscriptLibraries.PATH_PROPERTY, "");
    }

    @AfterEach
    public void clearProperties() {
        System.clearProperty(TscriptLibraries.HOME_PROPERTY);
        System.clearProperty(TscriptLibraries.PATH_PROPERTY);
    }

    private static Path write(Path root, String file, String text) throws IOException {
        Path target = root.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, text);
        return target;
    }

    private static String run(Path project) {
        return TestProjects.run(ProjectFile.parse(project.toString()));
    }

    private static String error(Path project) {
        return Assertions.assertThrows(InvalidProjectFileException.class, () -> ProjectFile.parse(project.toString())).getMessage();
    }

    // ------------------------------------------------------------------ the project

    @Test
    public void runsWithTheDefaults() throws Exception {
        Path app = workspace.resolve("app");
        write(app, "src/main.tscript", "print(\"hello\");\n");
        Path toml = write(app, "tscript.toml", """
                [package]
                name = "app"
                version = "0.1.0"
                description = "a test"
                authors = ["Ada", "Alan"]
                license = "MIT"

                [run]
                main = "main"
                jit = false
                """);
        ProjectFile project = ProjectFile.parse(toml.toString());
        Assertions.assertEquals(new ProjectFile.PackageInfo("app", "0.1.0", "a test", List.of("Ada", "Alan"), "MIT"), project.getPackageInfo());
        Assertions.assertEquals(app.resolve("out").toString(), project.getFragmentPath(), "paths are relative to the project file");
        Assertions.assertFalse(project.isJitEnabled());
        Assertions.assertEquals("hello\nexit code: 0\n", TestProjects.run(project));
        Assertions.assertTrue(Files.exists(app.resolve("out/main.tscriptc")));
    }

    @Test
    public void projectDirectoryAndSearch() throws Exception {
        Path app = workspace.resolve("app");
        write(app, "src/main.tscript", "print(1);\n");
        Path toml = write(app, "tscript.toml", "[run]\nmain = \"main\"\n");
        Assertions.assertEquals("1\nexit code: 0\n", run(app), "a directory means its tscript.toml");
        Path nested = Files.createDirectories(app.resolve("src/deeper"));
        Assertions.assertEquals(toml, ProjectFile.find(nested));
        Assertions.assertNull(ProjectFile.find(workspace));
    }

    @Test
    public void allSettings() throws Exception {
        Path app = workspace.resolve("app");
        write(app, "code/a/main.tscript", "print(1);\n");
        write(app, "more/b.tscript", "module b;\nfunction two() { return 2; }\n");
        Path toml = write(app, "tscript.toml", """
                [package]
                src = ["code/a", "more"]

                [run]
                main = "main"

                [build]
                out = "build/out"
                inspection = "build/inspect"
                checkstyle = true
                roots = ["precompiled"]
                """);
        ProjectFile project = ProjectFile.parse(toml.toString());
        Assertions.assertEquals(java.util.Set.of(app.resolve("code/a").toString(), app.resolve("more").toString()), project.getSourcePaths());
        Assertions.assertEquals(app.resolve("build/inspect").toString(), project.getInspectionPath());
        Assertions.assertTrue(project.isCheckstyleEnabled());
        Assertions.assertTrue(List.of(project.getRoots()).contains(app.resolve("precompiled").toFile()));
        Assertions.assertTrue(project.isJitEnabled(), "jit is on by default");
        Assertions.assertEquals("1\nexit code: 0\n", TestProjects.run(project));
        Assertions.assertTrue(Files.exists(app.resolve("build/inspect/main.tscripti")));
    }

    @Test
    public void libraryWithoutMain() throws Exception {
        Path lib = workspace.resolve("lib");
        write(lib, "src/util.tscript", "function f() { return 1; }\n");
        Path toml = write(lib, "tscript.toml", "[package]\nname = \"lib\"\nversion = \"1.0.0\"\n");
        String output = run(toml);
        Assertions.assertTrue(output.contains("has no module to run: set 'main' in [run]"), output);
        Assertions.assertTrue(Files.exists(lib.resolve("out/util.tscriptc")), "it is compiled all the same");
    }

    // ------------------------------------------------------------------ dependencies

    @Test
    public void pathDependencies() throws Exception {
        // app -> mylib -> base (transitive); the [run] and [build] of mylib are ignored
        Path base = workspace.resolve("base");
        write(base, "src/base.tscript", "module base;\nfunction one() { return 1; }\n");
        write(base, "tscript.toml", "[package]\nname = \"base\"\n");
        Path mylib = workspace.resolve("mylib");
        write(mylib, "src/mylib.tscript", "module mylib;\nimport base;\nfunction two() { return base.one() + 1; }\n");
        write(mylib, "tscript.toml", """
                [package]
                name = "mylib"

                [dependencies]
                base = { path = "../base" }

                [run]
                main = "demo"
                jit = false

                [build]
                out = "elsewhere"
                checkstyle = true
                """);
        Path app = workspace.resolve("app");
        write(app, "src/main.tscript", "import mylib;\nprint(mylib.two());\n");
        Path toml = write(app, "tscript.toml", """
                [dependencies]
                mylib = { path = "../mylib" }

                [run]
                main = "main"
                """);
        ProjectFile project = ProjectFile.parse(toml.toString());
        Assertions.assertEquals("main", project.getBootModule());
        Assertions.assertTrue(project.isJitEnabled());
        Assertions.assertFalse(project.isCheckstyleEnabled());
        Assertions.assertEquals(app.resolve("out").toString(), project.getFragmentPath());
        Assertions.assertEquals(List.of("mylib"), List.copyOf(project.getDependencies().keySet()), "only the project's own");
        Assertions.assertEquals(mylib, project.getDependencies().get("mylib").path());
        Assertions.assertEquals(1, project.getWarnings().size(), project.getWarnings().toString());
        Assertions.assertTrue(project.getWarnings().get(0).contains("'mylib'") && project.getWarnings().get(0).contains("[run] and [build] are ignored"));
        Assertions.assertTrue(project.isPackageSourcePath(mylib.resolve("src").toString()), "the sources of dependencies are not style checked");
        Assertions.assertFalse(project.isPackageSourcePath(app.resolve("src").toString()));
        Assertions.assertEquals("2\nexit code: 0\n", TestProjects.run(project));
    }

    @Test
    public void cyclicPathDependencies() throws Exception {
        Path a = workspace.resolve("a");
        Path b = workspace.resolve("b");
        write(a, "src/main.tscript", "import b;\nprint(b.x());\n");
        write(a, "tscript.toml", "[package]\nname = \"a\"\n[dependencies]\nb = { path = \"../b\" }\n[run]\nmain = \"main\"\n");
        write(b, "src/b.tscript", "module b;\nfunction x() { return \"b\"; }\n");
        write(b, "tscript.toml", "[package]\nname = \"b\"\n[dependencies]\na = { path = \"../a\" }\n");
        Assertions.assertEquals("b\nexit code: 0\n", run(a));
    }

    @Test
    public void pathDependencyWithoutProjectFile() throws Exception {
        Path folder = workspace.resolve("helpers");
        write(folder, "helpers.tscript", "module helpers;\nfunction h() { return \"h\"; }\n");
        Path app = workspace.resolve("app");
        write(app, "src/main.tscript", "import helpers;\nprint(helpers.h());\n");
        write(app, "tscript.toml", "[dependencies]\nhelpers = { path = \"../helpers\" }\n[run]\nmain = \"main\"\n");
        Assertions.assertEquals("h\nexit code: 0\n", run(app));
    }

    @Test
    public void installedDependencies() throws Exception {
        write(packages, "regex/__init__.tscript", "function matches() { return true; }\n");
        Path app = workspace.resolve("app");
        write(app, "src/main.tscript", "import regex;\nprint(regex.matches());\n");
        Path toml = write(app, "tscript.toml", """
                [dependencies]
                regex = "1.2"
                std = "*"

                [run]
                main = "main"
                """);
        ProjectFile project = ProjectFile.parse(toml.toString());
        Assertions.assertEquals(new ProjectFile.Dependency("regex", "1.2", null), project.getDependencies().get("regex"));
        Assertions.assertEquals("true\nexit code: 0\n", TestProjects.run(project));

        write(app, "tscript.toml", "[dependencies]\ncolors = { version = \"2.0\" }\n");
        String message = error(toml);
        Assertions.assertTrue(message.contains("line 2") && message.contains("the dependency 'colors' is not installed"), message);
    }

    @Test
    public void natives() throws Exception {
        Path app = workspace.resolve("app");
        LibraryRootsTest.writeNativesJar(app.resolve("libs/natives.jar"), "main", "projectnatives");
        write(app, "src/main.tscript", "native function twice(x);\nprint(twice(21));\n");
        write(app, "tscript.toml", "[package]\nnatives = [\"libs/natives.jar\"]\n[run]\nmain = \"main\"\n");
        Assertions.assertEquals("42\nexit code: 0\n", run(app));
    }

    @Test
    public void installedMetadataIsNoModule() throws Exception {
        write(packages, TscriptLibraries.INSTALLED_FOLDER + "/regex/tscript.toml", "[package]\nname = \"regex\"\nversion = \"1.2.0\"\n");
        Assertions.assertFalse(TscriptLibraries.isIdentifier(TscriptLibraries.INSTALLED_FOLDER));
        Assertions.assertNull(TscriptLibraries.fromEnvironment(false).findModule("regex"));
    }

    @Test
    public void availablePackages() throws Exception {
        write(packages, "regex/__init__.tscript", "");
        write(packages, TscriptLibraries.INSTALLED_FOLDER + "/regex/tscript.toml", "[package]\nname = \"regex\"\nversion = \"1.2.0\"\n");
        write(packages, "colors.tscript", "");
        write(packages, "bin/readme.txt", "");
        write(tscriptHome, "lib/maths.tscript", "");
        var available = TscriptLibraries.fromEnvironment(false).availablePackages();
        Assertions.assertEquals(List.of("colors", "maths", "regex"), List.copyOf(available.keySet()));
        Assertions.assertEquals("1.2.0", available.get("regex").version());
        Assertions.assertNull(available.get("colors").version());
        Assertions.assertEquals(tscriptHome.resolve("lib"), available.get("maths").root());
    }

    // ------------------------------------------------------------------ errors

    @Test
    public void errors() throws Exception {
        Path app = workspace.resolve("app");
        Files.createDirectories(app.resolve("src"));
        Path toml = app.resolve("tscript.toml");

        String[][] cases = {
                {"[run]\nmain = \"main\"\nmian = \"x\"\n", "line 3", "unknown key 'mian' in [run] (known: main, jit)"},
                {"[runn]\nmain = \"main\"\n", "line 1", "unknown table [runn]"},
                {"[run]\njit = \"on\"\n", "line 2", "'jit' must be true or false"},
                {"[run]\nmain = \"main\n", "line 2", ""},
                {"[package]\nsrc = \"sources\"\n", "line 2", "the source directory " + app.resolve("sources") + " does not exist"},
                {"[package]\nname = \"my-app\"\n", "line 2", "'my-app' is no valid package name"},
                {"[dependencies]\nx = 3\n", "line 2", "must be a version"},
                {"[dependencies]\nx = { git = \"...\" }\n", "line 2", "unknown key 'git' of the dependency 'x'"},
                {"[dependencies]\nx = { path = \"../missing\" }\n", "line 2", "does not exist"},
        };
        for (String[] c : cases) {
            Files.writeString(toml, c[0]);
            String message = error(toml);
            Assertions.assertTrue(message.startsWith(toml.toString()) && message.contains(c[1]) && message.contains(c[2]), c[0] + " -> " + message);
        }

        Path other = workspace.resolve("other");
        write(other, "src/x.tscript", "");
        write(other, "tscript.toml", "[package]\nname = \"different\"\n");
        Files.writeString(toml, "[dependencies]\nother = { path = \"../other\" }\n");
        String message = error(toml);
        Assertions.assertTrue(message.contains("the dependency 'other' is the package 'different'"), message);

        Assertions.assertTrue(error(workspace.resolve("nothing")).contains("can not find file"));
    }

    // ------------------------------------------------------------------ migration

    @Test
    public void migration() throws Exception {
        Path app = workspace.resolve("app");
        write(app, "code/main.tscript", "print(\"migrated\");\n");
        Files.createDirectories(workspace.resolve("shared"));
        write(workspace, "shared/helpers.tscript", "module helpers;\n");
        // relative paths of the former format are relative to the working directory, here the workspace
        Path legacy = write(app, "project.tsrt", """
                src app/code
                out app/out
                inspection app/out/inspect

                run main
                jit off
                checkstyle on
                package shared
                native com.example.Natives
                """);
        Path written = ProjectFileMigration.migrate(legacy, workspace);
        Assertions.assertEquals(app.resolve("tscript.toml"), written);
        Assertions.assertEquals("""
                [package]
                name = "app"
                version = "0.1.0"
                src = "code"
                # native com.example.Natives: a native of the former format, by its Java class. Natives are now
                # registered by a NativeModule in a jar: natives = ["libs/natives.jar"] (see hotwo/writing_native_functions.md)

                [dependencies]
                shared = { path = "../shared" }

                [run]
                main = "main"
                jit = false

                [build]
                out = "out"
                inspection = "out/inspect"
                checkstyle = true
                """, Files.readString(written));
        Assertions.assertEquals("migrated\nexit code: 0\n", run(written));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ProjectFileMigration.migrate(legacy, workspace), "it is not overwritten");
    }
}
