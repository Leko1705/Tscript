package runtime;

import com.tscript.library.TscriptLibraries;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

/**
 * Modules and packages of the library roots {@code TSCRIPT_HOME} and {@code TSCRIPT_PATH}
 * (here set by the system properties {@code tscript.home} and {@code tscript.path}).
 */
public class LibraryRootsTest {

    /** $TSCRIPT_HOME */
    private Path tscriptHome;
    /** the builtins: $TSCRIPT_HOME/lib */
    private Path home;
    /** the installed packages: $TSCRIPT_HOME/packages */
    private Path packages;
    /** $TSCRIPT_PATH */
    private Path path;

    @BeforeEach
    public void createRoots() throws IOException {
        tscriptHome = Files.createTempDirectory("tscript-home");
        home = Files.createDirectories(tscriptHome.resolve("lib"));
        packages = Files.createDirectories(tscriptHome.resolve("packages"));
        path = Files.createTempDirectory("tscript-path");
        System.setProperty(TscriptLibraries.HOME_PROPERTY, tscriptHome.toString());
        System.setProperty(TscriptLibraries.PATH_PROPERTY, path.toString());
    }

    @AfterEach
    public void clearRoots() {
        System.clearProperty(TscriptLibraries.HOME_PROPERTY);
        System.clearProperty(TscriptLibraries.PATH_PROPERTY);
    }

