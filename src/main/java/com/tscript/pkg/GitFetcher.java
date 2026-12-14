package com.tscript.pkg;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gets a git repository at a tag, a commit, a branch or its default branch, with the {@code git}
 * command (so that every host works, with the credentials of the user). Without {@code git}, a
 * repository of github.com is downloaded as a zip archive instead.
 */
final class GitFetcher {

    /** @param commit the commit that was checked out, or null if it is not known (a download without git) */
    record Checkout(Path directory, String commit) {
    }

    private static final Pattern GITHUB = Pattern.compile("https://github\\.com/([^/]+)/([^/]+?)(\\.git)?/?");

    private GitFetcher() {
    }

    /**
     * @param rev the commit to check out, or null for the tag, the branch or the default branch
     */
    static Checkout fetch(Source.Git source, String rev, Path target) throws IOException {
        if (rev == null) rev = source.rev();
        if (!gitAvailable()) return download(source, rev, target);
        if (rev != null) {
            git(null, "clone", "--quiet", "--no-checkout", source.url(), target.toString());
            git(target, "-c", "advice.detachedHead=false", "checkout", "--quiet", rev);
        }
        else {
            String ref = source.tag() != null ? source.tag() : source.branch();
            List<String> args = new ArrayList<>(List.of("-c", "advice.detachedHead=false", "clone", "--quiet", "--depth", "1"));
            if (ref != null) {
                args.add("--branch");
                args.add(ref);
            }
            args.add(source.url());
            args.add(target.toString());
            git(null, args.toArray(String[]::new));
        }
        String commit = git(target, "rev-parse", "HEAD").strip();
        return new Checkout(Downloads.projectDirectory(target), commit);
    }

    private static Checkout download(Source.Git source, String rev, Path target) throws IOException {
        Matcher m = GITHUB.matcher(source.url());
        if (!m.matches()) {
            throw new IOException("git is not installed: install it to get " + source.describe()
                    + " (without git only repositories of github.com can be downloaded)");
        }
        String ref = rev != null ? rev : source.tag() != null ? "refs/tags/" + source.tag()
                : source.branch() != null ? "refs/heads/" + source.branch() : "HEAD";
        String url = "https://codeload.github.com/" + m.group(1) + "/" + m.group(2) + "/zip/" + ref;
        Path archive = Files.createTempFile(target.getParent(), "git", ".zip");
        try {
            Downloads.download(url, archive);
            return new Checkout(Downloads.unzip(archive, target), rev);
        }
        finally {
            Files.deleteIfExists(archive);
        }
    }

    private static Boolean available;

    static synchronized boolean gitAvailable() {
        if (available == null) {
            try {
                Process process = new ProcessBuilder("git", "--version").redirectErrorStream(true).start();
                process.getInputStream().readAllBytes();
                available = process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0;
            }
            catch (IOException e) {
                available = false;
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                available = false;
            }
        }
        return available;
    }

    /** Runs git and returns its output. */
    private static String git(Path directory, String... args) throws IOException {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(args));
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        if (directory != null) builder.directory(directory.toFile());
        builder.environment().put("GIT_TERMINAL_PROMPT", "0"); // no password prompts: fail instead
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        try {
            if (!process.waitFor(10, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                throw new IOException("git " + String.join(" ", args) + " did not finish");
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("interrupted", e);
        }
        if (process.exitValue() != 0) {
            throw new IOException("git " + args[args.length > 2 && args[0].equals("-c") ? 2 : 0] + " failed: " + output.strip());
        }
        return output;
    }
}
