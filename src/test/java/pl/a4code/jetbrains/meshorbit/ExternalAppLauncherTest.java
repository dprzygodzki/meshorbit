package pl.a4code.jetbrains.meshorbit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledOnOs(OS.LINUX)
class ExternalAppLauncherTest {
    @TempDir
    Path root;

    private Map<String, String> environment;
    private Path data;
    private Path bin;

    @BeforeEach
    void configureSearchRoots() throws IOException {
        data = Files.createDirectories(root.resolve("share"));
        bin = Files.createDirectories(root.resolve("bin"));
        environment = new HashMap<>(Map.of(
                "PATH", bin.toString(), "XDG_DATA_HOME", data.toString(), "XDG_DATA_DIRS", root.resolve("system").toString()));
    }

    @Test
    void offersOnlyInstalledApplicationsThatAcceptTheExistingFile() throws Exception {
        executable(bin.resolve("blender"));
        executable(bin.resolve("solidcraft"));
        executable(bin.resolve("bambu-studio"));

        assertEquals(List.of(ExternalApp.BLENDER), apps(file("name.BLEND")));
        assertEquals(List.of(ExternalApp.SOLID_CRAFT, ExternalApp.BAMBU_STUDIO), apps(file("name.3mf")));
        assertEquals(List.of(ExternalApp.SOLID_CRAFT, ExternalApp.BAMBU_STUDIO), apps(file("name.OBJ")));
        assertEquals(List.of(ExternalApp.SOLID_CRAFT, ExternalApp.BAMBU_STUDIO), apps(file("name.stl")));
        assertEquals(List.of(ExternalApp.SOLID_CRAFT), apps(file("name.ply")));
        assertEquals(List.of(ExternalApp.SOLID_CRAFT), apps(file("name.gltf")));
        assertEquals(List.of(ExternalApp.SOLID_CRAFT), apps(file("name.glb")));
        assertTrue(apps(file("name.tga")).isEmpty());
        assertTrue(apps(root.resolve("missing.3mf")).isEmpty());
        assertTrue(apps(Files.createDirectory(root.resolve("folder.stl"))).isEmpty());
    }

    @Test
    void respectsKnownDesktopEntryArgumentsIconAndPathWithoutShellExpansion() throws Exception {
        Path executable = executable(bin.resolve("Bambu Studio.AppImage"));
        Path workingDirectory = Files.createDirectory(root.resolve("Bambu working directory"));
        Path icon = file("Bambu icon.png");
        Path source = file("part $(touch injected) ; ' %U #.StL");
        desktop("BambuStudio.desktop", """
                Exec="%s" --test %%%%literal %%F
                Path=%s
                Icon=%s
                [Desktop Action Other]
                Exec=/nonexistent %%F
                """.formatted(executable, workingDirectory, icon));

        var app = launcher().find(source).getFirst();
        assertEquals(ExternalApp.BAMBU_STUDIO, app.app());
        assertEquals(icon, app.iconPath());
        assertEquals(List.of(executable.toString(), "--test", "%literal", source.toString()), app.command(source));

        app.open(source);
        Path capture = workingDirectory.resolve("args");
        for (int attempt = 0; attempt < 100 && !Files.exists(capture); attempt++) Thread.sleep(10);
        assertEquals(List.of("--test", "%literal", source.toString()), Files.readAllLines(capture));
        assertFalse(Files.exists(workingDirectory.resolve("injected")));
        assertThrows(IOException.class, () -> app.open(Path.of(source.getFileName().toString())));
        assertThrows(IOException.class, () -> app.open(file("other.stl")));
        Files.delete(source);
        assertThrows(IOException.class, () -> app.open(source));
    }

    @Test
    void ignoresStaleDesktopEntriesAndRespectsOverridePrecedence() throws Exception {
        Path source = file("scene.blend");
        desktop("blender.desktop", "Exec=/missing/blender %f\n");
        assertTrue(apps(source).isEmpty());

        Path fallback = executable(bin.resolve("blender"));
        assertEquals(List.of(fallback.toString(), "--disable-autoexec", source.toString()),
                launcher().find(source).getFirst().command(source));

        Path override = executable(root.resolve("Blender installed here"));
        environment.put("MESHORBIT_BLENDER_PATH", override.toString());
        var app = launcher().find(source).getFirst();
        assertEquals(List.of(override.toString(), "--disable-autoexec", source.toString()), app.command(source));
        Files.delete(override);
        assertTrue(apps(source).isEmpty());
        assertThrows(IOException.class, () -> app.open(source));
    }

    @Test
    void onlyOffersFlatpakWhenDeployedAndForwardsTheOriginal() throws Exception {
        Path source = file("my model.glb");
        Path flatpak = executable(bin.resolve("flatpak"));
        desktop("io.tangencylabs.solidcraft.desktop",
                "Exec=" + flatpak + " run --file-forwarding io.tangencylabs.solidcraft @@u %U @@\n"
                        + "X-Flatpak=io.tangencylabs.solidcraft\n");
        assertTrue(apps(source).isEmpty());

        Files.createDirectories(root.resolve(".local/share/flatpak/app/io.tangencylabs.solidcraft/current/active"));
        assertEquals(List.of(flatpak.toString(), "run", "--file-forwarding", "io.tangencylabs.solidcraft",
                        "@@u", source.toUri().toASCIIString(), "@@"), launcher().find(source).getFirst().command(source));
    }

    private List<ExternalApp> apps(Path source) {
        return launcher().find(source).stream().map(ExternalAppLauncher.InstalledApp::app).toList();
    }

    private ExternalAppLauncher launcher() {
        return new ExternalAppLauncher(environment, root, "Linux");
    }

    private Path file(String name) throws IOException {
        return Files.createFile(root.resolve(name));
    }

    private Path executable(Path path) throws IOException {
        Files.writeString(path, "#!/bin/sh\nprintf '%s\\n' \"$@\" > args.tmp && mv args.tmp args\n");
        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"));
        return path;
    }

    private void desktop(String id, String fields) throws IOException {
        Path directory = Files.createDirectories(data.resolve("applications"));
        Files.writeString(directory.resolve(id), "[Desktop Entry]\nType=Application\n" + fields);
    }
}
