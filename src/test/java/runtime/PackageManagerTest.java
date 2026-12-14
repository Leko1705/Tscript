package runtime;

import com.tscript.library.TscriptLibraries;
import com.tscript.pkg.*;
import com.tscript.projectfile.InvalidProjectFileException;
import com.tscript.projectfile.ProjectFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The package manager: {@code tscript install} with a registry, archives and git repositories on
 * this machine ({@code file:} addresses), the lock file, the checks of tscript.toml and of the registry.
 */
@Timeout(120)
public class PackageManagerTest {

    private Path home, workspace, registry, archives;
    private String oldDir;

    @BeforeEach
    public void setUp() throws IOException {
        home = Files.createTempDirectory("tscript-home");
        workspace = Files.createTempDirectory("tscript-workspace");
        registry = Files.createDirectories(workspace.resolve("registry"));
        archives = Files.createDirectories(workspace.resolve("archives"));
        System.setProperty(TscriptLibraries.HOME_PROPERTY, home.toString());
        System.setProperty(TscriptLibraries.PATH_PROPERTY, "");
        System.setProperty(PackageRegistry.URL_PROPERTY, registry.toUri().toString());
        oldDir = System.getProperty("user.dir");
    }

    @AfterEach
    public void tearDown() {
        System.clearProperty(TscriptLibraries.HOME_PROPERTY);
        System.clearProperty(TscriptLibraries.PATH_PROPERTY);
        System.clearProperty(PackageRegistry.URL_PROPERTY);
        System.setProperty("user.dir", oldDir);
    }

    // ------------------------------------------------------------------ helpers

