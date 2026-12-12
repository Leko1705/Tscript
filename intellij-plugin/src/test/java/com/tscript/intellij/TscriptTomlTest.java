package com.tscript.intellij;

import com.intellij.execution.lineMarker.RunLineMarkerContributor;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.jetbrains.jsonSchema.extension.JsonSchemaFileProvider;
import com.tscript.intellij.project.TscriptProjectFiles;
import com.tscript.intellij.project.TscriptTomlAnnotator;
import com.tscript.intellij.project.TscriptTomlSchemaProviderFactory;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.run.TscriptRunConfigurationProducer;
import com.tscript.intellij.run.TscriptTomlRunLineMarkerContributor;
import com.tscript.intellij.tdk.TscriptTdk;
import com.tscript.intellij.wizard.TscriptProjectTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The project file tscript.toml in the IDE. */
public class TscriptTomlTest extends BasePlatformTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        // the schema is a resource of the plugin's jar, which tests may not read otherwise
        String jar = com.intellij.openapi.application.PathManager.getJarPathForClass(TscriptTomlSchemaProviderFactory.class);
        if (jar != null) com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(getTestRootDisposable(), jar);
    }

    public void testProjectFileIsFoundForTheMainModule() {
        PsiFile toml = myFixture.addFileToProject("app/tscript.toml", "[package]\nname = \"app\"\n\n[run]\nmain = \"main\"\n");
        PsiFile main = myFixture.addFileToProject("app/src/main.tscript", "print(1);\n");
        assertTrue(TscriptProjectFiles.isToml(toml.getVirtualFile()));
        assertTrue(TscriptProjectFiles.isProjectFile(toml.getVirtualFile()));
        assertEquals("main", TscriptProjectFiles.mainModule(getProject(), toml.getVirtualFile()));
        assertEquals(toml.getVirtualFile(), TscriptRunConfigurationProducer.findProjectFileRunning((TscriptFile) main));
        assertEquals(toml.getVirtualFile(), TscriptRunConfigurationProducer.findProjectFileFor((TscriptFile) main));
    }

    public void testCheckstyleSetting() {
        PsiFile toml = myFixture.addFileToProject("tscript.toml", "[build]\ncheckstyle = true\n");
        assertTrue(TscriptProjectFiles.isCheckstyleEnabled(getProject(), toml.getVirtualFile()));
        PsiFile off = myFixture.addFileToProject("other/tscript.toml", "[build]\ncheckstyle = false\n");
        assertFalse(TscriptProjectFiles.isCheckstyleEnabled(getProject(), off.getVirtualFile()));
    }

    public void testRunMarkerAtMain() {
        PsiFile toml = myFixture.configureByText("tscript.toml", "[package]\nname = \"main\"\n\n[run]\nmain = \"main\"\n");
        RunLineMarkerContributor contributor = new TscriptTomlRunLineMarkerContributor();
        int marked = 0;
        for (PsiElement leaf : PsiTreeUtil.collectElements(toml, e -> e.getFirstChild() == null)) {
            if (contributor.getInfo(leaf) != null) {
                marked++;
                assertEquals(toml.getText().indexOf("main = "), leaf.getTextOffset());
            }
        }
        assertEquals("only 'main' of [run]", 1, marked);
    }

    public void testSchema() {
        PsiFile toml = myFixture.configureByText("tscript.toml", "[run]\nmain = \"main\"\n");
        JsonSchemaFileProvider provider = new TscriptTomlSchemaProviderFactory().getProviders(getProject()).get(0);
        assertTrue(provider.isAvailable(toml.getVirtualFile()));
        assertNotNull(provider.getSchemaFile());
        PsiFile other = myFixture.addFileToProject("Cargo.toml", "[package]\n");
        assertFalse(provider.isAvailable(other.getVirtualFile()));
    }

    public void testSchemaCompletion() {
        myFixture.configureByText("tscript.toml", "[run]\nmain = \"main\"\n<caret>\n");
        myFixture.completeBasic();
        List<String> lookups = myFixture.getLookupElementStrings();
        assertNotNull(lookups);
        assertTrue(lookups.toString(), lookups.contains("jit"));
    }

    public void testAnnotatorChecksAsTheRuntime() throws Exception {
        Path dir = Files.createTempDirectory("tscript-toml-check");
        Files.createDirectories(dir.resolve("src"));
        Path toml = dir.resolve("tscript.toml");
        assertEmpty(TscriptTomlAnnotator.check(toml, "[run]\nmain = \"main\"\n"));

        List<TscriptTomlAnnotator.Problem> problems = TscriptTomlAnnotator.check(toml, "[run]\nmain = \"main\"\njitt = true\n");
        assertEquals(1, problems.size());
        assertEquals(3, problems.get(0).line());
        assertTrue(problems.get(0).error());
        assertEquals("unknown key 'jitt' in [run] (known: main, jit)", problems.get(0).message());

        problems = TscriptTomlAnnotator.check(toml, "[dependencies]\nnothere = \"1.0\"\n");
        assertEquals(2, problems.get(0).line());
        assertTrue(problems.get(0).message(), problems.get(0).message().contains("not installed"));

        // the [run] of a dependency is ignored: a weak warning
        Path lib = Files.createDirectories(dir.resolve("lib/src"));
        Files.writeString(lib.getParent().resolve("tscript.toml"), "[run]\nmain = \"demo\"\n");
        problems = TscriptTomlAnnotator.check(toml, "[dependencies]\nlib = { path = \"lib\" }\n");
        assertEquals(1, problems.size());
        assertFalse(problems.get(0).error());
        assertTrue(problems.get(0).message(), problems.get(0).message().contains("[run] is ignored"));
    }

    public void testNewProjectsHaveATscriptToml() throws Exception {
        assertEquals("tscript.toml", TscriptProjectTemplate.PROJECT_FILE);
        Path dir = Files.createDirectories(Files.createTempDirectory("tscript-new-toml").resolve("my-game"));
        TscriptProjectTemplate.create(dir);
        Path toml = dir.resolve("tscript.toml");
        assertEmpty(TscriptTomlAnnotator.check(toml, Files.readString(toml)));
        assertFalse(TscriptTdk.hasOwnTdk(toml, null));
        com.tscript.projectfile.ProjectFile project = com.tscript.projectfile.ProjectFile.check(toml, null);
        assertEquals("my_game", project.getPackageInfo().name());
        assertEquals("0.1.0", project.getPackageInfo().version());
        assertEquals("main", project.getBootModule());
        assertEquals(java.util.Set.of(dir.resolve("src").toString()), project.getSourcePaths());
        assertTrue(Files.isRegularFile(dir.resolve(TscriptProjectTemplate.MAIN_FILE)));

        assertEquals("_2048", TscriptProjectTemplate.packageName("2048"));
        assertNull(TscriptProjectTemplate.packageName("--"));
        assertFalse(TscriptProjectTemplate.files(null).get("tscript.toml").contains("name ="));
    }

    /** The project runs as the wizard made it. */
    public void testNewProjectRuns() throws Exception {
        Path dir = Files.createDirectories(Files.createTempDirectory("tscript-new-run").resolve("hello"));
        TscriptProjectTemplate.create(dir);
        com.intellij.execution.RunnerAndConfigurationSettings settings = com.intellij.execution.RunManager.getInstance(getProject())
                .createConfiguration("hello", com.tscript.intellij.run.TscriptRunConfigurationType.getInstance().getFactory());
        var configuration = (com.tscript.intellij.run.TscriptRunConfiguration) settings.getConfiguration();
        configuration.setProjectFile(dir.resolve(TscriptProjectTemplate.PROJECT_FILE).toString());
        configuration.setWorkingDirectory(dir.toString());
        configuration.checkConfiguration();
        var output = new com.intellij.execution.process.CapturingProcessHandler(
                com.tscript.intellij.run.TscriptCommandLineState.createCommandLine(configuration)).runProcess(120_000);
        assertEquals(output.getStderr(), 0, output.getExitCode());
        assertEquals("Hello, Tscript!", output.getStdout().strip());
        assertFalse("no warning about the format: " + output.getStderr(), output.getStderr().contains("warning"));
    }

    // ------------------------------------------------------------------ dependency completion

    private Path useLibraryRoots() throws Exception {
        Path home = Files.createTempDirectory("tscript-home");
        Files.createDirectories(home.resolve("packages/regex"));
        Files.writeString(home.resolve("packages/regex/__init__.tscript"), "");
        Files.createDirectories(home.resolve("packages/.installed/regex"));
        Files.writeString(home.resolve("packages/.installed/regex/tscript.toml"), "[package]\nname = \"regex\"\nversion = \"1.2.0\"\n");
        Files.writeString(home.resolve("packages/colors.tscript"), "");
        Files.createDirectories(home.resolve("packages/empty"));
        Files.createDirectories(home.resolve("lib"));
        Files.writeString(home.resolve("lib/maths.tscript"), "");
        System.setProperty(com.tscript.library.TscriptLibraries.HOME_PROPERTY, home.toString());
        System.setProperty(com.tscript.library.TscriptLibraries.PATH_PROPERTY, "");
        return home;
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            System.clearProperty(com.tscript.library.TscriptLibraries.HOME_PROPERTY);
            System.clearProperty(com.tscript.library.TscriptLibraries.PATH_PROPERTY);
        }
        finally {
            super.tearDown();
        }
    }

    public void testDependencyNamesAreCompleted() throws Exception {
        useLibraryRoots();
        myFixture.configureByText("tscript.toml", "[dependencies]\ncolors = \"*\"\n<caret>\n");
        com.intellij.codeInsight.lookup.LookupElement[] elements = myFixture.completeBasic();
        List<String> lookups = myFixture.getLookupElementStrings();
        assertNotNull(lookups);
        assertContainsElements(lookups, "regex", "maths", "threading");
        assertDoesntContain(lookups, "colors", "empty", ".installed", "__init__");
        for (com.intellij.codeInsight.lookup.LookupElement element : elements) {
            com.intellij.codeInsight.lookup.LookupElementPresentation presentation = new com.intellij.codeInsight.lookup.LookupElementPresentation();
            element.renderElement(presentation);
            assertSame("dependencies have the package icon: " + element.getLookupString(),
                    com.tscript.intellij.lang.TscriptIcons.PACKAGE, presentation.getIcon());
        }
    }

    public void testCompletedDependencyGetsItsVersion() throws Exception {
        useLibraryRoots();
        myFixture.configureByText("tscript.toml", "[dependencies]\nreg<caret>\n");
        myFixture.completeBasic();
        myFixture.checkResult("[dependencies]\nregex = \"1.2.0\"<caret>\n");

        myFixture.configureByText("tscript.toml", "[dependencies]\nmat<caret>\n");
        myFixture.completeBasic();
        myFixture.checkResult("[dependencies]\nmaths = \"*\"<caret>\n");

        myFixture.configureByText("tscript.toml", "[dependencies]\nreg<caret> = \"2\"\n");
        myFixture.completeBasic();
        myFixture.checkResult("[dependencies]\nregex<caret> = \"2\"\n");
    }

    public void testVersionsAreCompleted() throws Exception {
        useLibraryRoots();
        myFixture.configureByText("tscript.toml", "[dependencies]\nregex = \"<caret>\"\n");
        myFixture.completeBasic();
        assertEquals(List.of("1.2.0", "*"), myFixture.getLookupElementStrings());

        myFixture.configureByText("tscript.toml", "[dependencies]\nregex = \"1.<caret>\"\n");
        myFixture.completeBasic();
        myFixture.checkResult("[dependencies]\nregex = \"1.2.0<caret>\"\n");

        myFixture.configureByText("tscript.toml", "[dependencies]\nregex = { version = \"<caret>\" }\n");
        myFixture.completeBasic();
        assertEquals(List.of("1.2.0", "*"), myFixture.getLookupElementStrings());

        myFixture.configureByText("tscript.toml", "[dependencies.regex]\nversion = '1<caret>'\n");
        myFixture.completeBasic();
        myFixture.checkResult("[dependencies.regex]\nversion = '1.2.0<caret>'\n");

        // without an installed version: any
        myFixture.configureByText("tscript.toml", "[dependencies]\ncolors = \"<caret>\"\n");
        myFixture.completeBasic();
        assertEquals(List.of("*"), myFixture.getLookupElementStrings());
    }

    public void testNoVersionCompletionElsewhere() throws Exception {
        useLibraryRoots();
        myFixture.configureByText("tscript.toml", "[dependencies]\nmylib = { path = \"<caret>\" }\n");
        myFixture.completeBasic();
        List<String> lookups = myFixture.getLookupElementStrings();
        if (lookups != null) assertDoesntContain(lookups, "*", "1.2.0");
        myFixture.configureByText("tscript.toml", "[package]\nversion = \"<caret>\"\n");
        myFixture.completeBasic();
        lookups = myFixture.getLookupElementStrings();
        if (lookups != null) assertDoesntContain(lookups, "*", "1.2.0");
    }

    public void testNoDependencyCompletionElsewhere() throws Exception {
        useLibraryRoots();
        myFixture.configureByText("tscript.toml", "[run]\nreg<caret>\n");
        myFixture.completeBasic();
        List<String> lookups = myFixture.getLookupElementStrings();
        if (lookups != null) assertDoesntContain(lookups, "regex");
        myFixture.configureByText("Cargo.toml", "[dependencies]\nreg<caret>\n");
        myFixture.completeBasic();
        lookups = myFixture.getLookupElementStrings();
        if (lookups != null) assertDoesntContain(lookups, "regex");
    }

    public void testOwnTdkOfAPathDependency() throws Exception {
        Path dir = Files.createTempDirectory("tscript-toml-tdk");
        Files.createDirectories(dir.resolve("mytdk"));
        Files.writeString(dir.resolve("mytdk/threading.tscript"), "");
        Files.writeString(dir.resolve("tscript.toml"), "[dependencies]\nmytdk = { path = \"mytdk\" }\n");
        assertTrue(TscriptTdk.hasOwnTdk(dir.resolve("tscript.toml"), null));
    }

    public void testRenameModuleUpdatesMain() {
        myFixture.addFileToProject("tscript.toml", "[package]\nname = \"main\"\n\n[run]\nmain = \"main\"\njit = true\n");
        myFixture.configureByText("main.tscript", "print(1);");
        myFixture.renameElement(myFixture.getFile(), "app.tscript");
        myFixture.checkResult("print(1);");
        assertEquals("only main of [run], not the package name",
                "[package]\nname = \"main\"\n\n[run]\nmain = \"app\"\njit = true\n",
                getPsiManager().findFile(myFixture.findFileInTempDir("tscript.toml")).getText());
    }

    public void testRenameModuleInAPackageKeepsThePackage() {
        myFixture.addFileToProject("tscript.toml", "[run]\nmain = 'games.tetris'\n");
        myFixture.addFileToProject("src/games/tetris.tscript", "print(1);");
        myFixture.configureFromTempProjectFile("src/games/tetris.tscript");
        myFixture.renameElement(myFixture.getFile(), "snake.tscript");
        myFixture.checkResult("print(1);");
        assertEquals("[run]\nmain = 'games.snake'\n", getPsiManager().findFile(myFixture.findFileInTempDir("tscript.toml")).getText());
    }

    public void testMainResolvesToTheModule() {
        myFixture.addFileToProject("src/game.tscript", "print(1);");
        myFixture.configureByText("tscript.toml", "[run]\nmain = \"ga<caret>me\"\n");
        PsiElement resolved = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset()).resolve();
        assertNotNull(resolved);
        assertEquals("game.tscript", resolved.getContainingFile().getName());

        myFixture.configureByText("tscript.toml", "[package]\nname = \"ga<caret>me\"\n");
        assertNull("only main of [run]", myFixture.getFile().findReferenceAt(myFixture.getCaretOffset()));
    }

    /** The paths of a tscript.toml refer to their files and directories, relative to it. */
    public void testPathsAreReferences() {
        myFixture.addFileToProject("app/code/main.tscript", "print(1);");
        myFixture.addFileToProject("app/libs/natives.jar", "");
        myFixture.addFileToProject("mylib/tscript.toml", "");
        myFixture.addFileToProject("other/tscript.toml", "");
        PsiFile toml = myFixture.addFileToProject("app/tscript.toml", """
                [package]
                name = "code"
                src = ["code"]
                natives = ["libs/natives.jar"]

                [dependencies]
                mylib = { path = "../mylib" }
                regex = "1.2"

                [dependencies.other]
                path = "../other"

                [build]
                out = "out"
                """);
        myFixture.configureFromExistingVirtualFile(toml.getVirtualFile());
        String text = toml.getText();

        assertEquals("app/code", resolvePath(text, "\"code\"]", 1));
        assertEquals("app/libs/natives.jar", resolvePath(text, "natives.jar", 6));
        assertEquals("mylib", resolvePath(text, "../mylib", 5));
        assertEquals("other", resolvePath(text, "../other", 5));
        assertNull("out does not exist yet", resolvePath(text, "\"out\"", 1));
        assertNull("no path", myFixture.getFile().findReferenceAt(text.indexOf("1.2")));
        assertNull("the name is no path", myFixture.getFile().findReferenceAt(text.indexOf("\"code\"\n") + 1));
    }

    /** Renaming a directory updates its path in the tscript.toml. */
    public void testRenameDirectoryUpdatesPath() {
        PsiFile main = myFixture.addFileToProject("app/code/main.tscript", "print(1);");
        PsiFile toml = myFixture.addFileToProject("app/tscript.toml", "[package]\nsrc = \"code\"\n");
        myFixture.renameElement(main.getContainingDirectory(), "sources");
        assertEquals("[package]\nsrc = \"sources\"\n", getPsiManager().findFile(toml.getVirtualFile()).getText());
    }

    /** The path the reference at the offset of the text after the anchor resolves to, relative to the temp directory. */
    private String resolvePath(String text, String anchor, int offset) {
        com.intellij.psi.PsiReference reference = myFixture.getFile().findReferenceAt(text.indexOf(anchor) + offset);
        assertNotNull(anchor, reference);
        PsiElement resolved = reference.resolve();
        if (resolved == null) return null;
        String path = ((com.intellij.psi.PsiFileSystemItem) resolved).getVirtualFile().getPath();
        return path.substring(path.indexOf("/src/") + 5);
    }
}
