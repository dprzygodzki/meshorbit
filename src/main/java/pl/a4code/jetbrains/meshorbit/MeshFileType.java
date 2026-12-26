package pl.a4code.jetbrains.meshorbit;

import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.util.IconLoader;
import org.jetbrains.annotations.NotNull;

import javax.swing.Icon;

public final class MeshFileType implements FileType {
    public static final MeshFileType THREE_MF = new MeshFileType("3MF", "3mf", true);
    public static final MeshFileType GLB = new MeshFileType("GLB", "glb", true);
    public static final MeshFileType GLTF = new MeshFileType("glTF", "gltf", false);
    public static final MeshFileType STL = new MeshFileType("STL", "stl", true);
    public static final MeshFileType OBJ = new MeshFileType("OBJ", "obj", false);
    public static final MeshFileType PLY = new MeshFileType("PLY", "ply", true);
    public static final MeshFileType TGA = new MeshFileType("TGA", "tga", true);
    public static final MeshFileType BLEND = new MeshFileType("BLEND", "blend", true);

    private final String format;
    private final String extension;
    private final boolean binary;

    private MeshFileType(String format, String extension, boolean binary) {
        this.format = format;
        this.extension = extension;
        this.binary = binary;
    }

    @Override
    public @NotNull String getName() {
        return "MeshOrbit " + format;
    }

    @Override
    public @NotNull String getDescription() {
        if (this == TGA) return "TGA image";
        if (this == BLEND) return "Blender scene";
        return format + " 3D model";
    }

    @Override
    public @NotNull String getDefaultExtension() {
        return extension;
    }

    @Override
    public Icon getIcon() {
        return IconLoader.getIcon("/icons/" + extension + ".svg", MeshFileType.class);
    }

    @Override
    public boolean isBinary() {
        return binary;
    }
}
