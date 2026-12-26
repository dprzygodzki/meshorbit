package pl.a4code.jetbrains.meshorbit;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

enum ExternalApp {
    BLENDER("Blender", "MESHORBIT_BLENDER_PATH",
            Set.of("blend"), List.of("blender"),
            List.of("blender.desktop", "org.blender.Blender.desktop"), Set.of("org.blender.Blender")),
    SOLID_CRAFT("SolidCraft", "MESHORBIT_SOLIDCRAFT_PATH",
            Set.of("3mf", "stl", "obj", "ply", "glb", "gltf"), List.of("solidcraft"),
            List.of("io.tangencylabs.solidcraft.desktop", "ai.storyteller.solidcraft.desktop", "solidcraft.desktop"),
            Set.of("io.tangencylabs.solidcraft", "ai.storyteller.solidcraft")),
    BAMBU_STUDIO("Bambu Studio", "MESHORBIT_BAMBU_STUDIO_PATH",
            Set.of("3mf", "stl", "obj"), List.of("bambu-studio", "BambuStudio"),
            List.of("BambuStudio.desktop", "bambu-studio.desktop", "com.bambulab.BambuStudio.desktop"),
            Set.of("com.bambulab.BambuStudio"));

    final String label;
    final String override;
    final List<String> commands;
    final List<String> desktopFiles;
    final Set<String> flatpakIds;
    private final Set<String> extensions;

    ExternalApp(String label, String override, Set<String> extensions, List<String> commands,
                List<String> desktopFiles, Set<String> flatpakIds) {
        this.label = label;
        this.override = override;
        this.extensions = extensions;
        this.commands = commands;
        this.desktopFiles = desktopFiles;
        this.flatpakIds = flatpakIds;
    }

    String label() {
        return label;
    }

    boolean accepts(Path source) {
        if (source.getFileName() == null) return false;
        String filename = source.getFileName().toString();
        int dot = filename.lastIndexOf('.');
        return dot >= 0 && extensions.contains(filename.substring(dot + 1).toLowerCase(Locale.ROOT));
    }
}
