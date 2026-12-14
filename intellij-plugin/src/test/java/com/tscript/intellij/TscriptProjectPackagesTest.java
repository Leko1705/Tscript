package com.tscript.intellij;

import com.intellij.codeInspection.InspectionManager;
import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiRecursiveElementWalkingVisitor;
import com.intellij.testFramework.IndexingTestUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.PsiTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.index.TscriptModuleIndex;
import com.tscript.intellij.inspections.TscriptUnresolvedReferenceInspection;
import com.tscript.intellij.project.TscriptRegistryCache;
import com.tscript.intellij.tdk.TscriptTdkStartupActivity;
import com.tscript.library.TscriptLibraries;
import com.tscript.pkg.PackageRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The packages of a project ({@code <project>/.tscript/packages}), installed by {@code tscript install}
 * while the project is open: the IDE finds their modules without a restart.
 */
public class TscriptProjectPackagesTest extends BasePlatformTestCase {

    private Path home, app, registry;
    private VirtualFile appRoot;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        home = Files.createTempDirectory("tscript-home");
        Files.createDirectories(home.resolve(TscriptLibraries.BUILTINS_FOLDER));
        app = Files.createTempDirectory("tscript-app");
        registry = Files.createTempDirectory("tscript-registry");
        System.setProperty(TscriptLibraries.HOME_PROPERTY, home.toString());
        System.setProperty(TscriptLibraries.PATH_PROPERTY, "");
        System.setProperty(PackageRegistry.URL_PROPERTY, registry.toUri().toString());
        TscriptRegistryCache.clear();
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            if (appRoot != null) PsiTestUtil.removeContentEntry(getModule(), appRoot);
            System.clearProperty(TscriptLibraries.HOME_PROPERTY);
            System.clearProperty(TscriptLibraries.PATH_PROPERTY);
            System.clearProperty(PackageRegistry.URL_PROPERTY);
            TscriptRegistryCache.clear();
        }
        finally {
            super.tearDown();
        }
    }

    private static void write(Path root, String file, String text) throws Exception {
        Path target = root.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, text);
    }

    /** Opens the app as a content root of the project, with the project file and the main module. */
    private PsiFile openApp() throws Exception {
        write(app, "tscript.toml", "[package]\nname = \"app\"\n\n[dependencies]\neasel = \"0.1\"\n");
        write(app, "src/main.tscript", "from easel import Scene;\nfrom easel.shapes import Circle;\n");
        appRoot = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(app);
        assertNotNull(appRoot);
        appRoot.refresh(false, true);
        PsiTestUtil.addContentRoot(getModule(), appRoot);
        // as when the project opens
        TscriptTdkStartupActivity.firePackagesChanged(getProject());
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        VirtualFile main = appRoot.findFileByRelativePath("src/main.tscript");
        assertNotNull(main);
        return getPsiManager().findFile(main);
    }

    /** What 'tscript install' writes, from outside of the IDE; the IDE sees it at its next refresh. */
    private void installEasel() throws Exception {
        Path packages = TscriptLibraries.projectPackages(app);
        write(packages, "easel/__init__.tscript", "from easel.scene import Scene;\n");
        write(packages, "easel/scene.tscript", "class Scene {}\n");
        write(packages, "easel/shapes.tscript", "class Circle {}\n");
        write(packages, ".installed/easel/tscript.toml", "[package]\nname = \"easel\"\nversion = \"0.1.0\"\n");
        appRoot.refresh(false, true);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
    }

    private List<String> unresolved(PsiFile file) {
        LocalInspectionTool tool = new TscriptUnresolvedReferenceInspection();
        ProblemsHolder holder = new ProblemsHolder(InspectionManager.getInstance(getProject()), file, true);
        PsiElementVisitor visitor = tool.buildVisitor(holder, true);
        file.accept(new PsiRecursiveElementWalkingVisitor() {
            @Override
            public void visitElement(PsiElement element) {
                element.accept(visitor);
                super.visitElement(element);
            }
        });
        return holder.getResults().stream().map(ProblemDescriptor::getDescriptionTemplate).toList();
    }

    public void testPackagesInstalledWhileTheProjectIsOpen() throws Exception {
        PsiFile main = openApp();
        assertNull(TscriptModuleIndex.findModule(getProject(), "easel"));
        assertEquals(2, unresolved(main).size());

        installEasel();
        assertNotNull("the package is found after the install", TscriptModuleIndex.findModule(getProject(), "easel"));
        assertNotNull(TscriptModuleIndex.findModule(getProject(), "easel.shapes"));
        assertNotNull(TscriptModuleIndex.findModule(getProject(), "easel.scene"));
        assertEquals(List.of(), unresolved(main));
    }

    public void testPackagesInstalledIntoAnExistingProjectFolder() throws Exception {
        // .tscript is there already (e.g. from an earlier install of nothing), without packages
        write(app, TscriptLibraries.PROJECT_FOLDER + "/.gitignore", "*\n");
        PsiFile main = openApp();
        assertNull(TscriptModuleIndex.findModule(getProject(), "easel"));

        installEasel();
        assertNotNull("the package is found after the install", TscriptModuleIndex.findModule(getProject(), "easel"));
        assertEquals(List.of(), unresolved(main));
    }

    /** The name of a dependency in the tscript.toml leads to the installed package. */
    public void testDependencyNameRefersToThePackage() throws Exception {
        openApp();
        PsiFile toml = getPsiManager().findFile(appRoot.findChild("tscript.toml"));
        int offset = toml.getText().indexOf("easel =") + 1;
        com.intellij.psi.PsiReference reference = toml.findReferenceAt(offset);
        assertNotNull("the name is a reference", reference);
        assertNull("not installed yet", reference.resolve());

        installEasel();
        reference = toml.findReferenceAt(offset);
        PsiElement resolved = reference.resolve();
        assertNotNull(resolved);
        assertEquals(TscriptLibraries.projectPackages(app).resolve("easel/__init__.tscript").toString(),
                resolved.getContainingFile().getVirtualFile().getPath());
        assertNull("the version is no reference", toml.findReferenceAt(toml.getText().indexOf("0.1")));
        assertNull("the table is no dependency", toml.findReferenceAt(toml.getText().indexOf("name =") + 1));
    }

    public void testUninstalledPackagesAreForgotten() throws Exception {
        PsiFile main = openApp();
        installEasel();
        assertNotNull(TscriptModuleIndex.findModule(getProject(), "easel"));

        com.intellij.openapi.util.io.FileUtil.delete(TscriptLibraries.projectPackages(app).toFile());
        appRoot.refresh(false, true);
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        assertNull(TscriptModuleIndex.findModule(getProject(), "easel"));
        assertEquals(2, unresolved(main).size());
    }

    public void testPackagesInstalledBeforeTheProjectIsOpened() throws Exception {
        Path packages = TscriptLibraries.projectPackages(app);
        write(packages, "easel/__init__.tscript", "from easel.scene import Scene;\n");
        write(packages, "easel/scene.tscript", "class Scene {}\n");
        write(packages, "easel/shapes.tscript", "class Circle {}\n");
        PsiFile main = openApp();
        assertNotNull(TscriptModuleIndex.findModule(getProject(), "easel"));
        assertEquals(List.of(), unresolved(main));
    }
}
