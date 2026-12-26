package pl.a4code.jetbrains.meshorbit;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

final class PreviewResources {
    static final String ORIGIN = "https://mesh-preview.invalid";
    private static final String INDEX = "/viewer/index.html";
    private static final String MODELS = "/model/";
    private static final Map<String, String> VIEWER = Map.of(
            INDEX, "text/html",
            "/viewer/viewer.js", "text/javascript",
            "/viewer/viewer.css", "text/css");

    private final Path directory;
    private final PreviewLaunchers launchers;

    PreviewResources(Path model) {
        this(model, null);
    }

    PreviewResources(Path model, PreviewLaunchers launchers) {
        directory = model.toAbsolutePath().getParent();
        this.launchers = launchers;
    }

    static String pageUrl(String name, boolean lightTheme) {
        return pageUrl(name, lightTheme, null);
    }

    static String pageUrl(String name, boolean lightTheme, String sourceName) {
        String url = ORIGIN + INDEX + "?model=" + encodeName(name) + "&theme=" + (lightTheme ? "light" : "dark");
        return sourceName == null ? url : url + "&source=" + encodeName(sourceName);
    }

    private static String encodeName(String name) {
        try {
            // Encode as a path segment first, then protect query delimiters and the form-encoded plus.
            return new URI(null, null, "/" + name, null).toASCIIString().substring(1)
                    .replace("&", "%26").replace("=", "%3D").replace("+", "%2B");
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    Resource open(String url) throws IOException {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        if (!"https".equals(uri.getScheme()) || !"mesh-preview.invalid".equals(uri.getRawAuthority())) {
            return null;
        }

        String path = uri.getRawPath();
        String type = VIEWER.get(path);
        if (type != null) {
            InputStream stream = PreviewResources.class.getResourceAsStream(path);
            if (stream != null && launchers != null && INDEX.equals(path)) {
                try (stream) {
                    String page = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    byte[] content = launchers.insertInto(page).getBytes(StandardCharsets.UTF_8);
                    return new Resource(type, new ByteArrayInputStream(content));
                }
            }
            return stream == null ? null : new Resource(type, stream);
        }

        if (launchers != null) {
            Resource icon = launchers.openIcon(path);
            if (icon != null) return icon;
        }
        Path file = resolveModel(uri);
        if (file == null) {
            return null;
        }
        return new Resource(modelMimeType(file), Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS));
    }

    private Path resolveModel(URI uri) throws IOException {
        String rawPath = uri.getRawPath();
        if (!rawPath.startsWith(MODELS)) {
            return null;
        }

        String rawRelative = rawPath.substring(MODELS.length()).toLowerCase(Locale.ROOT);
        if (rawRelative.contains("%2f") || rawRelative.contains("%5c")) {
            return null;
        }
        String relative = uri.getPath().substring(MODELS.length());
        if (relative.contains("\\")) {
            return null;
        }
        for (String segment : relative.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                return null;
            }
        }

        try {
            Path root = directory.toRealPath();
            Path dependency = Path.of(relative);
            if (dependency.isAbsolute() || dependency.getRoot() != null) {
                return null;
            }
            Path file = root.resolve(dependency).toRealPath();
            return file.startsWith(root) && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ? file : null;
        } catch (InvalidPathException ignored) {
            return null;
        }
    }

    private static String modelMimeType(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".gif")) return "image/gif";
        return "application/octet-stream";
    }

    record Resource(String mimeType, InputStream stream) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            stream.close();
        }
    }
}
