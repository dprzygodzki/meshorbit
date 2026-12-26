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
    private final Future<?> conversion;
    private volatile boolean disposed;

    BlenderEditorPanel(Disposable parent, VirtualFile file) {
        super(new BorderLayout());
        add(status, BorderLayout.CENTER);
        Path source = file.toNioPath();
        String title = file.getName();
        Disposer.register(parent, this);
        conversion = ApplicationManager.getApplication().executeOnPooledThread(() -> convert(source, title));
    }

    private void convert(Path source, String title) {
        try {
            BlenderPreview preview = BlenderPreview.export(source);
            if (!Disposer.tryRegister(this, () -> closePreview(preview))) {
                closePreview(preview);
                return;
            }
            update(() -> showPreview(preview, title));
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
        } catch (IOException failure) {
            update(() -> status.setText(failure.getMessage()));
        } catch (RuntimeException failure) {
            LOG.warn("Cannot prepare the MeshOrbit Blender preview", failure);
            update(() -> status.setText("Could not prepare this Blender preview."));
        }
    }

    private void showPreview(BlenderPreview preview, String title) {
        try {
            var browser = MeshBrowser.createIfSupported(this, preview.path(), title);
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
        status.setText("Could not display this Blender preview.");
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
