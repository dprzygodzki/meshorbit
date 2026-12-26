package pl.a4code.jetbrains.meshorbit;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorState;
import com.intellij.openapi.util.UserDataHolderBase;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.components.JBLabel;
import org.jetbrains.annotations.NotNull;

import javax.swing.JComponent;
import javax.swing.SwingConstants;
import java.beans.PropertyChangeListener;

final class MeshEditor extends UserDataHolderBase implements FileEditor {
    private static final Logger LOG = Logger.getInstance(MeshEditor.class);
    private final VirtualFile file;
    private final JComponent preview;
    private final JComponent component;

    MeshEditor(VirtualFile file) {
        this.file = file;
        preview = createComponent();
        component = OpenInToolbar.wrap(this, file, preview);
    }

    private JComponent createComponent() {
        try {
            if (MeshFileType.BLEND.getDefaultExtension().equalsIgnoreCase(file.getExtension())) {
                if (MeshBrowser.isSupported()) {
                    return new BlenderEditorPanel(this, file);
                }
            } else {
                JComponent preview = MeshBrowser.createIfSupported(this, file);
                if (preview != null) {
                    return preview;
                }
            }
        } catch (RuntimeException | LinkageError error) {
            LOG.warn("Cannot initialize the MeshOrbit preview", error);
        }
        return new JBLabel("MeshOrbit requires an IDE runtime with JCEF support.", SwingConstants.CENTER);
    }

    @Override
    public @NotNull JComponent getComponent() {
        return component;
    }

    @Override
    public JComponent getPreferredFocusedComponent() {
        return preview;
    }

    @Override
    public @NotNull String getName() {
        return MeshFileType.TGA.getDefaultExtension().equalsIgnoreCase(file.getExtension())
                ? "Image Preview" : "3D Preview";
    }

    @Override
    public @NotNull VirtualFile getFile() {
        return file;
    }

    @Override
    public void setState(@NotNull FileEditorState state) {
    }

    @Override
    public boolean isModified() {
        return false;
    }

    @Override
    public boolean isValid() {
        return file.isValid();
    }

    @Override
    public void addPropertyChangeListener(@NotNull PropertyChangeListener listener) {
    }

    @Override
    public void removePropertyChangeListener(@NotNull PropertyChangeListener listener) {
    }

    @Override
    public void dispose() {
    }
}
