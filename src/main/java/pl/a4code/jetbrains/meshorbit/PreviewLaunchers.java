package pl.a4code.jetbrains.meshorbit;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.ui.Messages;

import javax.swing.JComponent;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

final class PreviewLaunchers {
    private static final Logger LOG = Logger.getInstance(PreviewLaunchers.class);
    private static final String PLACEHOLDER = "<!-- OPEN_IN_ACTIONS -->";
    private static final String OPEN = "/open-in/";
    private static final String ICON = "/viewer/open-in/";
    private static final int MAX_ICON_BYTES = 256 * 1024;

    private final Path original;
    private final boolean lightTheme;
    private volatile List<ExternalAppLauncher.InstalledApp> apps = List.of();

    PreviewLaunchers(Path original, boolean lightTheme) {
        this.original = original.toAbsolutePath().normalize();
        this.lightTheme = lightTheme;
    }

    String insertInto(String html) {
        List<ExternalAppLauncher.InstalledApp> matched;
        try {
            matched = ExternalAppLauncher.findFor(original);
        } catch (RuntimeException failure) {
            LOG.warn("Cannot find applications for the MeshOrbit preview", failure);
            matched = List.of();
        }
        apps = matched;
        if (matched.isEmpty()) return html.replace(PLACEHOLDER, "");

        StringBuilder actions = new StringBuilder("<div class=\"open-in-actions\">");
        for (var app : matched) {
            String id = id(app.app());
            String label = escape(MeshOrbitBundle.message("open.in.app", app.app().label()));
            actions.append("""
                    <a class="open-in-action" href="%s" title="%s" aria-label="%s"><img alt="" src="%s"></a>
                    """.formatted(OPEN + id, label, label, ICON + id));
        }
        return html.replace(PLACEHOLDER, actions.append("</div>").toString());
    }

    PreviewResources.Resource openIcon(String rawPath) {
        for (var app : apps) {
            String id = id(app.app());
            if (!(ICON + id).equals(rawPath)) continue;
            PreviewResources.Resource installed = installedIcon(app.iconPath());
            if (installed != null) return installed;

            String asset = "/icons/open-in-" + id + (lightTheme ? "" : "_dark") + ".svg";
            InputStream stream = PreviewLaunchers.class.getResourceAsStream(asset);
            return stream == null ? null : new PreviewResources.Resource("image/svg+xml", stream);
        }
        return null;
    }

    void open(String absoluteUrl, JComponent parent) {
        for (var app : apps) {
            if (!(PreviewResources.ORIGIN + OPEN + id(app.app())).equals(absoluteUrl)) continue;
            var application = ApplicationManager.getApplication();
            application.executeOnPooledThread(() -> {
                try {
                    app.open(original);
                } catch (IOException | RuntimeException failure) {
                    LOG.warn("Cannot open a MeshOrbit file in " + app.app().label(), failure);
                    application.invokeLater(() -> {
                        if (parent.isShowing()) {
                            Messages.showErrorDialog(parent,
                                    MeshOrbitBundle.message("open.error.message", app.app().label()),
                                    MeshOrbitBundle.message("open.error.title"));
                        }
                    }, ModalityState.defaultModalityState());
                }
            });
            return;
        }
    }

    private static PreviewResources.Resource installedIcon(Path path) {
        if (path == null || !path.isAbsolute()) return null;
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        String type;
        if (name.endsWith(".png")) type = "image/png";
        else if (name.endsWith(".svg")) type = "image/svg+xml";
        else return null;

        try {
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_ICON_BYTES) return null;
            try (InputStream stream = Files.newInputStream(path)) {
                byte[] bytes = stream.readNBytes(MAX_ICON_BYTES + 1);
                return bytes.length > 0 && bytes.length <= MAX_ICON_BYTES
                        ? new PreviewResources.Resource(type, new ByteArrayInputStream(bytes)) : null;
            }
        } catch (IOException failure) {
            LOG.debug("Cannot read an installed application's icon", failure);
            return null;
        }
    }

    private static String id(ExternalApp app) {
        return switch (app) {
            case BLENDER -> "blender";
            case SOLID_CRAFT -> "solidcraft";
            case BAMBU_STUDIO -> "bambu-studio";
        };
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
