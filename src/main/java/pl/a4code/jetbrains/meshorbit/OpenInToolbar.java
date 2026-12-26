package pl.a4code.jetbrains.meshorbit;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.IconLoader;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.JBColor;
import com.intellij.util.IconUtil;
import com.intellij.util.ui.JBUI;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Future;

final class OpenInToolbar extends JPanel implements Disposable {
    private static final Logger LOG = Logger.getInstance(OpenInToolbar.class);
    private final VirtualFile file;
    private final Future<?> discovery;
    private volatile boolean disposed;

    static JComponent wrap(Disposable parent, VirtualFile file, JComponent preview) {
        JPanel editor = new JPanel(new BorderLayout());
        editor.add(preview, BorderLayout.CENTER);
        editor.add(new OpenInToolbar(parent, file), BorderLayout.NORTH);
        return editor;
    }

    private OpenInToolbar(Disposable parent, VirtualFile file) {
        super(new FlowLayout(FlowLayout.TRAILING, JBUI.scale(6), JBUI.scale(3)));
        this.file = file;
        setVisible(false);
        setBackground(new JBColor(new Color(0xf7f8fa), new Color(0x181e27)));
        setBorder(JBUI.Borders.customLine(JBColor.border(), 0, 0, 1, 0));
        Disposer.register(parent, this);
        discovery = ApplicationManager.getApplication().executeOnPooledThread(this::detectApplications);
    }

    private void detectApplications() {
        try {
            List<ExternalAppLauncher.InstalledApp> apps = ExternalAppLauncher.findFor(file.toNioPath());
            if (!apps.isEmpty()) update(() -> showApps(apps));
        } catch (RuntimeException failure) {
            LOG.warn("Cannot find applications for the MeshOrbit preview", failure);
        }
    }

    private void showApps(List<ExternalAppLauncher.InstalledApp> apps) {
        for (var app : apps) {
            String label = MeshOrbitBundle.message("open.in.app", app.app().label());
            JButton button = new JButton(appIcon(app));
            button.setPreferredSize(JBUI.size(38, 38));
            button.setToolTipText(label);
            button.getAccessibleContext().setAccessibleName(label);
            button.addActionListener(event -> open(app));
            add(button);
        }
        setVisible(true);
        revalidate();
        repaint();
    }

    private Icon appIcon(ExternalAppLauncher.InstalledApp app) {
        Path iconPath = app.iconPath();
        if (iconPath != null) {
            try {
                Icon icon = IconLoader.findIcon(iconPath.toUri().toURL());
                if (icon != null) {
                    int edge = Math.max(icon.getIconHeight(), icon.getIconWidth());
                    if (edge > 0) return IconUtil.scale(icon, this, (float) JBUI.scale(24) / edge);
                }
            } catch (MalformedURLException | RuntimeException failure) {
                LOG.debug("Cannot load an installed application's icon", failure);
            }
        }
        String iconName = switch (app.app()) {
            case BLENDER -> "blender";
            case SOLID_CRAFT -> "solidcraft";
            case BAMBU_STUDIO -> "bambu-studio";
        };
        return IconLoader.getIcon("/icons/open-in-" + iconName + ".svg", OpenInToolbar.class);
    }

    private void open(ExternalAppLauncher.InstalledApp app) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                app.open(file.toNioPath());
            } catch (IOException | RuntimeException failure) {
                LOG.warn("Cannot open a MeshOrbit file in " + app.app().label(), failure);
                update(() -> Messages.showErrorDialog(this,
                        MeshOrbitBundle.message("open.error.message", app.app().label()),
                        MeshOrbitBundle.message("open.error.title")));
            }
        });
    }

    private void update(Runnable action) {
        ApplicationManager.getApplication().invokeLater(() -> {
            if (!disposed) action.run();
        }, ModalityState.defaultModalityState());
    }

    @Override
    public void dispose() {
        disposed = true;
        discovery.cancel(true);
    }
}
