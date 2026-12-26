package pl.a4code.jetbrains.meshorbit;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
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

    PreviewResources(Path model) {
        directory = model.toAbsolutePath().getParent();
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
            return stream == null ? null : new Resource(type, stream);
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
