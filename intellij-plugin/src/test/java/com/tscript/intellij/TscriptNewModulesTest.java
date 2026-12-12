package com.tscript.intellij;

import com.intellij.codeInsight.lookup.LookupElement;
import com.intellij.codeInsight.lookup.LookupElementPresentation;
import com.intellij.codeInspection.InspectionManager;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.codeInspection.QuickFix;
import com.intellij.ide.fileTemplates.FileTemplate;
import com.intellij.ide.fileTemplates.FileTemplateManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.actions.CreateTscriptFileAction;
import com.tscript.intellij.actions.TscriptNewModules;
import com.tscript.intellij.inspections.TscriptModuleLocationInspection;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.lang.TscriptPackageIconProvider;
import com.tscript.library.TscriptLibraries;

import javax.swing.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** New files and packages, their module names after the location, the location inspection and the icons. */
public class TscriptNewModulesTest extends BasePlatformTestCase {

    private Path project;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        // no library roots of the machine
        System.setProperty(TscriptLibraries.HOME_PROPERTY, "");
        System.setProperty(TscriptLibraries.PATH_PROPERTY, "");
        project = Files.createTempDirectory("tscript-project");
        Files.writeString(project.resolve("tscript.toml"), "[package]\nname = \"app\"\n");
        Files.createDirectories(project.resolve("src/games"));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            System.clearProperty(TscriptLibraries.HOME_PROPERTY);
            System.clearProperty(TscriptLibraries.PATH_PROPERTY);
        }
        finally {
            super.tearDown();
        }
    }

    private VirtualFile file(String relative) {
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(project.resolve(relative));
        assertNotNull(relative, file);
        return file;
    }

    private PsiFile write(String relative, String text) throws Exception {
        Path path = project.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
        return getPsiManager().findFile(file(relative));
    }

    private PsiDirectory directory(String relative) {
        return getPsiManager().findDirectory(file(relative));
    }

    private FileTemplate template() {
        return FileTemplateManager.getInstance(getProject()).getInternalTemplate(CreateTscriptFileAction.FILE_TEMPLATE);
    }

    private ProblemDescriptor[] inspect(PsiFile file) {
        ProblemDescriptor[] problems = new TscriptModuleLocationInspection().checkFile(file, InspectionManager.getInstance(getProject()), false);
        return problems == null ? new ProblemDescriptor[0] : problems;
    }

    public void testPackagesOfTheLocation() {
        assertEquals(List.of(), TscriptNewModules.packagesOf(file("src")));
        assertEquals(List.of("games"), TscriptNewModules.packagesOf(file("src/games")));
        assertNull("outside of src", TscriptNewModules.packagesOf(file("")));
    }

    public void testSourceDirectoryOfTheProjectFile() throws Exception {
        Files.writeString(project.resolve("tscript.toml"), "[package]\nname = \"app\"\nsrc = \"source\"\n");
        Files.createDirectories(project.resolve("source/a"));
        assertEquals(List.of("a"), TscriptNewModules.packagesOf(file("source/a")));
    }

    public void testNoSourceDirectoryWithoutProjectFile() throws Exception {
        // as for the runtime: without a project file, files are named after the file (a folder named src means nothing)
        Files.delete(project.resolve("tscript.toml"));
        file("").refresh(false, true);
        assertNull(TscriptNewModules.packagesOf(file("src/games")));
    }

    public void testModulesAreNamedAfterTheirPath() throws Exception {
        assertEquals("games.tetris", ((com.tscript.intellij.psi.TscriptFile) write("src/games/tetris.tscript", "print(1);\n")).getModuleName());
        assertEquals("games", ((com.tscript.intellij.psi.TscriptFile) write("src/games/__init__.tscript", "print(1);\n")).getModuleName());
        assertEquals("main", ((com.tscript.intellij.psi.TscriptFile) write("src/main.tscript", "print(1);\n")).getModuleName());
        assertEquals("a declaration wins (with a warning)", "other",
                ((com.tscript.intellij.psi.TscriptFile) write("src/games/snake.tscript", "module other;\n")).getModuleName());
        assertEquals("outside of the sources: the file name", "tool",
                ((com.tscript.intellij.psi.TscriptFile) write("tool.tscript", "print(1);\n")).getModuleName());
        assertEquals("a path that names no module: the file name", "helper",
                ((com.tscript.intellij.psi.TscriptFile) write("src/my-folder/helper.tscript", "print(1);\n")).getModuleName());
    }

    public void testSourceDirectoriesFollowTheProjectFile() throws Exception {
        PsiFile file = write("source/games/tetris.tscript", "print(1);\n");
        assertEquals("not in src yet", "tetris", ((com.tscript.intellij.psi.TscriptFile) file).getModuleName());
        VirtualFile toml = file("tscript.toml");
        WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            try {
                toml.setBinaryContent("[package]\nname = \"app\"\nsrc = \"source\"\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
        });
        assertEquals("games.tetris", ((com.tscript.intellij.psi.TscriptFile) file).getModuleName());
    }

    public void testModuleNames() {
        assertEquals("games.tetris", TscriptNewModules.moduleName(directory("src/games"), "tetris.tscript", "x"));
        assertEquals("games", TscriptNewModules.moduleName(directory("src/games"), "__init__", "x"));
        assertEquals("main", TscriptNewModules.moduleName(directory("src"), "main", "x"));
        assertEquals("fallback outside of src", "x", TscriptNewModules.moduleName(directory(""), "tool", "x"));
        assertEquals("src/__init__ names no module", "x", TscriptNewModules.moduleName(directory("src"), "__init__", "x"));
        assertEquals("invalid file name", "x", TscriptNewModules.moduleName(directory("src/games"), "my file", "x"));
        assertEquals("my_file", TscriptNewModules.fileModuleName("my file"));
    }

    public void testCreateFileInSubfolders() {
        PsiFile created = TscriptNewModules.create(getProject(), directory("src"), List.of("games", "levels"), "first.tscript", template(), "first");
        assertNotNull(created);
        assertEquals(project.resolve("src/games/levels/first.tscript"), created.getVirtualFile().toNioPath());
        assertTrue(created.getText(), created.getText().startsWith("module games.levels.first;"));
    }

    public void testCreatePackage() {
        PsiFile created = TscriptNewModules.create(getProject(), directory("src"), List.of("shapes", "round"), "__init__.tscript", template(), "shapes.round");
        assertNotNull(created);
        assertEquals(project.resolve("src/shapes/round/__init__.tscript"), created.getVirtualFile().toNioPath());
        assertTrue(created.getText(), created.getText().startsWith("module shapes.round;"));
    }

    public void testCreateOutsideOfSrcUsesTheFallback() {
        PsiFile created = TscriptNewModules.create(getProject(), directory(""), List.of(), "tool.tscript", template(), "tool");
        assertNotNull(created);
        assertTrue(created.getText(), created.getText().startsWith("module tool;"));
    }

    public void testMatchingDeclarationsHaveNoProblem() throws Exception {
        assertEmpty(inspect(write("src/games/tetris.tscript", "module games.tetris;\nprint(1);\n")));
        assertEmpty(inspect(write("src/games/__init__.tscript", "module games;\nprint(1);\n")));
        assertEmpty(inspect(write("src/main.tscript", "print(1);\n")));
        assertEquals("outside of src", 0, inspect(write("tool.tscript", "module whatever;\nprint(1);\n")).length);
    }

    public void testMismatchingDeclarationIsFixed() throws Exception {
        PsiFile file = write("src/games/tetris.tscript", "module tetris;\nprint(1);\n");
        ProblemDescriptor[] problems = inspect(file);
        assertEquals(1, problems.length);
        assertTrue(problems[0].getDescriptionTemplate(), problems[0].getDescriptionTemplate().contains("'games.tetris'"));
        applyFix(problems[0]);
        assertEquals("module games.tetris;\nprint(1);\n", file.getText());
        assertEmpty(inspect(file));
    }

    public void testFilesWithoutDeclarationHaveNoProblem() throws Exception {
        assertEmpty(inspect(write("src/games/__init__.tscript", "print(1);\n")));
        assertEmpty(inspect(write("src/games/tetris.tscript", "print(1);\n")));
    }

    public void testMismatchingDeclarationIsRemoved() throws Exception {
        PsiFile file = write("src/games/tetris.tscript", "module tetris;\nprint(1);\n");
        ProblemDescriptor[] problems = inspect(file);
        assertEquals(1, problems.length);
        assertEquals(2, problems[0].getFixes().length);
        applyFix(problems[0], 1);
        assertEquals("print(1);\n", file.getText());
        assertEmpty(inspect(file));
    }

    private void applyFix(ProblemDescriptor problem) {
        applyFix(problem, 0);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void applyFix(ProblemDescriptor problem, int index) {
        QuickFix fix = problem.getFixes()[index];
        WriteCommandAction.runWriteCommandAction(getProject(), () -> fix.applyFix(getProject(), problem));
        PsiDocumentManager.getInstance(getProject()).commitAllDocuments();
        FileDocumentManager.getInstance().saveAllDocuments();
    }

    public void testPackageFolderIcon() throws Exception {
        write("src/games/__init__.tscript", "module games;\n");
        Files.createDirectories(project.resolve("src/plain"));
        TscriptPackageIconProvider provider = new TscriptPackageIconProvider();
        assertSame(TscriptIcons.PACKAGE, provider.getIcon(directory("src/games"), 0));
        assertNull(provider.getIcon(directory("src/plain"), 0));
    }

    public void testModuleAndPackageIconsInImportCompletion() {
        myFixture.addFileToProject("utils.tscript", "module utils;\nfunction hello() {}");
        myFixture.addFileToProject("tetris.tscript", "module games.tetris;\nfunction play() {}");
        myFixture.configureByText("test.tscript", "module m;\nimport <caret>");
        LookupElement[] elements = myFixture.completeBasic();
        assertNotNull(elements);
        assertSame(TscriptIcons.MODULE, icon(elements, "utils"));
        assertSame(TscriptIcons.FILE, TscriptIcons.MODULE);
        assertSame(TscriptIcons.PACKAGE, icon(elements, "games"));
    }

    public void testPackagesHaveThePackageIconInCompletion() {
        myFixture.addFileToProject("shapes/__init__.tscript", "module shapes;\nfunction area() {}");
        myFixture.addFileToProject("shapes/round.tscript", "module shapes.round;\nfunction radius() {}");
        myFixture.configureByText("test.tscript", "module m;\nimport <caret>");
        LookupElement[] elements = myFixture.completeBasic();
        assertNotNull(elements);
        assertSame("a package (with an __init__.tscript)", TscriptIcons.PACKAGE, icon(elements, "shapes"));

        myFixture.configureByText("other.tscript", "module other;\nimport shapes.<caret>");
        elements = myFixture.completeBasic();
        assertNotNull(elements);
        assertSame("a module in a package", TscriptIcons.MODULE, icon(elements, "round"));

        myFixture.configureByText("use.tscript", "module use;\nimport shapes;\nvar shapesCount = 1;\nshape<caret>");
        elements = myFixture.completeBasic();
        assertNotNull(elements);
        assertSame("an imported package", TscriptIcons.PACKAGE, icon(elements, "shapes"));
    }

    private static Icon icon(LookupElement[] elements, String name) {
        for (LookupElement element : elements) {
            if (!element.getLookupString().equals(name)) continue;
            LookupElementPresentation presentation = new LookupElementPresentation();
            element.renderElement(presentation);
            return presentation.getIcon();
        }
        fail("no lookup element " + name);
        return null;
    }
}
