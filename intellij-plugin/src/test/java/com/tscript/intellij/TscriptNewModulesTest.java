package com.tscript.intellij;

import com.intellij.codeInsight.lookup.LookupElement;
import com.intellij.codeInsight.lookup.LookupElementPresentation;
import com.intellij.ide.fileTemplates.FileTemplate;
import com.intellij.ide.fileTemplates.FileTemplateManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.actions.CreateTscriptFileAction;
import com.tscript.intellij.actions.TscriptNewModules;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.lang.TscriptPackageIconProvider;
import com.tscript.library.TscriptLibraries;

import javax.swing.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** New files and packages, module names after the location, and the icons. */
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

    public void testCreateFileInSubfolders() {
        PsiFile created = TscriptNewModules.create(getProject(), directory("src"), List.of("games", "levels"), "first.tscript", template());
        assertNotNull(created);
        assertEquals(project.resolve("src/games/levels/first.tscript"), created.getVirtualFile().toNioPath());
        assertEquals("no module declaration", "", created.getText().trim());
        assertEquals("games.levels.first", ((com.tscript.intellij.psi.TscriptFile) created).getModuleName());
    }

    public void testCreatePackage() {
        PsiFile created = TscriptNewModules.create(getProject(), directory("src"), List.of("shapes", "round"), "__init__.tscript", template());
        assertNotNull(created);
        assertEquals(project.resolve("src/shapes/round/__init__.tscript"), created.getVirtualFile().toNioPath());
        assertEquals("shapes.round", ((com.tscript.intellij.psi.TscriptFile) created).getModuleName());
    }

    public void testCreateOutsideOfSrcIsNamedAfterTheFile() {
        PsiFile created = TscriptNewModules.create(getProject(), directory(""), List.of(), "tool.tscript", template());
        assertNotNull(created);
        assertEquals("tool", ((com.tscript.intellij.psi.TscriptFile) created).getModuleName());
    }

    public void testPackageFolderIcon() throws Exception {
        write("src/games/__init__.tscript", "");
        Files.createDirectories(project.resolve("src/plain"));
        TscriptPackageIconProvider provider = new TscriptPackageIconProvider();
        assertSame(TscriptIcons.PACKAGE, provider.getIcon(directory("src/games"), 0));
        assertNull(provider.getIcon(directory("src/plain"), 0));
    }

    /** A project in the light test project: tscript.toml and its src. */
    private void addSources() {
        myFixture.addFileToProject("tscript.toml", "[package]\nname = \"app\"\n");
        myFixture.addFileToProject("src/utils.tscript", "function hello() {}");
        myFixture.addFileToProject("src/games/tetris.tscript", "function play() {}");
        myFixture.addFileToProject("src/shapes/__init__.tscript", "function area() {}");
        myFixture.addFileToProject("src/shapes/round.tscript", "function radius() {}");
    }

    public void testModulesAreNamedAfterTheirPathInTheLightProject() {
        addSources();
        PsiFile round = myFixture.addFileToProject("src/shapes/round2.tscript", "");
        assertEquals("shapes.round2", ((com.tscript.intellij.psi.TscriptFile) round).getModuleName());
        assertNotNull(com.tscript.intellij.index.TscriptModuleIndex.findModule(getProject(), "games.tetris"));
        assertNotNull(com.tscript.intellij.index.TscriptModuleIndex.findModule(getProject(), "shapes"));
        assertNull(com.tscript.intellij.index.TscriptModuleIndex.findModule(getProject(), "tetris"));
    }

    public void testModuleAndPackageIconsInImportCompletion() {
        addSources();
        myFixture.configureByText("test.tscript", "import <caret>");
        LookupElement[] elements = myFixture.completeBasic();
        assertNotNull(elements);
        assertSame(TscriptIcons.MODULE, icon(elements, "utils"));
        assertSame(TscriptIcons.FILE, TscriptIcons.MODULE);
        assertSame("a folder that only holds modules", TscriptIcons.PACKAGE, icon(elements, "games"));
    }

    public void testPackagesHaveThePackageIconInCompletion() {
        addSources();
        myFixture.configureByText("test.tscript", "import <caret>");
        LookupElement[] elements = myFixture.completeBasic();
        assertNotNull(elements);
        assertSame("a package (with an __init__.tscript)", TscriptIcons.PACKAGE, icon(elements, "shapes"));

        myFixture.configureByText("other.tscript", "import shapes.<caret>");
        elements = myFixture.completeBasic();
        assertNotNull(elements);
        assertSame("a module in a package", TscriptIcons.MODULE, icon(elements, "round"));

        myFixture.configureByText("use.tscript", "import shapes;\nvar shapesCount = 1;\nshape<caret>");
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
