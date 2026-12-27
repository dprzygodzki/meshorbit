package pl.a4code.jetbrains.meshorbit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class PreviewResourcesTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void encodesOriginalFileNameAsOneQueryParameter() {
        String name = "Model + Łódź #%&=?.glb";
        URI page = URI.create(PreviewResources.pageUrl(name, false, null, -1));
        assertEquals("/viewer/index.html", page.getPath());
        String[] params = page.getRawQuery().split("&", -1);
        assertEquals(2, params.length);
        assertEquals(name, URLDecoder.decode(params[0].substring("model=".length()), StandardCharsets.UTF_8));
        assertEquals("theme=dark", params[1]);
        assertNull(page.getFragment());
    }

    @Test
    void keepsTheBlenderTitleSeparateFromTheTemporaryGlbPath() {
        String title = "Scene + Łódź #%&=.blend";
        URI page = URI.create(PreviewResources.pageUrl("preview.glb", true, title, 112800));
        String[] params = page.getRawQuery().split("&", -1);
        assertEquals(4, params.length);
        assertEquals("model=preview.glb", params[0]);
        assertEquals("theme=light", params[1]);
        assertEquals("source=" + title, URLDecoder.decode(params[2], StandardCharsets.UTF_8));
        assertEquals("size=112800", params[3]);
    }

    @Test
    void streamsModelsAndNestedDependencies() throws Exception {
        Path directory = Files.createDirectory(temporaryDirectory.resolve("project"));
        Path model = Files.writeString(directory.resolve("Model + 100%.gltf"), "model");
        Path textures = Files.createDirectory(directory.resolve("texture maps"));
        Files.writeString(textures.resolve("a+b.png"), "texture");
        var resources = new PreviewResources(model);
        try (var resource = resources.open(PreviewResources.ORIGIN + "/model/Model%20+%20100%25.gltf")) {
            assertNotNull(resource);
            assertEquals("model", new String(resource.stream().readAllBytes(), StandardCharsets.UTF_8));
        }
        try (var resource = resources.open(PreviewResources.ORIGIN + "/model/texture%20maps/a+b.png")) {
            assertNotNull(resource);
            assertEquals("image/png", resource.mimeType());
            assertEquals("texture", new String(resource.stream().readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void rejectsOtherOriginsAndTraversal() throws Exception {
        var resources = new PreviewResources(temporaryDirectory.resolve("model.glb"));
        assertNull(resources.open("https://example.com/model/model.glb"));
        assertNull(resources.open("https://mesh-preview.invalid@evil.test/model/model.glb"));
        assertNull(resources.open("http://mesh-preview.invalid/model/model.glb"));
        assertNull(resources.open(PreviewResources.ORIGIN + "/model/../secret"));
        assertNull(resources.open(PreviewResources.ORIGIN + "/model/%2e%2e/secret"));
        assertNull(resources.open(PreviewResources.ORIGIN + "/model/..%2fsecret"));
        assertNull(resources.open(PreviewResources.ORIGIN + "/model/..%5csecret"));
        assertNull(resources.open(PreviewResources.ORIGIN + "/viewer/private.js"));
    }

    @Test
    void rejectsSymlinkToAnExistingFileOutsideModelDirectory() throws Exception {
        Path directory = Files.createDirectory(temporaryDirectory.resolve("project"));
        Path outside = Files.writeString(temporaryDirectory.resolve("private"), "private");
        try {
            Files.createSymbolicLink(directory.resolve("alias.png"), outside);
        } catch (UnsupportedOperationException | java.nio.file.FileSystemException exception) {
            org.junit.jupiter.api.Assumptions.abort("Symbolic links are unavailable in this environment");
        }
        var resources = new PreviewResources(directory.resolve("model.glb"));
        assertNull(resources.open(PreviewResources.ORIGIN + "/model/alias.png"));
    }

}