    private static Path write(Path root, String file, String text) throws IOException {
        Path target = root.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, text);
        return target;
    }

    /** A package project: tscript.toml and src/name/__init__.tscript with a function {@code version()}. */
    private Path packageProject(String name, String version, String dependencies) throws IOException {
        Path project = workspace.resolve("projects").resolve(name + "-" + version);
        write(project, "tscript.toml", "[package]\nname = \"" + name + "\"\nversion = \"" + version + "\"\n"
                + (dependencies.isEmpty() ? "" : "\n[dependencies]\n" + dependencies + "\n"));
        write(project, "src/" + name + "/__init__.tscript", "function version() { return \"" + name + " " + version + "\"; }\n");
        write(project, "README.md", "a package\n");
        return project;
    }

    /** Zips a directory like GitHub does: everything in one folder. */
    private Path zip(Path directory) throws IOException {
        Path zip = archives.resolve(directory.getFileName() + ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip)); Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                out.putNextEntry(new ZipEntry(directory.getFileName() + "/" + directory.relativize(file).toString().replace('\\', '/')));
                Files.copy(file, out);
                out.closeEntry();
            }
        }
        return zip;
    }

    private static String sha256(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }

    /** Publishes a package project to the registry, with {@code tscript registry add}. */
    private void publish(Path project, String owner) throws Exception {
        String output = cli(workspace, "registry", "add", zip(project).toUri().toString(), "--registry-dir", registry.toString(), "--owner", owner);
        Assertions.assertTrue(output.contains("wrote "), output);
    }

    /** Runs the command line in the directory and returns its output and its exit code. */
    private static String cli(Path directory, String... args) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        PrintStream oldOut = System.out, oldErr = System.err;
        String oldDirectory = System.getProperty("user.dir");
        int exitCode;
        try {
            System.setOut(stream);
            System.setErr(stream);
            System.setProperty("user.dir", directory.toString());
            exitCode = new picocli.CommandLine(new com.tscript.cli.tscript()).execute(args);
        }
        finally {
            System.setOut(oldOut);
            System.setErr(oldErr);
            System.setProperty("user.dir", oldDirectory);
        }
        return buffer.toString(StandardCharsets.UTF_8) + "exit code: " + exitCode + "\n";
    }

    private Path app(String dependencies) throws IOException {
        Path app = workspace.resolve("app");
        write(app, "tscript.toml", "[package]\nname = \"app\"\n\n[dependencies]\n" + dependencies + "\n\n[run]\nmain = \"main\"\njit = false\n");
        write(app, "src/main.tscript", "import patterns;\nprint(patterns.version());\n");
        return app;
    }

    /** The packages of all projects. */
    private Path packages() {
        return home.resolve("packages");
    }

    /** The packages of the project "app". */
    private Path appPackages() {
        return workspace.resolve("app/.tscript/packages");
    }

    // ------------------------------------------------------------------ versions

    @Test
    public void versionRequirements() {
        Assertions.assertTrue(VersionReq.parse("1.2").matches(Version.parse("1.9.3")));
        Assertions.assertFalse(VersionReq.parse("1.2").matches(Version.parse("2.0.0")));
        Assertions.assertFalse(VersionReq.parse("1.2").matches(Version.parse("1.1.9")));
        Assertions.assertTrue(VersionReq.parse("0.3").matches(Version.parse("0.3.7")));
        Assertions.assertFalse(VersionReq.parse("0.3").matches(Version.parse("0.4.0")));
        Assertions.assertFalse(VersionReq.parse("0.0.3").matches(Version.parse("0.0.4")));
        Assertions.assertTrue(VersionReq.parse("~1.2").matches(Version.parse("1.2.9")));
        Assertions.assertFalse(VersionReq.parse("~1.2").matches(Version.parse("1.3.0")));
        Assertions.assertTrue(VersionReq.parse("=1.2.3").matches(Version.parse("1.2.3")));
        Assertions.assertFalse(VersionReq.parse("=1.2.3").matches(Version.parse("1.2.4")));
        Assertions.assertTrue(VersionReq.parse(">=1.2, <1.5").matches(Version.parse("1.4.9")));
        Assertions.assertFalse(VersionReq.parse(">=1.2, <1.5").matches(Version.parse("1.5.0")));
        Assertions.assertTrue(VersionReq.parse(">1.2").matches(Version.parse("1.3.0")));
        Assertions.assertFalse(VersionReq.parse(">1.2").matches(Version.parse("1.2.5")));
        Assertions.assertTrue(VersionReq.parse("<=1.2").matches(Version.parse("1.2.5")));
        Assertions.assertTrue(VersionReq.parse("1.*").matches(Version.parse("1.9.0")));
        Assertions.assertTrue(VersionReq.parse("*").matches(Version.parse("7.0.0")));
        // pre-releases only when named
        Assertions.assertFalse(VersionReq.parse("1.2").matches(Version.parse("1.3.0-beta")));
        Assertions.assertTrue(VersionReq.parse(">=1.3.0-alpha").matches(Version.parse("1.3.0-beta")));
        Assertions.assertTrue(Version.parse("1.3.0-beta").compareTo(Version.parse("1.3.0")) < 0);
        Assertions.assertTrue(Version.parse("1.3.0-alpha.2").compareTo(Version.parse("1.3.0-alpha.10")) < 0);
        Assertions.assertEquals("1.3", VersionReq.caretOf(Version.parse("1.3.1")));
        Assertions.assertEquals("0.3", VersionReq.caretOf(Version.parse("0.3.1")));
        for (String invalid : List.of("", "abc", "1.2.3.4", ">=*", "1.x.2", "=1.2-beta")) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> VersionReq.parse(invalid), invalid);
        }
    }

    // ------------------------------------------------------------------ the registry

    @Test
    public void installsAProjectFromTheRegistry() throws Exception {
        publish(packageProject("strings2", "0.3.1", ""), "bob");
        publish(packageProject("patterns", "1.1.0", "strings2 = \"0.3\""), "ada");
        publish(packageProject("patterns", "1.2.0", "strings2 = \"0.3\""), "ada");
        Path app = app("patterns = \"1.1\"\nthreading = \"*\"");

        String output = cli(app, "install");
        Assertions.assertTrue(output.contains("installed patterns 1.2.0 from the registry " + registry.toUri())
                && output.contains("installed strings2 0.3.1") && output.contains("wrote ") && output.endsWith("exit code: 0\n"), output);
        Assertions.assertTrue(Files.isRegularFile(appPackages().resolve("patterns/__init__.tscript")));
        Assertions.assertFalse(Files.exists(appPackages().resolve("README.md")));
        Assertions.assertTrue(Files.readString(appPackages().resolve(".installed/patterns/files.txt")).contains("patterns/__init__.tscript"));
        Assertions.assertTrue(Files.readString(appPackages().resolve(".installed/patterns/source.toml")).contains("registry+"));
        Assertions.assertFalse(Files.exists(appPackages().resolve(PackageStore.WORK_FOLDER)) && Files.list(appPackages().resolve(PackageStore.WORK_FOLDER)).findAny().isPresent());

        LockFile lock = LockFile.read(app.resolve(LockFile.FILE_NAME));
        Assertions.assertEquals(Set.of("patterns", "strings2"), lock.packages().keySet());
        Assertions.assertEquals("1.2.0", lock.packages().get("patterns").version());
        Assertions.assertEquals(List.of("strings2"), lock.packages().get("patterns").dependencies());

        Assertions.assertEquals("patterns 1.2.0\nexit code: 0\n", TestProjects.run(ProjectFile.parse(app.toString())));

        // nothing to do the second time, without the registry
        Path hidden = workspace.resolve("hidden");
        Files.move(registry, hidden);
        output = cli(app, "install");
        Assertions.assertFalse(output.contains("installed patterns"), output);
        Assertions.assertTrue(output.endsWith("exit code: 0\n"), output);
        Files.move(hidden, registry);

        output = cli(app, "list");
        Assertions.assertTrue(output.contains("patterns") && output.contains("1.2.0") && output.contains("strings2"), output);
    }

    @Test
    public void lockFileAndUpgrade() throws Exception {
        publish(packageProject("patterns", "1.1.0", ""), "ada");
        Path app = app("patterns = \"1.1\"");
        Assertions.assertTrue(cli(app, "install").endsWith("exit code: 0\n"));
        publish(packageProject("patterns", "1.2.0", ""), "ada");

        // the packages of the project are gone: 1.1.0 of the lock file comes from the cache, without the registry
        delete(appPackages());
        Path hidden = workspace.resolve("hidden");
        Files.move(registry, hidden);
        String output = cli(app, "install", "--offline");
        Assertions.assertTrue(output.contains("installed patterns 1.1.0") && !output.contains("downloading"), output);
        Files.move(hidden, registry);

        // another machine: no cache, the lock file still says 1.1.0
        delete(appPackages());
        delete(home.resolve("cache"));
        output = cli(app, "install");
        Assertions.assertTrue(output.contains("downloading patterns 1.1.0") && output.contains("installed patterns 1.1.0"), output);
        output = cli(workspace.resolve("app"), "install", "--offline", "-U");
        Assertions.assertTrue(output.contains("offline") && output.endsWith("exit code: 1\n"), output);

        output = cli(app, "install", "--upgrade");
        Assertions.assertTrue(output.contains("installed patterns 1.2.0") && output.contains("updated "), output);
        Assertions.assertEquals("1.2.0", LockFile.read(app.resolve(LockFile.FILE_NAME)).packages().get("patterns").version());
    }

    @Test
    public void installCommandAddsTheDependency() throws Exception {
        publish(packageProject("patterns", "1.2.3", ""), "ada");
        Path app = workspace.resolve("app");
        write(app, "tscript.toml", "[package]\nname = \"app\"\n\n[run]\nmain = \"main\"\n");
        write(app, "src/main.tscript", "import patterns;\nprint(patterns.version());\n");

        String output = cli(app, "install", "patterns");
        Assertions.assertTrue(output.contains("added patterns = \"1.2\""), output);
        String toml = Files.readString(app.resolve("tscript.toml"));
        Assertions.assertTrue(toml.contains("[dependencies]\npatterns = \"1.2\""), toml);
        Assertions.assertTrue(Files.isRegularFile(app.resolve(LockFile.FILE_NAME)));

        output = cli(app, "install", "patterns@=1.2.3");
        toml = Files.readString(app.resolve("tscript.toml"));
        Assertions.assertTrue(toml.contains("patterns = \"=1.2.3\"") && !toml.contains("patterns = \"1.2\""), toml);
    }

    @Test
    public void installWithoutProject() throws Exception {
        publish(packageProject("patterns", "1.2.0", ""), "ada");
        String output = cli(workspace, "install", "patterns@1.2");
        Assertions.assertTrue(output.contains("installed patterns 1.2.0") && output.endsWith("exit code: 0\n"), output);
        output = cli(workspace, "install", "nothing");
        Assertions.assertTrue(output.contains("there is no package 'nothing'") && output.endsWith("exit code: 1\n"), output);
        output = cli(workspace, "install", "patterns@2");
        Assertions.assertTrue(output.contains("no version of 'patterns' matches 2") && output.contains("has 1.2.0"), output);

        output = cli(workspace, "uninstall", "patterns");
        Assertions.assertTrue(output.contains("uninstalled patterns"), output);
        Assertions.assertFalse(Files.exists(packages().resolve("patterns")));
        Assertions.assertFalse(Files.exists(packages().resolve(".installed/patterns")));
    }

    @Test
    public void conflictsAndHashes() throws Exception {
        publish(packageProject("strings2", "0.3.0", ""), "bob");
        publish(packageProject("strings2", "0.4.0", ""), "bob");
        publish(packageProject("patterns", "1.0.0", "strings2 = \"0.3\""), "ada");
        Path app = app("patterns = \"1\"\nstrings2 = \"0.4\"");
        String output = cli(app, "install");
        Assertions.assertTrue(output.contains("no version of 'strings2' matches") && output.contains("(by patterns)")
                && output.contains("(by app)"), output);
        Assertions.assertFalse(Files.exists(appPackages().resolve("patterns")), "nothing is installed");

        // the archive was changed after it was published
        Path changed = packageProject("patterns", "1.0.0", "strings2 = \"0.3\"");
        write(changed, "src/patterns/__init__.tscript", "function version() { return \"evil\"; }\n");
        zip(changed);
        delete(home.resolve("cache")); // the cache has the archive of the registry, by its hash
        output = cli(app("patterns = \"1\""), "install");
        Assertions.assertTrue(output.contains("does not match its SHA-256 in the registry"), output);
        Assertions.assertFalse(Files.exists(appPackages().resolve("patterns")), "nothing is installed");
    }

    @Test
    public void unmanagedPackagesAreKept() throws Exception {
        publish(packageProject("patterns", "1.0.0", ""), "ada");
        write(packages(), "patterns/__init__.tscript", "function version() { return \"mine\"; }\n");
        String output = cli(workspace, "install", "patterns");
        Assertions.assertTrue(output.contains("was not installed by 'tscript install'"), output);
        Assertions.assertTrue(Files.readString(packages().resolve("patterns/__init__.tscript")).contains("mine"));
        output = cli(workspace, "install", "--force", "patterns");
        Assertions.assertTrue(output.contains("installed patterns 1.0.0"), output);
    }

    // ------------------------------------------------------------------ tscript.toml

    @Test
    public void projectFileChecksTheInstalledVersion() throws Exception {
        publish(packageProject("patterns", "1.1.0", ""), "ada");
        Assertions.assertTrue(cli(workspace, "install", "patterns").endsWith("exit code: 0\n"));
        Path app = app("patterns = \"1.2\"");
        String message = Assertions.assertThrows(InvalidProjectFileException.class, () -> ProjectFile.parse(app.toString())).getMessage();
        Assertions.assertTrue(message.contains("needs the version 1.2, but 1.1.0 is installed (run 'tscript install')"), message);

        write(app, "tscript.toml", "[dependencies]\npatterns = { git = \"https://x\", url = \"https://y.zip\" }\n");
        message = Assertions.assertThrows(InvalidProjectFileException.class, () -> ProjectFile.parse(app.toString())).getMessage();
        Assertions.assertTrue(message.contains("more than one source"), message);
        write(app, "tscript.toml", "[dependencies]\npatterns = { version = \"1.1\", tag = \"v1\" }\n");
        message = Assertions.assertThrows(InvalidProjectFileException.class, () -> ProjectFile.parse(app.toString())).getMessage();
        Assertions.assertTrue(message.contains("need a 'git' repository"), message);
        write(app, "tscript.toml", "[dependencies]\npatterns = \"one\"\n");
        message = Assertions.assertThrows(InvalidProjectFileException.class, () -> ProjectFile.parse(app.toString())).getMessage();
        Assertions.assertTrue(message.contains("is no version requirement"), message);
    }

    @Test
    public void editsTheProjectFile() throws Exception {
        Path toml = write(workspace, "a/tscript.toml", "[package]\nname = \"a\" # the name\n\n[dependencies]\n# json\nold = \"1\"\n\n[run]\nmain = \"main\"\n");
        ProjectEditor.setDependency(toml, "patterns", "\"1.2\"");
        ProjectEditor.setDependency(toml, "old", "\"2\"");
        Assertions.assertEquals("[package]\nname = \"a\" # the name\n\n[dependencies]\n# json\nold = \"2\"\npatterns = \"1.2\"\n\n[run]\nmain = \"main\"\n",
                Files.readString(toml));
        Path other = write(workspace, "b/tscript.toml", "[run]\nmain = \"main\"\n");
        ProjectEditor.setDependency(other, "patterns", "{ git = \"https://github.com/ada/patterns\", tag = \"v1\" }");
        Assertions.assertEquals("[run]\nmain = \"main\"\n\n[dependencies]\npatterns = { git = \"https://github.com/ada/patterns\", tag = \"v1\" }\n",
                Files.readString(other));
    }

    // ------------------------------------------------------------------ git, urls, paths

    private static String git(Path directory, String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("git", "-c", "user.name=t", "-c", "user.email=t@example.org", "-c", "init.defaultBranch=main", "-c", "commit.gpgsign=false", "-c", "tag.gpgsign=false"));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Assertions.assertEquals(0, process.waitFor(), output);
        return output.strip();
    }

    private static boolean hasGit() {
        try {
            return new ProcessBuilder("git", "--version").start().waitFor() == 0;
        }
        catch (Exception e) {
            return false;
        }
    }

    @Test
    public void gitDependencies() throws Exception {
        Assumptions.assumeTrue(hasGit(), "git is not installed");
        publish(packageProject("strings2", "0.3.1", ""), "bob");
        Path repository = packageProject("geometry", "1.0.0", "strings2 = \"0.3\"");
        write(repository, "natives/geometry.jar", "not really a jar");
        Files.writeString(repository.resolve("tscript.toml"), Files.readString(repository.resolve("tscript.toml"))
                .replace("version = \"1.0.0\"\n", "version = \"1.0.0\"\nnatives = [\"natives/geometry.jar\"]\n"));
        git(repository, "init", "-q");
        git(repository, "add", ".");
        git(repository, "commit", "-q", "-m", "1.0.0");
        git(repository, "tag", "v1.0.0");
        String commit = git(repository, "rev-parse", "HEAD");
        write(repository, "src/geometry/__init__.tscript", "function version() { return \"geometry next\"; }\n");
        git(repository, "commit", "-q", "-am", "next");

        Path app = workspace.resolve("app");
        String url = repository.toUri().toString();
        write(app, "tscript.toml", "[dependencies]\ngeometry = { git = \"" + url + "\", tag = \"v1.0.0\" }\n\n[run]\nmain = \"main\"\njit = false\n");
        write(app, "src/main.tscript", "import geometry;\nprint(geometry.version());\n");
        String output = cli(app, "install");
        Assertions.assertTrue(output.contains("installed geometry 1.0.0 from git " + url + " (tag v1.0.0)")
                && output.contains("brings native code") && output.contains("installed strings2"), output);
        Assertions.assertTrue(Files.isRegularFile(appPackages().resolve("geometry/natives/geometry.jar")));
        Assertions.assertEquals(commit, LockFile.read(app.resolve(LockFile.FILE_NAME)).packages().get("geometry").commit());

        // a branch: the lock file keeps the commit until --upgrade
        write(app, "tscript.toml", "[dependencies]\ngeometry = { git = \"" + url + "\", branch = \"main\" }\n\n[run]\nmain = \"main\"\njit = false\n");
        Files.delete(app.resolve(LockFile.FILE_NAME));
        Assertions.assertTrue(cli(app, "install").endsWith("exit code: 0\n"));
        Assertions.assertTrue(Files.readString(appPackages().resolve("geometry/__init__.tscript")).contains("next"));
    }

    @Test
    public void urlAndPathDependencies() throws Exception {
        Path shapes = packageProject("shapes", "2.0.0", "");
        Path archive = zip(shapes);
        Path app = workspace.resolve("app");
        write(app, "tscript.toml", "[dependencies]\nshapes = { url = \"" + archive.toUri() + "\", sha256 = \"" + "0".repeat(64) + "\" }\n");
        String output = cli(app, "install");
        Assertions.assertTrue(output.contains("has the SHA-256 " + sha256(archive)) && output.endsWith("exit code: 1\n"), output);
        write(app, "tscript.toml", "[dependencies]\nshapes = { url = \"" + archive.toUri() + "\", sha256 = \"" + sha256(archive) + "\" }\n");
        output = cli(app, "install");
        Assertions.assertTrue(output.contains("installed shapes 2.0.0"), output);

        // a project of a path: added as a dependency of a path, its dependencies are installed
        Path lib = workspace.resolve("lib");
        write(lib, "tscript.toml", "[package]\nname = \"lib\"\n\n[dependencies]\nshapes = { url = \"" + archive.toUri() + "\" }\n");
        write(lib, "src/lib.tscript", "\n");
        output = cli(app, "install", "../lib");
        Assertions.assertTrue(output.contains("added lib = { path = \"../lib\" }"), output);
        Assertions.assertTrue(output.contains("shapes 2.0.0 is installed already") || !output.contains("installed shapes"), output);

        // without a project the directory is installed as a package
        output = cli(workspace, "install", "-g", "./lib");
        Assertions.assertTrue(output.contains("installed lib from "), output);
        Assertions.assertTrue(Files.isRegularFile(packages().resolve("lib.tscript")));
    }

    @Test
    public void layoutOfPackages() throws Exception {
        Path bad = packageProject("bad", "1.0.0", "");
        write(bad, "src/other.tscript", "\n");
        String output = cli(workspace, "install", "-g", bad.toString());
        Assertions.assertTrue(output.contains("other.tscript is outside of the package"), output);
        Path dependsOnPath = packageProject("paths", "1.0.0", "x = { path = \"../x\" }");
        output = cli(workspace, "install", "-g", dependsOnPath.toString());
        Assertions.assertTrue(output.contains("has a dependency of a path"), output);
    }

    // ------------------------------------------------------------------ projects

    @Test
    public void runInstallsWhatIsMissing() throws Exception {
        publish(packageProject("patterns", "1.2.0", ""), "ada");
        Path app = app("patterns = \"1.2\"");
        String output = cli(app, "run", "--no-sync");
        Assertions.assertTrue(output.contains("the dependency 'patterns' is not installed"), output);
        output = cli(app, "run");
        Assertions.assertTrue(output.contains("installed patterns 1.2.0") && output.contains("patterns 1.2.0\n"), output);
        Assertions.assertTrue(Files.isRegularFile(app.resolve(LockFile.FILE_NAME)));
        Assertions.assertEquals("*\n", Files.readString(app.resolve(".tscript/.gitignore")).lines().filter(l -> !l.startsWith("#")).findFirst().orElse("") + "\n");
        // the second run installs nothing
        output = cli(app, "run");
        Assertions.assertFalse(output.contains("installed"), output);
        Assertions.assertTrue(output.contains("patterns 1.2.0\n"), output);
    }

    @Test
    public void projectsHaveTheirOwnVersions() throws Exception {
        publish(packageProject("patterns", "1.0.0", ""), "ada");
        publish(packageProject("patterns", "2.0.0", ""), "ada");
        Path old = workspace.resolve("old"), now = workspace.resolve("now");
        for (Path project : List.of(old, now)) {
            write(project, "tscript.toml", "[dependencies]\npatterns = \"" + (project == old ? "1" : "2") + "\"\n\n[run]\nmain = \"main\"\njit = false\n");
            write(project, "src/main.tscript", "import patterns;\nprint(patterns.version());\n");
        }
        Assertions.assertTrue(cli(old, "run").contains("patterns 1.0.0\n"));
        Assertions.assertTrue(cli(now, "run").contains("patterns 2.0.0\n"));
        Assertions.assertTrue(cli(old, "run").contains("patterns 1.0.0\n"));
        Assertions.assertFalse(Files.exists(packages().resolve("patterns")), "nothing for all projects");
        // each version was downloaded once
        try (Stream<Path> entries = Files.list(home.resolve("cache/archives"))) {
            Assertions.assertEquals(2, entries.count());
        }
    }

    @Test
    public void uninstallRemovesTheDependency() throws Exception {
        publish(packageProject("strings2", "0.3.0", ""), "bob");
        publish(packageProject("patterns", "1.0.0", "strings2 = \"0.3\""), "ada");
        Path app = app("patterns = \"1\"");
        Assertions.assertTrue(cli(app, "install").endsWith("exit code: 0\n"));
        Assertions.assertTrue(Files.isDirectory(appPackages().resolve("strings2")));
        String output = cli(app, "uninstall", "patterns");
        Assertions.assertTrue(output.contains("removed patterns from") && output.contains("removed strings2 (no longer required)"), output);
        Assertions.assertFalse(Files.readString(app.resolve("tscript.toml")).contains("patterns ="));
        Assertions.assertFalse(Files.exists(appPackages().resolve("patterns")));
        Assertions.assertFalse(Files.exists(appPackages().resolve("strings2")));
        Assertions.assertTrue(LockFile.read(app.resolve(LockFile.FILE_NAME)).packages().isEmpty());
        output = cli(app, "uninstall", "patterns");
        Assertions.assertTrue(output.contains("is no dependency") && output.endsWith("exit code: 1\n"), output);
    }

    // ------------------------------------------------------------------ the registry repository

    @Test
    public void registryNames() throws Exception {
        Assertions.assertEquals(java.util.Map.of(), new PackageRegistry(registry.toUri().toString()).names(workspace)); // no list yet
        publish(packageProject("patterns", "1.0.0", ""), "ada");
        publish(packageProject("patterns", "1.1.0", ""), "ada");
        publish(packageProject("shapes", "0.2.0", ""), "eve");
        String output = cli(workspace, "registry", "names", "--registry-dir", registry.toString());
        Assertions.assertTrue(output.endsWith("exit code: 0\n"), output);
        Assertions.assertEquals(java.util.Map.of("patterns", "1.1.0", "shapes", "0.2.0"),
                new PackageRegistry(registry.toUri().toString()).names(workspace));
    }

    @Test
    public void registryCheck() throws Exception {
        publish(packageProject("patterns", "1.0.0", ""), "ada");
        Path base = workspace.resolve("base");
        copy(registry, base);

        // a new version by its owner
        publish(packageProject("patterns", "1.1.0", ""), "ada");
        Assertions.assertTrue(cli(workspace, "registry", "check", "--base", base.toString(), "--head", registry.toString(), "--author", "ada")
                .contains("the registry is fine"));
        String output = cli(workspace, "registry", "check", "--base", base.toString(), "--head", registry.toString(), "--author", "mallory");
        Assertions.assertTrue(output.contains("only its owners (ada) can change it") && output.endsWith("exit code: 1\n"), output);

        // a published version is changed
        Path file = registry.resolve("index/patterns.json");
        String json = Files.readString(file);
        Files.writeString(file, json.replaceFirst("\"sha256\": \"[0-9a-f]+\"", "\"sha256\": \"" + "1".repeat(64) + "\""));
        output = cli(workspace, "registry", "check", "--base", base.toString(), "--head", registry.toString(), "--author", "ada");
        Assertions.assertTrue(output.contains("version 1.0.0 was changed"), output);
        Files.writeString(file, json);

        // a new package with a missing dependency and a name too close to another one
        publish(packageProject("Patterns", "1.0.0", "nothing = \"1\""), "eve");
        output = cli(workspace, "registry", "check", "--base", base.toString(), "--head", registry.toString(), "--author", "eve");
        Assertions.assertTrue(output.contains("too close to the package 'patterns'") && output.contains("'nothing' is no package of the registry"), output);
    }

    private static void delete(Path path) throws IOException {
        try (Stream<Path> files = Files.walk(path)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.toList()) {
                Path target = to.resolve(from.relativize(file).toString());
                if (Files.isDirectory(file)) Files.createDirectories(target);
                else Files.copy(file, target);
            }
        }
    }
}
