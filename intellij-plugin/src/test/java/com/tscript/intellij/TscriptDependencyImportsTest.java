package com.tscript.intellij;

import com.intellij.codeInspection.InspectionManager;
import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.LocalQuickFix;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.codeInspection.QuickFix;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.roots.AdditionalLibraryRootsListener;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiRecursiveElementWalkingVisitor;
import com.intellij.testFramework.IndexingTestUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.inspections.TscriptUndeclaredDependencyInspection;
import com.tscript.intellij.inspections.TscriptUnresolvedReferenceInspection;
import com.tscript.intellij.project.TscriptProjectDependencies;
import com.tscript.intellij.project.TscriptRegistryCache;
import com.tscript.intellij.tdk.TscriptTdkLibraryProvider;
import com.tscript.library.TscriptLibraries;
import com.tscript.pkg.PackageRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Imports and the [dependencies] of the project: undeclared packages and packages of the registry. */
public class TscriptDependencyImportsTest extends BasePlatformTestCase {

    private Path home, app, registry;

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

    /** The file of the app, with the global packages indexed as a library. */
    private PsiFile appFile(String toml, String source) throws Exception {
        write(app, "tscript.toml", toml);
        write(app, "src/main.tscript", source);
        VirtualFile packages = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(home.resolve(TscriptLibraries.PACKAGES_FOLDER));
        if (packages != null) {
            packages.refresh(false, true);
            WriteAction.run(() -> AdditionalLibraryRootsListener.fireAdditionalLibraryChanged(getProject(),
                    TscriptTdkLibraryProvider.LIBRARY_ROOTS_NAME, List.of(), List.of(packages), TscriptTdkLibraryProvider.LIBRARY_ROOTS_NAME));
            IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        }
        VirtualFile main = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(app.resolve("src/main.tscript"));
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(app.resolve("tscript.toml"));
        return getPsiManager().findFile(main);
    }

    private List<ProblemDescriptor> inspect(LocalInspectionTool tool, PsiFile file) {
        ProblemsHolder holder = new ProblemsHolder(InspectionManager.getInstance(getProject()), file, true);
        PsiElementVisitor visitor = tool.buildVisitor(holder, true);
        file.accept(new PsiRecursiveElementWalkingVisitor() {
            @Override
            public void visitElement(PsiElement element) {
                element.accept(visitor);
                super.visitElement(element);
            }
        });
        return holder.getResults();
    }

    private static List<String> fixes(ProblemDescriptor problem) {
        List<String> names = new ArrayList<>();
        if (problem.getFixes() != null) for (QuickFix<?> fix : problem.getFixes()) names.add(((LocalQuickFix) fix).getName());
        return names;
    }

    public void testDeclaredDependencies() {
        TscriptProjectDependencies dependencies = TscriptProjectDependencies.parse(app.resolve("tscript.toml"),
                "[dependencies]\ncolors = \"1.2\"\nmylib = { path = \"../mylib\" }\n");
        assertNotNull(dependencies);
        assertEquals(Set.of("colors", "mylib"), dependencies.declared());
        assertEquals(Set.of("colors"), dependencies.installed());
        assertNull(TscriptProjectDependencies.parse(app.resolve("tscript.toml"), "[dependencies\n"));
    }

    public void testImportOfAnUndeclaredPackage() throws Exception {
        Path packages = home.resolve(TscriptLibraries.PACKAGES_FOLDER);
        write(packages, "colors/__init__.tscript", "function red() {}\n");
        write(packages, ".installed/colors/tscript.toml", "[package]\nname = \"colors\"\nversion = \"1.2.3\"\n");
        write(packages, ".installed/colors/source.toml", "source = \"registry+https://example.org/registry/\"\n");
        write(packages, "handmade/__init__.tscript", "function make() {}\n"); // copied by hand: not checked
        write(packages, "declared/__init__.tscript", "function d() {}\n");
        write(packages, ".installed/declared/tscript.toml", "[package]\nname = \"declared\"\nversion = \"0.1.0\"\n");

        PsiFile file = appFile("[package]\nname = \"app\"\n\n[dependencies]\ndeclared = \"0.1\"\n",
                "import colors;\nimport handmade;\nimport declared;\n");
        List<ProblemDescriptor> problems = inspect(new TscriptUndeclaredDependencyInspection(), file);
        assertEquals(problems.stream().map(ProblemDescriptor::getDescriptionTemplate).toList().toString(), 1, problems.size());
        assertTrue(problems.get(0).getDescriptionTemplate().contains("Package 'colors' is not declared"));
        assertEquals(List.of("Add 'colors = \"1.2\"' to tscript.toml and install it"), fixes(problems.get(0)));
    }

    public void testUnresolvedImportOfAPackageOfTheRegistry() throws Exception {
        write(registry, "names.json", "{ \"shapes\": \"2.1.0\" }\n");
        write(registry, "index/shapes.json", """
                {
                  "name": "shapes",
                  "owners": ["ada"],
                  "versions": {
                    "2.1.0": { "url": "https://example.org/shapes-2.1.0.zip", "sha256": "%s", "dependencies": {}, "natives": false },
                    "2.0.0": { "url": "https://example.org/shapes-2.0.0.zip", "sha256": "%s", "dependencies": {}, "natives": false }
                  }
                }
                """.formatted("a".repeat(64), "b".repeat(64)));
        long end = System.currentTimeMillis() + 20_000;
        while (TscriptRegistryCache.state("shapes") != TscriptRegistryCache.State.KNOWN && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        assertEquals(TscriptRegistryCache.State.KNOWN, TscriptRegistryCache.state("shapes"));

        PsiFile file = appFile("[package]\nname = \"app\"\n\n[dependencies]\nmissing = \"1.0\"\n",
                "import shapes;\nimport nothing;\nimport missing;\n");
        List<ProblemDescriptor> problems = inspect(new TscriptUnresolvedReferenceInspection(), file);
        assertEquals(problems.stream().map(ProblemDescriptor::getDescriptionTemplate).toList().toString(), 3, problems.size());
        ProblemDescriptor shapes = problems.get(0), nothing = problems.get(1), missing = problems.get(2);
        assertTrue(shapes.getDescriptionTemplate(), shapes.getDescriptionTemplate().contains("the registry has the package 'shapes'"));
        assertEquals(List.of("Add 'shapes = \"2.1\"' to tscript.toml and install it"), fixes(shapes));
        assertEquals(List.of(), fixes(nothing));
        assertTrue(missing.getDescriptionTemplate(), missing.getDescriptionTemplate().contains("that is not installed"));
        assertEquals(List.of("Install the packages of the project (tscript install)"), fixes(missing));
    }
}
