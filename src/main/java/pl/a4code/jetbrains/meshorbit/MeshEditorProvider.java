package pl.a4code.jetbrains.meshorbit;

import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorPolicy;
import com.intellij.openapi.fileEditor.FileEditorProvider;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Set;

public final class MeshEditorProvider implements FileEditorProvider, DumbAware {
    private static final Set<String> EXTENSIONS = Set.of("3mf", "glb", "gltf", "stl", "obj", "ply", "tga", "blend");

    @Override
    public boolean accept(@NotNull Project project, @NotNull VirtualFile file) {
        String extension = file.getExtension();
        return file.isInLocalFileSystem() && !file.isDirectory() && extension != null
                && EXTENSIONS.contains(extension.toLowerCase(Locale.ROOT));
    }

    @Override
    public @NotNull FileEditor createEditor(@NotNull Project project, @NotNull VirtualFile file) {
        return new MeshEditor(file);
    }

    @Override
    public @NotNull String getEditorTypeId() {
        return "meshorbit-3d-preview";
    }

    @Override
    public @NotNull FileEditorPolicy getPolicy() {
        return FileEditorPolicy.PLACE_BEFORE_DEFAULT_EDITOR;
    }
}
