package pl.a4code.jetbrains.meshorbit;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.components.JBLabel;

import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Future;

final class BlenderEditorPanel extends JPanel implements Disposable {
    private static final Logger LOG = Logger.getInstance(BlenderEditorPanel.class);
    private final JBLabel status = new JBLabel("Preparing Blender preview…", SwingConstants.CENTER);
    private final VirtualFile file;
    private final Future<?> conversion;
    private volatile boolean disposed;

    BlenderEditorPanel(Disposable parent, VirtualFile file) {
        super(new BorderLayout());
        this.file = file;
        add(status, BorderLayout.CENTER);
        Path source = file.toNioPath();
        Disposer.register(parent, this);
        conversion = ApplicationManager.getApplication().executeOnPooledThread(() -> convert(source));
    }

    private void convert(Path source) {
        try {
            BlenderPreview preview = BlenderPreview.export(source);
            if (!Disposer.tryRegister(this, () -> closePreview(preview))) {
                closePreview(preview);
                return;
            }
            update(() -> showPreview(preview, source));
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
        } catch (IOException failure) {
            update(() -> showFallback(failure.getMessage()));
        } catch (RuntimeException failure) {
            LOG.warn("Cannot prepare the MeshOrbit Blender preview", failure);
            update(() -> showFallback("Could not prepare this Blender preview."));
        }
    }

    private void showPreview(BlenderPreview preview, Path source) {
        try {
            var browser = MeshBrowser.createIfSupported(this, preview.path(), source);
            if (browser != null) {
                remove(status);
                add(browser, BorderLayout.CENTER);
                revalidate();
                repaint();
                return;
            }
        } catch (RuntimeException | LinkageError failure) {
            LOG.warn("Cannot display the MeshOrbit Blender preview", failure);
        }
        closePreview(preview);
        showFallback("Could not display this Blender preview.");
    }

    private void showFallback(String message) {
        remove(status);
        status.setText(message);
        add(OpenInToolbar.wrap(this, file, status), BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    private void update(Runnable action) {
        ApplicationManager.getApplication().invokeLater(() -> {
            if (!disposed) action.run();
        }, ModalityState.any());
    }

    private static void closePreview(BlenderPreview preview) {
        try {
            preview.close();
        } catch (IOException failure) {
            LOG.warn("Cannot remove the temporary Blender preview", failure);
        }
    }

    @Override
    public void dispose() {
        disposed = true;
        conversion.cancel(true);
    }
}
