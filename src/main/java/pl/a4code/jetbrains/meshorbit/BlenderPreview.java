package pl.a4code.jetbrains.meshorbit;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.FileVisitResult;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

final class BlenderPreview implements AutoCloseable {
    private static final String BLENDER_PATH = "MESHORBIT_BLENDER_PATH";
    private static final long TIMEOUT_SECONDS = 120;
    private static final int PYTHON_ERROR_EXIT = 17;
    private static final int UNSUPPORTED_VERSION_EXIT = 18;
    private static final String EXPORT_SCRIPT = """
            import json
            import struct
            import sys

            import bpy

            if bpy.app.version < (4, 2, 0):
                sys.exit(18)

            source, output = sys.argv[sys.argv.index("--") + 1:]
            if bpy.ops.wm.open_mainfile(filepath=source, use_scripts=False) != {"FINISHED"}:
                raise RuntimeError("Unable to open the Blender scene.")
            result = bpy.ops.export_scene.gltf(
                filepath=output,
                export_format="GLB",
                use_active_scene=True,
                use_visible=True,
                export_apply=True,
                export_animations=False,
            )
            if result != {"FINISHED"}:
                raise RuntimeError("Unable to export the Blender scene.")

            with open(output, "rb") as glb:
                magic, version, _, length, chunk_type = struct.unpack("<4sIIII", glb.read(20))
                if magic != b"glTF" or version != 2 or chunk_type != 0x4E4F534A:
                    raise RuntimeError("Invalid GLB.")
                scene = json.loads(glb.read(length))
                if not any(
                    "POSITION" in primitive.get("attributes", {})
                    for mesh in scene.get("meshes", ())
                    for primitive in mesh.get("primitives", ())
                ):
                    raise RuntimeError("The scene contains no exportable geometry.")
            """;

    private final Path workspace;
    private final Path output;

    private BlenderPreview(Path workspace) {
        this.workspace = workspace;
        this.output = workspace.resolve("preview.glb");
    }

    static BlenderPreview export(Path source) throws IOException, InterruptedException {
        Path executable = findBlender();
        if (executable == null) {
            throw new IOException("Blender 4.2 or newer was not found. Add Blender to PATH or set " + BLENDER_PATH + ".");
        }
        BlenderPreview preview;
        try {
            preview = new BlenderPreview(Files.createTempDirectory("meshorbit-blender-"));
        } catch (IOException failure) {
            throw new IOException("Could not create a temporary directory for the Blender preview.", failure);
        }
        try {
            preview.convert(executable, source.toAbsolutePath());
            return preview;
        } catch (IOException | InterruptedException | RuntimeException failure) {
            try {
                preview.close();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    Path path() {
        return output;
    }

    private void convert(Path executable, Path source) throws IOException, InterruptedException {
        Process process;
        try {
            process = new ProcessBuilder(
                    executable.toString(), "--background", "--factory-startup", "--disable-autoexec",
                    "--python-exit-code", Integer.toString(PYTHON_ERROR_EXIT), "--python-expr", EXPORT_SCRIPT,
                    "--", source.toString(), output.toString()
            ).directory(workspace.toFile())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (IOException failure) {
            throw new IOException("Could not start Blender. Check the Blender installation or " + BLENDER_PATH + ".", failure);
        }

        try {
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IOException("Blender preview export timed out after " + TIMEOUT_SECONDS + " seconds.");
            }
        } finally {
            if (process.isAlive()) {
                List<ProcessHandle> children = process.descendants().toList();
                process.destroyForcibly();
                children.forEach(ProcessHandle::destroyForcibly);
                process.onExit().join();
            }
        }

        if (process.exitValue() == UNSUPPORTED_VERSION_EXIT) {
            throw new IOException("Blender 4.2 or newer is required to preview this file.");
        }
        if (process.exitValue() != 0 || !Files.isRegularFile(output)) {
            throw new IOException("Could not export this Blender file. Check that it opens in Blender and contains exportable geometry.");
        }
    }

    static Path findBlender() throws IOException {
        String configured = System.getenv(BLENDER_PATH);
        if (configured != null && !configured.isBlank()) {
            try {
                Path executable = Path.of(configured).toAbsolutePath();
                if (isExecutable(executable)) return executable;
            } catch (InvalidPathException ignored) {
                // Report the configuration error without exposing the provided path.
            }
            throw new IOException(BLENDER_PATH + " must point to a Blender executable.");
        }

        String system = System.getProperty("os.name");
        String command = system.startsWith("Windows") ? "blender.exe" : "blender";
        List<Path> candidates = new ArrayList<>();
        String searchPath = System.getenv("PATH");
        if (searchPath != null) {
            for (String directory : searchPath.split(Pattern.quote(File.pathSeparator))) {
                if (directory.isBlank()) continue;
                try {
                    Path parent = Path.of(directory);
                    if (parent.isAbsolute()) candidates.add(parent.resolve(command));
                } catch (InvalidPathException ignored) {
                    // Ignore a malformed entry and continue searching PATH.
                }
            }
        }
        Path home = Path.of(System.getProperty("user.home"));
        candidates.add(home.resolve(".local").resolve("bin").resolve(command));
        if (system.startsWith("Mac")) {
            candidates.add(Path.of("/Applications/Blender.app/Contents/MacOS/Blender"));
            candidates.add(home.resolve("Applications/Blender.app/Contents/MacOS/Blender"));
        }
        return candidates.stream().filter(BlenderPreview::isExecutable).findFirst().orElse(null);
    }

    private static boolean isExecutable(Path path) {
        return Files.isRegularFile(path) && Files.isExecutable(path);
    }

    @Override
    public synchronized void close() throws IOException {
        if (!Files.exists(workspace)) return;
        Files.walkFileTree(workspace, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException failure) throws IOException {
                if (failure != null) throw failure;
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
