package pl.a4code.jetbrains.meshorbit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BlenderPreviewTest {
    @TempDir
    Path fixtures;

    @Test
    void exportsGeometryAndCleansUpWithoutChangingTheSource() throws Exception {
        Path executable = installedBlender();
        Path source = createFixture(executable, "źródło modelu.blend", false);
        byte[] before = Files.readAllBytes(source);
        Path output;
        BlenderPreview preview = BlenderPreview.export(source);
        try (preview) {
            output = preview.path();
            try (InputStream stream = Files.newInputStream(output)) {
                assertArrayEquals(new byte[]{'g', 'l', 'T', 'F'}, stream.readNBytes(4));
            }
        }
        preview.close();
        assertFalse(Files.exists(output.getParent()));
        assertArrayEquals(before, Files.readAllBytes(source));
    }

    @Test
    void rejectsMalformedAndEmptyBlenderFiles() throws Exception {
        Path executable = installedBlender();
        Path malformed = Files.writeString(fixtures.resolve("malformed.blend"), "not a Blender file");
        Path empty = createFixture(executable, "empty.blend", true);
        for (Path invalid : new Path[]{malformed, empty}) {
            IOException failure = assertThrows(IOException.class, () -> BlenderPreview.export(invalid));
            assertTrue(failure.getMessage().contains("exportable geometry"), failure.getMessage());
        }
    }

    private static Path installedBlender() throws IOException {
        Path executable = BlenderPreview.findBlender();
        assumeTrue(executable != null, "Blender 4.2+ is required for conversion integration tests.");
        return executable;
    }

    private Path createFixture(Path executable, String name, boolean empty) throws Exception {
        Path file = fixtures.resolve(name);
        String create = """
                import bpy, sys
                if bpy.app.version < (4, 2, 0):
                    sys.exit(18)
                %s
                bpy.ops.wm.save_as_mainfile(filepath=sys.argv[-1])
                """.formatted(empty ? "bpy.ops.object.select_all(action='SELECT'); bpy.ops.object.delete()" : "");
        Process fixture = new ProcessBuilder(
                executable.toString(), "--background", "--factory-startup", "--disable-autoexec",
                "--python-exit-code", "17", "--python-expr", create, "--", file.toString()
        ).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            assertTrue(fixture.waitFor(30, TimeUnit.SECONDS), "Blender timed out creating a test fixture.");
            assumeTrue(fixture.exitValue() != 18, "Blender 4.2+ is required for conversion integration tests.");
            assertTrue(fixture.exitValue() == 0 && Files.isRegularFile(file), "Blender did not create the test fixture.");
        } finally {
            fixture.destroyForcibly();
        }
        return file;
    }
}
