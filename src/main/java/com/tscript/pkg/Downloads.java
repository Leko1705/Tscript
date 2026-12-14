package com.tscript.pkg;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Downloads over https (or reads {@code file:} addresses, e.g. a registry on this machine) and
 * unpacks zip archives. Plain http is refused: packages are code.
 * <p>
 * The proxy is the one of the JVM ({@code -Dhttps.proxyHost}), else the one of the variable
 * {@code https_proxy} ({@code HTTPS_PROXY}).
 */
final class Downloads {

    /** The resource does not exist (404 or no such file). */
    static final class NotFoundException extends IOException {
        NotFoundException(String message) {
            super(message);
        }
    }

    private static HttpClient client;

    private Downloads() {
    }

    private static synchronized HttpClient client() {
        if (client == null) {
            client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(30))
                    .proxy(proxy())
                    .build();
        }
        return client;
    }

    private static ProxySelector proxy() {
        if (System.getProperty("https.proxyHost") != null) return ProxySelector.getDefault();
        String variable = System.getenv("https_proxy");
        if (variable == null) variable = System.getenv("HTTPS_PROXY");
        if (variable != null && !variable.isBlank()) {
            try {
                URI uri = URI.create(variable.contains("://") ? variable.strip() : "http://" + variable.strip());
                if (uri.getHost() != null) {
                    return ProxySelector.of(new InetSocketAddress(uri.getHost(), uri.getPort() > 0 ? uri.getPort() : 80));
                }
            }
            catch (IllegalArgumentException ignored) {
                // no proxy
            }
        }
        return ProxySelector.getDefault();
    }

    /**
     * Downloads a file into the given file.
     * @throws NotFoundException if there is none
     * @throws IOException if it can not be downloaded
     */
    static void download(String url, Path target) throws IOException {
        URI uri = uri(url);
        if ("file".equals(uri.getScheme())) {
            Path source = Path.of(uri);
            if (!Files.isRegularFile(source)) throw new NotFoundException(url + " does not exist");
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(5))
                .header("User-Agent", "tscript-install").GET().build();
        HttpResponse<Path> response;
        try {
            response = client().send(request, HttpResponse.BodyHandlers.ofFile(target));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while downloading " + url, e);
        }
        catch (IOException e) {
            throw new IOException("can not download " + url + ": " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()), e);
        }
        int status = response.statusCode();
        if (status == 404 || status == 410) throw new NotFoundException(url + " does not exist (" + status + ")");
        if (status / 100 != 2) throw new IOException("can not download " + url + ": HTTP " + status);
    }

    /** Downloads a text file (UTF-8). */
    static String text(String url, Path workDirectory) throws IOException {
        Path file = Files.createTempFile(workDirectory, "download", ".txt");
        try {
            download(url, file);
            return Files.readString(file);
        }
        finally {
            Files.deleteIfExists(file);
        }
    }

    private static URI uri(String url) throws IOException {
        URI uri;
        try {
            uri = URI.create(url);
        }
        catch (IllegalArgumentException e) {
            throw new IOException("'" + url + "' is no valid address");
        }
        String scheme = uri.getScheme();
        if ("https".equals(scheme) || "file".equals(scheme)) return uri;
        throw new IOException("'" + url + "': only https:// (and file:) addresses are allowed");
    }

    static String sha256(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            int read;
            while ((read = in.read(buffer)) > 0) digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * Unpacks a zip archive; entries that would leave the target directory are refused.
     * @return the directory of the project in it: the target, or its only directory (as in the
     *         archives of GitHub, {@code geometry-1.0/...})
     */
    static Path unzip(Path archive, Path target) throws IOException {
        Files.createDirectories(target);
        Path base = target.toAbsolutePath().normalize();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry entry;
            boolean any = false;
            while ((entry = zip.getNextEntry()) != null) {
                any = true;
                String name = entry.getName().replace('\\', '/');
                Path file = base.resolve(name).normalize();
                if (!file.startsWith(base) || name.startsWith("/")) throw new IOException("the archive " + archive.getFileName() + " has an invalid entry: " + entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(file);
                }
                else {
                    Files.createDirectories(file.getParent());
                    Files.copy(zip, file, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            if (!any) throw new IOException(archive.getFileName() + " is no zip archive (or an empty one)");
        }
        catch (java.util.zip.ZipException e) {
            throw new IOException(archive.getFileName() + " is no valid zip archive: " + e.getMessage(), e);
        }
        return projectDirectory(base);
    }

    /** The directory itself if it has a tscript.toml, else its only sub directory if that has one. */
    static Path projectDirectory(Path directory) throws IOException {
        if (Files.isRegularFile(directory.resolve(com.tscript.projectfile.ProjectFile.FILE_NAME))) return directory;
        try (var children = Files.list(directory)) {
            var list = children.filter(p -> !p.getFileName().toString().equals("__MACOSX")).toList();
            if (list.size() == 1 && Files.isDirectory(list.get(0))
                    && Files.isRegularFile(list.get(0).resolve(com.tscript.projectfile.ProjectFile.FILE_NAME))) {
                return list.get(0);
            }
        }
        throw new FileNotFoundException("no " + com.tscript.projectfile.ProjectFile.FILE_NAME + " in the package (at its top or in its only folder)");
    }
}
