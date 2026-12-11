package com.tscript.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Puts the {@code tscript} command of an installation on the user's PATH, as the install
 * scripts do ({@code distribution/install.sh}, {@code install.ps1}), so that
 * {@code tscript self install --modify-path} (and {@code ./gradlew installTscript}) and an
 * installation by script leave the same traces, which {@code install.sh --uninstall} removes:
 * <ul>
 *     <li>Linux and macOS: if the bin directory is on the PATH, nothing. Else if
 *     {@code ~/.local/bin} is on the PATH, a link {@code ~/.local/bin/tscript}. Else a block
 *     between {@value #BLOCK_START} and {@value #BLOCK_END} in the startup file of the shell
 *     ({@code .zshrc}, {@code .bashrc} (and on macOS {@code .bash_profile}), fish's
 *     {@code config.fish}, else {@code .profile}), replacing the block of an earlier installation.</li>
 *     <li>Windows: the bin directory in the user's {@code Path} (registry).</li>
 * </ul>
 */
public final class PathSetup {

    public static final String BLOCK_START = "# >>> tscript >>>";
    public static final String BLOCK_END = "# <<< tscript <<<";

    /** What the setup sees of the system: the user's home, the environment and the operating system. */
    public record Environment(Path userHome, Map<String, String> variables, String osName) {

        public static Environment current() {
            return new Environment(Path.of(System.getProperty("user.home")), System.getenv(), System.getProperty("os.name"));
        }

        boolean isWindows() {
            return osName.toLowerCase(Locale.ROOT).startsWith("windows");
        }

        boolean isMac() {
            return osName.toLowerCase(Locale.ROOT).startsWith("mac");
        }

        String variable(String name) {
            if (!isWindows()) return variables.get(name);
            // names of environment variables are case insensitive on Windows (Path)
            for (Map.Entry<String, String> entry : variables.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(name)) return entry.getValue();
            }
            return null;
        }

        /** Whether the directory is an entry of the PATH. */
        boolean onPath(Path directory) {
            String path = variable("PATH");
            if (path == null) return false;
            Path wanted = directory.toAbsolutePath().normalize();
            String separator = isWindows() ? ";" : ":";
            for (String entry : path.split(separator)) {
                if (entry.isBlank()) continue;
                try {
                    Path candidate = Path.of(entry.strip()).toAbsolutePath().normalize();
                    if (isWindows() ? candidate.toString().equalsIgnoreCase(wanted.toString()) : candidate.equals(wanted)) return true;
                }
                catch (RuntimeException ignored) {
                    // not a path
                }
            }
            return false;
        }
    }

    private PathSetup() {
    }

    /**
     * Makes {@code tscript} of the bin directory a command; prints what was done and what the
     * user still has to do.
     * @param bin the bin directory of the installation (with {@code tscript} and {@code tscript.bat})
     */
    public static void addToPath(Path bin, Environment environment, PrintStream out) throws IOException {
        bin = bin.toAbsolutePath().normalize();
        if (environment.onPath(bin)) {
            out.println("'tscript' is ready: " + bin + " is on your PATH.");
            return;
        }
        if (environment.isWindows()) {
            addToWindowsPath(bin, out);
            return;
        }

        Path localBin = environment.userHome().resolve(".local/bin");
        Path link = localBin.resolve("tscript");
        if (environment.onPath(localBin) && (!Files.exists(link, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(link))) {
            Files.createDirectories(localBin);
            Files.deleteIfExists(link);
            Files.createSymbolicLink(link, bin.resolve("tscript"));
            out.println("'tscript' is ready: linked " + link + " -> " + bin.resolve("tscript"));
            return;
        }
        for (Path file : startupFiles(environment)) {
            addBlock(file, bin);
            out.println("added " + bin + " to the PATH in " + file);
        }
        out.println("Open a new terminal (or run: export PATH=\"" + bin + ":$PATH\") to use 'tscript'.");
    }

    /** The startup files of the user's shell that get the PATH entry. */
    static List<Path> startupFiles(Environment environment) {
        Path home = environment.userHome();
        String shell = environment.variable("SHELL");
        String name = shell == null || shell.isBlank() ? "sh" : Path.of(shell).getFileName().toString();
        return switch (name) {
            case "zsh" -> {
                String zdotdir = environment.variable("ZDOTDIR");
                yield List.of((zdotdir == null || zdotdir.isBlank() ? home : Path.of(zdotdir)).resolve(".zshrc"));
            }
            // login shells (the default of macOS' Terminal) do not read .bashrc
            case "bash" -> environment.isMac() ? List.of(home.resolve(".bashrc"), home.resolve(".bash_profile")) : List.of(home.resolve(".bashrc"));
            case "fish" -> List.of(home.resolve(".config/fish/config.fish"));
            default -> List.of(home.resolve(".profile"));
        };
    }

    /** Adds the block that puts the bin directory on the PATH, replacing the one of an earlier installation. */
    static void addBlock(Path file, Path bin) throws IOException {
        List<String> lines = Files.exists(file) ? new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8)) : new ArrayList<>();
        removeBlock(lines);
        String line = file.getFileName().toString().endsWith(".fish")
                ? "set -gx PATH \"" + bin + "\" $PATH"
                : "export PATH=\"" + bin + ":$PATH\"";
        lines.addAll(List.of(BLOCK_START, line, BLOCK_END));
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    private static void removeBlock(List<String> lines) {
        boolean skip = false;
        for (var iterator = lines.iterator(); iterator.hasNext(); ) {
            String line = iterator.next();
            if (line.equals(BLOCK_START)) skip = true;
            boolean end = line.equals(BLOCK_END);
            if (skip) iterator.remove();
            if (end) skip = false;
        }
    }

    /**
     * Adds the bin directory to the user's Path in the registry, keeping its other entries
     * unexpanded (%VARIABLES%), as install.ps1 does; the change is announced to running programs
     * (new terminals see it).
     */
    private static void addToWindowsPath(Path bin, PrintStream out) throws IOException {
        String script = String.join("\n",
                "$ErrorActionPreference = 'Stop'",
                "$bin = $env:TSCRIPT_BIN",
                "$key = [Microsoft.Win32.Registry]::CurrentUser.OpenSubKey('Environment', $true)",
                "try {",
                "  $old = [string]$key.GetValue('Path', '', [Microsoft.Win32.RegistryValueOptions]::DoNotExpandEnvironmentNames)",
                "  $entries = @($old -split ';' | Where-Object { $_ -ne '' })",
                "  foreach ($entry in $entries) {",
                "    if ([Environment]::ExpandEnvironmentVariables($entry).TrimEnd('\\') -ieq $bin.TrimEnd('\\')) { Write-Output 'present'; exit 0 }",
                "  }",
                "  $key.SetValue('Path', ((@($bin) + $entries) -join ';'), [Microsoft.Win32.RegistryValueKind]::ExpandString)",
                "} finally { $key.Close() }",
                // removing a variable that does not exist announces the change of the environment (WM_SETTINGCHANGE)
                "[Environment]::SetEnvironmentVariable('TSCRIPT_PATH_CHANGED', $null, 'User')",
                "Write-Output 'added'");
        // encoded (UTF-16LE, base64): no quoting of the command line can break the script
        String encoded = java.util.Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-EncodedCommand", encoded).redirectErrorStream(true);
        builder.environment().put("TSCRIPT_BIN", bin.toString());
        String output;
        int exitCode;
        try {
            Process process = builder.start();
            output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            if (!process.waitFor(60, TimeUnit.SECONDS)) {
                process.destroy();
                throw new IOException("powershell does not answer");
            }
            exitCode = process.exitValue();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
        if (exitCode != 0) throw new IOException("can not change the Path: " + output);
        if (Arrays.asList(output.split("\\R")).contains("present")) {
            out.println(bin + " is on your Path already: open a new terminal to use 'tscript'.");
        }
        else {
            out.println("added " + bin + " to your Path: open a new terminal to use 'tscript'.");
        }
    }
}
