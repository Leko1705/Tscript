package runtime;

import com.tscript.cli.PathSetup;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Putting 'tscript' on the PATH (tscript self install --modify-path, ./gradlew installTscript), in a fake home directory. */
public class PathSetupTest {

    private Path home;
    private Path bin;

    @BeforeEach
    public void createHome() throws IOException {
        home = Files.createTempDirectory("tscript-user");
        bin = Files.createDirectories(home.resolve(".tscript/bin"));
        Files.writeString(bin.resolve("tscript"), "#!/bin/sh\n");
    }

    private String setup(String path, String shell, String os, String... more) throws IOException {
        Map<String, String> variables = new HashMap<>();
        variables.put("PATH", path);
        if (shell != null) variables.put("SHELL", shell);
        for (int i = 0; i + 1 < more.length; i += 2) variables.put(more[i], more[i + 1]);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PathSetup.addToPath(bin, new PathSetup.Environment(home, variables, os), new PrintStream(buffer, true, StandardCharsets.UTF_8));
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    public void nothingIfOnThePath() throws IOException {
        String output = setup("/usr/bin:" + bin, "/bin/bash", "Linux");
        Assertions.assertTrue(output.contains("is on your PATH"), output);
        Assertions.assertFalse(Files.exists(home.resolve(".bashrc")));
    }

    @Test
    public void linkInLocalBin() throws IOException {
        String path = "/usr/bin:" + home.resolve(".local/bin");
        String output = setup(path, "/bin/bash", "Linux");
        Path link = home.resolve(".local/bin/tscript");
        Assertions.assertTrue(Files.isSymbolicLink(link), output);
        Assertions.assertEquals(bin.resolve("tscript"), Files.readSymbolicLink(link));
        Assertions.assertFalse(Files.exists(home.resolve(".bashrc")), "no startup file is changed");
        // again: the link is replaced
        setup(path, "/bin/bash", "Linux");
        Assertions.assertTrue(Files.isSymbolicLink(link));

        // a file of its own there is not replaced: a block in the startup file instead
        Files.delete(link);
        Files.writeString(link, "mine");
        output = setup(path, "/bin/bash", "Linux");
        Assertions.assertEquals("mine", Files.readString(link));
        Assertions.assertTrue(Files.readString(home.resolve(".bashrc")).contains(PathSetup.BLOCK_START), output);
    }

    @Test
    public void blockInTheStartupFile() throws IOException {
        Path bashrc = home.resolve(".bashrc");
        Files.writeString(bashrc, "alias ll='ls -l'");
        String output = setup("/usr/bin", "/bin/bash", "Linux");
        String expected = "alias ll='ls -l'\n" + PathSetup.BLOCK_START + "\nexport PATH=\"" + bin + ":$PATH\"\n" + PathSetup.BLOCK_END + "\n";
        Assertions.assertEquals(expected, Files.readString(bashrc));
        Assertions.assertTrue(output.contains("added " + bin + " to the PATH in " + bashrc), output);
        Assertions.assertTrue(output.contains("Open a new terminal"), output);
        // installing again: still one block
        setup("/usr/bin", "/bin/bash", "Linux");
        Assertions.assertEquals(expected, Files.readString(bashrc));
    }

    @Test
    public void startupFilesOfTheShells() throws IOException {
        setup("/usr/bin", "/bin/zsh", "Linux");
        Assertions.assertTrue(Files.readString(home.resolve(".zshrc")).contains("export PATH=\"" + bin + ":$PATH\""));

        Path zdotdir = Files.createDirectories(home.resolve("zsh"));
        setup("/usr/bin", "/usr/bin/zsh", "Linux", "ZDOTDIR", zdotdir.toString());
        Assertions.assertTrue(Files.exists(zdotdir.resolve(".zshrc")));

        setup("/usr/bin", "/usr/local/bin/fish", "Linux");
        Assertions.assertTrue(Files.readString(home.resolve(".config/fish/config.fish")).contains("set -gx PATH \"" + bin + "\" $PATH"));

        setup("/usr/bin", "/bin/bash", "Mac OS X");
        Assertions.assertTrue(Files.readString(home.resolve(".bash_profile")).contains(PathSetup.BLOCK_START), "login shells of macOS");

        setup("/usr/bin", null, "Linux");
        Assertions.assertTrue(Files.readString(home.resolve(".profile")).contains(PathSetup.BLOCK_START));
    }

    /** The blocks of install.sh and of the installer are the same: install.sh --uninstall removes them. */
    @Test
    public void sameBlockAsTheInstallScript() throws IOException {
        String script = Files.readString(Path.of("distribution/install.sh"));
        Assertions.assertTrue(script.contains("BLOCK_START=\"" + PathSetup.BLOCK_START + "\""));
        Assertions.assertTrue(script.contains("BLOCK_END=\"" + PathSetup.BLOCK_END + "\""));
    }
}