    private static void write(Path root, String file, String text) throws IOException {
        Path target = root.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, text);
    }

    private static String run(String main) throws IOException {
        return TestProjects.run(Map.of("main.tscript", main));
    }

    // ------------------------------------------------------------------ lookup

    @Test
    public void singleFileModule() throws Exception {
        write(path, "colors.tscript", "function red() { return \"#f00\"; }\n");
        Assertions.assertEquals("#f00\nexit code: 0\n", run("import colors;\nprint(colors.red());\n"));
    }

    @Test
    public void packagesAndTheirModules() throws Exception {
        write(path, "geometry/__init__.tscript", "function name() { return \"geometry\"; }\n");
        write(path, "geometry/foo.tscript", "function name() { return \"geometry.foo\"; }\n");
        write(path, "geometry/re/bar.tscript", "function name() { return \"geometry.re.bar\"; }\n");
        Assertions.assertEquals("geometry\ngeometry.foo\ngeometry.re.bar\ngeometry.foo\nexit code: 0\n", run("""
                import geometry;
                import geometry.foo;
                from geometry.re import bar;
                from geometry.foo import name;
                print(geometry.name());
                print(foo.name());
                print(bar.name());
                print(name());
                """));
    }

    @Test
    public void aModuleNamedLikeItsPackage() throws Exception {
        // with __init__.tscript as the package's module, geometry/geometry.tscript is a module of its own
        write(path, "geometry/__init__.tscript", "function name() { return \"geometry\"; }\n");
        write(path, "geometry/geometry.tscript", "function name() { return \"geometry.geometry\"; }\n");
        Assertions.assertEquals("geometry.geometry\nexit code: 0\n", run("import geometry.geometry;\nprint(geometry.name());\n"));
        Assertions.assertEquals("geometry\nexit code: 0\n", run("import geometry;\nprint(geometry.name());\n"));
    }

    @Test
    public void initIsNoModuleName() throws Exception {
        write(path, "geometry/__init__.tscript", "function name() { return \"geometry\"; }\n");
        String output = run("import geometry.__init__;\n");
        // geometry is imported, but __init__ is no name of a module (nor a member of geometry)
        Assertions.assertTrue(output.contains("no member '__init__'"), output);
        Assertions.assertTrue(output.endsWith("exit code: 1\n"), output);
    }

    @Test
    public void folderWithoutInitIsNoModule() throws Exception {
        write(path, "geometry/re/bar.tscript", "function name() { return \"bar\"; }\n");
        Assertions.assertEquals("bar\nexit code: 0\n", run("import geometry.re.bar;\nprint(bar.name());\n"));
        String output = run("import geometry.re;\n");
        Assertions.assertTrue(output.contains("can not find module 'geometry.re'"), output);
    }

    @Test
    public void homeBeforePath() throws Exception {
        write(home, "colors.tscript", "function where() { return \"home\"; }\n");
        write(path, "colors.tscript", "function where() { return \"path\"; }\n");
        Assertions.assertEquals("home\nexit code: 0\n", run("import colors;\nprint(colors.where());\n"));
    }

    @Test
    public void builtinsBeforePackagesBeforePath() throws Exception {
        write(packages, "colors.tscript", "function where() { return \"packages\"; }\n");
        write(path, "colors.tscript", "function where() { return \"path\"; }\n");
        write(path, "tools.tscript", "function where() { return \"path\"; }\n");
        write(packages, "json/__init__.tscript", "function where() { return \"packages\"; }\n");
        Assertions.assertEquals("packages\npath\npackages\nexit code: 0\n", run("""
                import colors;
                import tools;
                import json;
                print(colors.where());
                print(tools.where());
                print(json.where());
                """));
        write(home, "colors.tscript", "function where() { return \"lib\"; }\n");
        Assertions.assertEquals("lib\nexit code: 0\n", run("import colors;\nprint(colors.where());\n"));
    }

    @Test
    public void homeDefaultsToDotTscript() {
        System.clearProperty(TscriptLibraries.HOME_PROPERTY);
        if (System.getenv(TscriptLibraries.HOME_VARIABLE) != null) return; // set on this machine
        Path expected = Path.of(System.getProperty("user.home"), ".tscript");
        Assertions.assertEquals(expected, TscriptLibraries.home());
        System.setProperty(TscriptLibraries.HOME_PROPERTY, "");
        Assertions.assertNull(TscriptLibraries.home(), "an empty value switches the home off");
        Assertions.assertEquals(List.of(path.toAbsolutePath().normalize()), TscriptLibraries.fromEnvironment(false).roots());
    }

    @Test
    public void severalPathEntries() throws Exception {
        Path second = Files.createTempDirectory("tscript-path2");
        System.setProperty(TscriptLibraries.PATH_PROPERTY, path + File.pathSeparator + "/does/not/exist" + File.pathSeparator + second);
        write(second, "colors.tscript", "function where() { return \"second\"; }\n");
        Assertions.assertEquals("second\nexit code: 0\n", run("import colors;\nprint(colors.where());\n"));
    }

    @Test
    public void projectBeforeLibraries() throws Exception {
        write(path, "colors.tscript", "function where() { return \"library\"; }\n");
        Assertions.assertEquals("project\nexit code: 0\n", TestProjects.run(Map.of(
                "main.tscript", "import colors;\nprint(colors.where());\n",
                "colors.tscript", "function where() { return \"project\"; }\n")));
    }

    @Test
    public void libraryModulesImportEachOther() throws Exception {
        write(path, "json/__init__.tscript", "import json.parse;\nfunction run() { return parse.it(); }\n");
        write(path, "json/parse.tscript", "import colors;\nfunction it() { return \"parsed \" + colors.red(); }\n");
        write(home, "colors.tscript", "function red() { return \"red\"; }\n");
        Assertions.assertEquals("parsed red\nexit code: 0\n", run("import json;\nprint(json.run());\n"));
    }

    @Test
    public void membersOfModulesAreStillImported() throws Exception {
        write(path, "colors.tscript", "var red = \"#f00\";\nclass Color { public: function name() { return \"color\"; } }\n");
        Assertions.assertEquals("#f00\ncolor\nexit code: 0\n", run("""
                import colors.red;
                from colors import Color;
                print(red);
                print(Color().name());
                """));
    }

    @Test
    public void ambiguousModule() throws Exception {
        write(path, "geometry.tscript", "function a() {}\n");
        write(path, "geometry/__init__.tscript", "function b() {}\n");
        String output = run("import geometry;\n");
        Assertions.assertTrue(output.contains("'geometry' is ambiguous"), output);
        Assertions.assertTrue(output.endsWith("exit code: 1\n"), output);
    }

    @Test
    public void moduleDeclarationIsACompileError() throws Exception {
        write(path, "geometry/foo.tscript", "module geometry.foo;\nfunction a() {}\n");
        String output = run("import geometry.foo;\n");
        Assertions.assertTrue(output.contains("module declarations were removed") && output.contains("foo.tscript"), output);
        Assertions.assertTrue(output.endsWith("exit code: 1\n"), output);
    }

    @Test
    public void missingModule() throws Exception {
        String output = run("import nothing.here;\n");
        Assertions.assertTrue(output.contains("can not find module 'nothing.here'"), output);
    }

    // ------------------------------------------------------------------ include

    @Test
    public void includeFromTheLibraries() throws Exception {
        write(path, "snippets/colors.tscript", "var red = \"#f00\";\n");
        write(path, "geometry/__init__.tscript", "function matches() { return \"geometry\"; }\n");
        write(path, "tools.tscript", "function tool() { return \"tool\"; }\n");
        Assertions.assertEquals("#f00\ngeometry\ntool\nexit code: 0\n", run("""
                include "snippets/colors";
                include "geometry";
                include "tools.tscript";
                print(red);
                print(matches());
                print(tool());
                """));
    }

    @Test
    public void includeRelativeWithoutExtension() throws Exception {
        Assertions.assertEquals("help\nexit code: 0\n", TestProjects.run(Map.of(
                "main.tscript", "include \"helpers\";\nprint(help());\n",
                "helpers.tscript", "function help() { return \"help\"; }\n")));
    }

    @Test
    public void includeNotFoundNamesTheLibraryRoots() throws Exception {
        String output = run("include \"nothing\";\n");
        Assertions.assertTrue(output.contains("included file 'nothing' not found") && output.contains(path.toString()), output);
    }

    // ------------------------------------------------------------------ natives

    @Test
    public void nativesOfAPackage() throws Exception {
        write(path, "maths/__init__.tscript", "native function twice(x);\n");
        write(path, "maths/extra.tscript", "native function twice(x);\nfunction quadruple(x) { return twice(twice(x)); }\n");
        writeNativesJar(path.resolve("maths/bin/maths.jar"), "maths", "mathsnatives");
        Assertions.assertEquals("42\n84\nexit code: 0\n", run("""
                import maths;
                import maths.extra;
                print(maths.twice(21));
                print(extra.quadruple(21));
                """));
    }

    @Test
    public void nativesOfASingleFileModule() throws Exception {
        write(path, "colors.tscript", "native function twice(x);\n");
        writeNativesJar(path.resolve("colors.jar"), "colors", "colorsnatives");
        Assertions.assertEquals("8\nexit code: 0\n", run("import colors;\nprint(colors.twice(4));\n"));
    }

    @Test
    public void nativesOfIncludedFiles() throws Exception {
        write(path, "maths/__init__.tscript", "native function twice(x);\n");
        writeNativesJar(path.resolve("maths/natives/maths.jar"), "maths", "includednatives");
        Assertions.assertEquals("6\nexit code: 0\n", run("include \"maths\";\nprint(twice(3));\n"));
    }

    @Test
    public void nativesAreScopedToTheirModule() throws Exception {
        write(path, "maths/__init__.tscript", "native function twice(x);\n");
        writeNativesJar(path.resolve("maths/maths.jar"), "maths", "scopednatives");
        String output = run("import maths;\nnative function twice(x);\nprint(twice(3));\n");
        Assertions.assertTrue(output.contains("twice"), output);
        Assertions.assertFalse(output.contains("6\n"), output);
    }

    @Test
    public void nativesOfAnotherModuleAreRejected() throws Exception {
        write(path, "maths/__init__.tscript", "native function twice(x);\n");
        writeNativesJar(path.resolve("maths/maths.jar"), "other", "othernatives");
        String output = run("import maths;\n");
        Assertions.assertTrue(output.contains("'other', which is not part of the package"), output);
        Assertions.assertTrue(output.endsWith("exit code: 1\n"), output);
    }

    @Test
    public void tdkFromTscriptHomeUsesTheBuiltinNatives() throws Exception {
        Files.copy(Path.of("tdk/threading.tscript"), home.resolve("threading.tscript"));
        Assertions.assertEquals("in thread\nexit code: 0\n", run("""
                import threading.Thread;
                var t = Thread(function() { print("in thread"); });
                t.start();
                """));
    }

    /**
     * Writes a jar with the native function {@code twice} and a {@code NativeModule} service for
     * the module.
     */
    static void writeNativesJar(Path jar, String module, String javaPackage) throws IOException {
        Path sources = Files.createTempDirectory("natives-src");
        Path classes = Files.createTempDirectory("natives-classes");
        Path dir = Files.createDirectories(sources.resolve(javaPackage));
        Files.writeString(dir.resolve("Twice.java"), """
                package %s;
                import com.tscript.runtime.tni.*;
                import com.tscript.runtime.typing.*;
                import java.util.List;
                public final class Twice extends NativeFunction {
                    public String getName() { return "twice"; }
                    public TObject evaluate(Environment env, List<TObject> arguments) {
                        return new TInteger(2 * ((TInteger) arguments.get(0)).getValue());
                    }
                }
                """.formatted(javaPackage));
        Files.writeString(dir.resolve("Natives.java"), """
                package %s;
                import com.tscript.runtime.tni.*;
                public final class Natives implements NativeModule {
                    public String module() { return "%s"; }
                    public void register(NativeRegistry registry) { registry.function(new Twice()); }
                }
                """.formatted(javaPackage, module));
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        int result = compiler.run(null, null, null, "-d", classes.toString(),
                "-cp", System.getProperty("java.class.path"),
                dir.resolve("Twice.java").toString(), dir.resolve("Natives.java").toString());
        Assertions.assertEquals(0, result, "natives do not compile");

        Files.createDirectories(jar.getParent());
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            try (Stream<Path> files = Files.walk(classes)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    out.putNextEntry(new JarEntry(classes.relativize(file).toString().replace('\\', '/')));
                    Files.copy(file, out);
                    out.closeEntry();
                }
            }
            out.putNextEntry(new JarEntry("META-INF/services/com.tscript.runtime.tni.NativeModule"));
            OutputStream entry = out;
            entry.write((javaPackage + ".Natives\n").getBytes());
            out.closeEntry();
        }
    }

    @Test
    public void lookupRules() throws Exception {
        write(path, "a/__init__.tscript", "");
        write(path, "a/b.tscript", "");
        write(path, "a/c/__init__.tscript", "");
        write(path, "x.tscript", "");
        Files.writeString(path.resolve("x.jar"), "");
        Files.createDirectories(path.resolve("a/lib"));
        Files.writeString(path.resolve("a/lib/one.jar"), "");
        TscriptLibraries libraries = TscriptLibraries.fromEnvironment();
        Assertions.assertEquals(path.resolve("a/__init__.tscript").toRealPath(), libraries.findModule("a").source().toRealPath());
        Assertions.assertEquals("a", libraries.findModule("a.c").packageName());
        Assertions.assertEquals(List.of(path.resolve("a/lib/one.jar").toAbsolutePath().normalize()), libraries.findModule("a.b").nativeJars());
        Assertions.assertEquals(List.of(path.resolve("x.jar").toAbsolutePath().normalize()), libraries.findModule("x").nativeJars());
        Assertions.assertNull(libraries.findModule("a.__init__"));
        Assertions.assertNull(libraries.findModule("nope"));
        Assertions.assertEquals("a.c", libraries.moduleOf(path.resolve("a/c/__init__.tscript")).name());
        Assertions.assertEquals("a.b", libraries.moduleOf(path.resolve("a/b.tscript")).name());
        Assertions.assertEquals(path.resolve("a/b.tscript").toAbsolutePath().normalize(), libraries.findInclude("a/b"));
        Assertions.assertNull(libraries.findInclude("../outside"));
    }

    @Test
    public void dependenciesOfAProgram() throws Exception {
        write(path, "json/__init__.tscript", "import json.parse;\n");
        write(path, "json/parse.tscript", "import colors;\n");
        write(path, "json/bin/json.jar", "");
        write(home, "colors.tscript", "");
        write(home, "colors.jar", "");
        write(path, "snippets/my-snippets.tscript", "var x = 1;\n");
        write(path, "unused/__init__.tscript", "");
        Path main = Files.createTempDirectory("program").resolve("main.tscript");
        Files.writeString(main, "import json;\ninclude \"snippets/my-snippets\";\n");

        var packages = com.tscript.library.LibraryDependencies.collect(TscriptLibraries.fromEnvironment(), List.of(main));
        Assertions.assertEquals(List.of("snippets", "json", "colors"), packages.stream().map(p -> p.name()).toList());
        var colors = packages.stream().filter(p -> p.name().equals("colors")).findFirst().orElseThrow();
        Assertions.assertEquals(List.of(home.resolve("colors.tscript"), home.resolve("colors.jar")),
                colors.files().stream().map(f -> home.resolve(f.getFileName())).toList());
        var json = packages.stream().filter(p -> p.name().equals("json")).findFirst().orElseThrow();
        Assertions.assertEquals(3, json.files().size(), json.files().toString());
    }

    // ------------------------------------------------------------------ the bundled tdk and the installation

    @Test
    public void theRuntimeBringsItsTdk() throws Exception {
        Assertions.assertTrue(com.tscript.library.BundledTdk.files().contains("threading.tscript"));
        Path extracted = com.tscript.library.BundledTdk.extracted();
        Assertions.assertNotNull(extracted);
        Assertions.assertEquals(extracted, TscriptLibraries.fromEnvironment().roots().get(TscriptLibraries.fromEnvironment().roots().size() - 1),
                "the bundled tdk is the last root");
        // the tdk without a package line and without an installation
        Assertions.assertEquals("in thread\nexit code: 0\n", run("""
                import threading.Thread;
                var t = Thread(function() { print("in thread"); });
                t.start();
                """));
    }

    @Test
    public void installedBuiltinsComeBeforeTheBundledOnes() throws Exception {
        write(home, "time.tscript", "function where() { return \"installed\"; }\n");
        Assertions.assertEquals("installed\nexit code: 0\n", run("import time;\nprint(time.where());\n"));
    }

    @Test
    public void install() throws Exception {
        Path jar = Files.createTempDirectory("runtime").resolve("tscript-all.jar");
        Files.writeString(jar, "a jar");
        write(home, "removed.tscript", "");
        write(packages, "json/__init__.tscript", "");

        java.io.ByteArrayOutputStream log = new java.io.ByteArrayOutputStream();
        com.tscript.cli.Installer.install(tscriptHome, jar, new java.io.PrintStream(log, true));

        Assertions.assertEquals("a jar", Files.readString(tscriptHome.resolve("runtime/tscript.jar")));
        Assertions.assertTrue(Files.isRegularFile(home.resolve("threading.tscript")));
        Assertions.assertTrue(Files.isRegularFile(home.resolve("VERSION")));
        Assertions.assertFalse(Files.exists(home.resolve("removed.tscript")), "lib is replaced");
        Assertions.assertTrue(Files.isRegularFile(packages.resolve("json/__init__.tscript")), "packages are kept");
        Path script = tscriptHome.resolve("bin/tscript");
        Assertions.assertTrue(Files.readString(script).contains("runtime/tscript.jar"));
        Assertions.assertTrue(Files.readString(tscriptHome.resolve("bin/tscript.bat")).contains("runtime\\tscript.jar"));
        if (!System.getProperty("os.name").toLowerCase().contains("win"))
            Assertions.assertTrue(Files.isExecutable(script));
        Assertions.assertTrue(log.toString().contains("builtins: " + home), log.toString());

        // installing again: the same result (the jar is already in place)
        com.tscript.cli.Installer.install(tscriptHome, tscriptHome.resolve("runtime/tscript.jar"), new java.io.PrintStream(log, true));
        Assertions.assertEquals("a jar", Files.readString(tscriptHome.resolve("runtime/tscript.jar")));
    }
}
