package com.tscript.intellij;

import com.intellij.execution.filters.Filter;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.roots.AdditionalLibraryRootsListener;
import com.intellij.openapi.roots.SyntheticLibrary;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.testFramework.IndexingTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.run.TscriptConsoleFilter;
import com.tscript.intellij.tdk.TscriptLibraryRoots;
import com.tscript.intellij.tdk.TscriptTdk;
import com.tscript.intellij.tdk.TscriptTdkLibraryProvider;
import com.tscript.library.TscriptLibraries;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

/** The library roots TSCRIPT_HOME and TSCRIPT_PATH in the IDE (set by system properties here). */
public class TscriptLibraryRootsTest extends BasePlatformTestCase {

    /** the builtins: $TSCRIPT_HOME/lib */
    private Path home;
    private Path path;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        Path tscriptHome = Files.createTempDirectory("tscript-home");
        home = Files.createDirectories(tscriptHome.resolve(TscriptLibraries.BUILTINS_FOLDER));
        path = Files.createTempDirectory("tscript-path");
        System.setProperty(TscriptLibraries.HOME_PROPERTY, tscriptHome.toString());
        System.setProperty(TscriptLibraries.PATH_PROPERTY, path.toString());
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

    private void write(Path root, String file, String text) throws Exception {
        Path target = root.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, text);
    }

    /** Refreshes the roots and indexes them as libraries. */
    private void indexRoots() {
        List<VirtualFile> roots = List.of(
                LocalFileSystem.getInstance().refreshAndFindFileByNioFile(home),
                LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path));
        for (VirtualFile root : roots) root.refresh(false, true);
        WriteAction.run(() -> AdditionalLibraryRootsListener.fireAdditionalLibraryChanged(
                getProject(), TscriptTdkLibraryProvider.LIBRARY_ROOTS_NAME, List.of(), roots, TscriptTdkLibraryProvider.LIBRARY_ROOTS_NAME));
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
    }

    public void testModuleNamesFollowTheLocation() throws Exception {
        write(path, "regex/__init__.tscript", "function name() {}\n");
        write(path, "regex/re/bar.tscript", "function name() {}\n");
        VirtualFile init = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path.resolve("regex/__init__.tscript"));
        VirtualFile bar = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path.resolve("regex/re/bar.tscript"));
        assertEquals("regex", TscriptLibraryRoots.moduleNameOf(init));
        assertEquals("regex.re.bar", TscriptLibraryRoots.moduleNameOf(bar));
        assertEquals("regex", ((TscriptFile) getPsiManager().findFile(init)).getModuleName());
    }

    public void testRootsAreExternalLibrariesAndImportsResolve() throws Exception {
        write(path, "regex/__init__.tscript", "function name() {}\n");
        write(path, "regex/foo.tscript", "function fooName() {}\n");
        indexRoots();

        Collection<SyntheticLibrary> libraries = new TscriptTdkLibraryProvider().getAdditionalProjectLibraries(getProject());
        assertTrue(libraries.stream().anyMatch(l -> l.getSourceRoots().contains(LocalFileSystem.getInstance().findFileByNioFile(path))));

        myFixture.configureByText("main.tscript", "import reg<caret>ex;\n");
        PsiElement resolved = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset()).resolve();
        assertNotNull(resolved);
        assertEquals("__init__.tscript", resolved.getContainingFile().getName());

        myFixture.configureByText("main.tscript", "import regex.fo<caret>o;\n");
        resolved = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset()).resolve();
        assertNotNull(resolved);
        assertEquals("foo.tscript", resolved.getContainingFile().getName());
    }

    public void testIncludesAreFoundInTheRoots() throws Exception {
        write(path, "snippets/colors.tscript", "var red = 1;\n");
        indexRoots();
        myFixture.configureByText("main.tscript", "include \"snippets/col<caret>ors\";\n");
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull(reference);
        PsiElement resolved = reference.resolve();
        assertInstanceOf(resolved, TscriptFile.class);
        assertEquals("colors.tscript", ((TscriptFile) resolved).getName());
    }

    /** The include string proposes the files next to the including file, of the library roots and of the tdk. */
    public void testIncludesOfLibrariesAndTheTdkAreCompleted() throws Exception {
        write(path, "snippets/colors.tscript", "var red = 1;\n");
        write(home, "regex/__init__.tscript", "function match() {}\n");
        write(path, ".hidden/secret.tscript", "var x;\n");
        indexRoots();
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(TscriptTdk.getDirectory());
        myFixture.addFileToProject("local.tscript", "var y;\n");
        myFixture.configureByText("main.tscript", "include \"<caret>\";\n");
        myFixture.completeBasic();
        List<String> variants = myFixture.getLookupElementStrings();
        assertNotNull(variants);
        assertContainsElements(variants, "local.tscript", "snippets/colors.tscript", "regex", "regex/__init__.tscript",
                TscriptTdk.MARKER_FILE);
        assertDoesntContain(variants, "main.tscript", ".hidden/secret.tscript");
        // the files of the project first
        assertEquals("local.tscript", variants.get(0));

        myFixture.configureByText("other.tscript", "include \"snip<caret>\";\n");
        myFixture.completeBasic();
        myFixture.checkResult("include \"snippets/colors.tscript<caret>\";\n");
    }

    /** A module of the standard library (the tdk) can be included, as by the compiler. */
    public void testIncludesOfTheTdkResolve() {
        com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(getTestRootDisposable(), TscriptTdk.getDirectory().toString());
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(TscriptTdk.getDirectory());
        myFixture.configureByText("main.tscript", "include \"thread<caret>ing\";\n");
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull(reference);
        PsiElement resolved = reference.resolve();
        assertInstanceOf(resolved, TscriptFile.class);
        assertEquals(TscriptTdk.MARKER_FILE, ((TscriptFile) resolved).getName());
    }

    public void testStdInHomeReplacesTheBundledTdk() throws Exception {
        myFixture.addFileToProject("tscript.toml", "[run]\nmain = \"main\"\n");
        assertFalse(TscriptLibraryRoots.providesTdk());
        assertTrue(TscriptTdkLibraryProvider.usesBundledTdk(getProject()));

        write(home, TscriptTdk.MARKER_FILE, "");
        assertTrue(TscriptLibraryRoots.providesTdk());
        assertFalse(TscriptTdkLibraryProvider.usesBundledTdk(getProject()));
        assertTrue(TscriptTdk.hasOwnTdk(java.nio.file.Path.of("tscript.toml"), "[run]\nmain = \"main\"\n"));
    }

    /** Frames of modules outside the project (here: of TSCRIPT_PATH) are grayed links, those of the project are not. */
    public void testConsoleLinksToLibraryModulesAreGrayed() throws Exception {
        write(path, "regex/__init__.tscript", "function name() {}\n");
        indexRoots();
        myFixture.addFileToProject("utils.tscript", "function helper() {}\n");
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());

        TscriptConsoleFilter filter = new TscriptConsoleFilter(getProject());
        String projectFrame = "    in helper (line: 1; module: utils)\n";
        String libraryFrame = "    in name (line: 1; module: regex)\n";

        Filter.Result project = filter.applyFilter(projectFrame, projectFrame.length());
        assertNotNull(project);
        assertEquals(1, project.getResultItems().size());
        assertFalse(isGrayed(project.getResultItems().get(0)));

        Filter.Result library = filter.applyFilter(libraryFrame, libraryFrame.length());
        assertNotNull(library);
        assertEquals(1, library.getResultItems().size());
        Filter.ResultItem item = library.getResultItems().get(0);
        assertNotNull(item.getHyperlinkInfo());
        assertTrue(isGrayed(item));
    }

    private static boolean isGrayed(Filter.ResultItem item) {
        return item.getHighlightAttributes() != null;
    }
}
