package com.tscript.intellij.docs;

import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.JBSplitter;
import com.intellij.ui.SearchTextField;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.ui.treeStructure.Tree;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import com.tscript.runtime.tni.Prelude;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The "Tscript Documentation" tool window: a language reference and the documentation of the
 * standard library (the builtin functions, types and namespaces of the runtime's prelude),
 * like the documentation of the reference implementation's IDE.
 */
public final class TscriptDocsToolWindowFactory implements ToolWindowFactory, DumbAware {

    /** A topic of the tree: a title and its HTML. */
    public record Topic(String title, String html) {
        @Override
        public String toString() {
            return title;
        }
    }

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Tscript");
        DefaultMutableTreeNode language = new DefaultMutableTreeNode("Language");
        for (Topic topic : languageTopics()) language.add(new DefaultMutableTreeNode(topic));
        root.add(language);
        root.add(libraryNode(project));

        JEditorPane view = new JEditorPane("text/html", "");
        view.setEditable(false);
        view.setBorder(JBUI.Borders.empty(8));
        view.addHyperlinkListener(e -> {
            if (e.getEventType() == javax.swing.event.HyperlinkEvent.EventType.ACTIVATED && e.getURL() != null) {
                com.intellij.ide.BrowserUtil.browse(e.getURL());
            }
        });

        Tree tree = new Tree(new DefaultTreeModel(root));
        tree.setRootVisible(false);
        tree.addTreeSelectionListener(e -> {
            Object selected = e.getPath().getLastPathComponent();
            if (selected instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof Topic topic) {
                view.setText(page(topic.html()));
                view.setCaretPosition(0);
            }
        });

        SearchTextField search = new SearchTextField();
        search.addDocumentListener(new DocumentListener() {
            private void filter() {
                String query = search.getText().trim().toLowerCase();
                if (query.isEmpty()) return;
                for (DefaultMutableTreeNode node = root.getFirstLeaf(); node != null; node = node.getNextLeaf()) {
                    if (node.getUserObject() instanceof Topic topic
                            && (topic.title().toLowerCase().contains(query) || topic.html().toLowerCase().contains(query))) {
                        TreePath path = new TreePath(node.getPath());
                        tree.setSelectionPath(path);
                        tree.scrollPathToVisible(path);
                        return;
                    }
                }
            }

            @Override
            public void insertUpdate(DocumentEvent e) {
                filter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filter();
            }
        });

        JPanel left = new JPanel(new BorderLayout());
        left.add(search, BorderLayout.NORTH);
        left.add(new JBScrollPane(tree), BorderLayout.CENTER);
        JBSplitter splitter = new JBSplitter(false, 0.3f);
        splitter.setFirstComponent(left);
        splitter.setSecondComponent(new JBScrollPane(view));

        for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
        tree.setSelectionRow(1);

        Content content = ContentFactory.getInstance().createContent(splitter, "", false);
        toolWindow.getContentManager().addContent(content);
    }

    private static String page(String body) {
        String font = UIUtil.getLabelFont().getFamily();
        return "<html><body style='font-family:" + font + "'>" + body + "</body></html>";
    }

    /** The topics of the language reference (resources/docs/language.html, one section per topic). */
    public static List<Topic> languageTopics() {
        List<Topic> topics = new ArrayList<>();
        String html;
        try (InputStream in = TscriptDocsToolWindowFactory.class.getResourceAsStream("/docs/language.html")) {
            html = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException e) {
            html = "";
        }
        Matcher matcher = Pattern.compile("<section id=\"([^\"]+)\">(.*?)</section>", Pattern.DOTALL).matcher(html);
        while (matcher.find()) topics.add(new Topic(matcher.group(1), matcher.group(2)));
        return topics;
    }

    /** The builtins of the prelude: functions, types (with their methods) and namespaces. */
    private static DefaultMutableTreeNode libraryNode(Project project) {
        DefaultMutableTreeNode library = new DefaultMutableTreeNode("Library");
        ReadAction.run(() -> {
            TscriptFile builtins = TscriptBuiltins.getFile(project);
            if (builtins == null) return;
            DefaultMutableTreeNode functions = new DefaultMutableTreeNode("Functions");
            DefaultMutableTreeNode types = new DefaultMutableTreeNode("Types");
            DefaultMutableTreeNode namespaces = new DefaultMutableTreeNode("Namespaces");
            for (TscriptNamedElement declaration : builtins.getDeclarations()) {
                if (declaration instanceof TscriptNamespaceDeclaration ns) {
                    if (Prelude.INTERNAL.equals(ns.getName())) continue;
                    namespaces.add(typeNode(ns));
                }
                else if (declaration instanceof TscriptClassDeclaration cls) types.add(typeNode(cls));
                else if (declaration instanceof TscriptFunctionDeclaration) functions.add(new DefaultMutableTreeNode(topic(declaration)));
            }
            library.add(functions);
            library.add(types);
            library.add(namespaces);
        });
        return library;
    }

    private static DefaultMutableTreeNode typeNode(TscriptTypeDeclaration type) {
        StringBuilder html = new StringBuilder(documentation(type));
        DefaultMutableTreeNode node = new DefaultMutableTreeNode();
        for (TscriptNamedElement member : type.getMembers()) {
            if (member instanceof TscriptTypeDeclaration nested) {
                node.add(typeNode(nested));
                continue;
            }
            String doc = documentation(member);
            html.append("<hr/>").append(doc);
            node.add(new DefaultMutableTreeNode(new Topic(type.getName() + "." + member.getName(), doc)));
        }
        node.setUserObject(new Topic(type.getName(), html.toString()));
        return node;
    }

    private static Topic topic(TscriptNamedElement element) {
        return new Topic(element.getName(), documentation(element));
    }

    private static String documentation(TscriptNamedElement element) {
        String doc = new TscriptDocumentationProvider().generateDoc(element, null);
        return doc != null ? doc : "<pre>" + TscriptDocumentationProvider.signature(element) + "</pre>";
    }
}
