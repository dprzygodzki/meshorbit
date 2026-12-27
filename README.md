# MeshOrbit 3D Viewer

Preview 3D models, Blender scenes, and TGA images directly from the IntelliJ IDEA Project panel.

- Drag to orbit a model, scroll to zoom, and right-drag to pan.
- Fit a model in view or reset the camera to its starting angle.
- Open **Preview colors** from the palette icon to change the background or recolor supported model colors. Use **Reset** to restore the IDE theme or the imported colors. Each change applies to the current preview.
- Inspect TGA image dimensions and transparency. Scroll to zoom and drag to pan.
- Recognize each format by its own icon in the Project panel and editor tabs.
- Preview files locally without modifying the source files.

## Supported formats

| Format | Preview |
| --- | --- |
| 3MF (`.3mf`) | Meshes, components, supported material colors, and Bambu Studio filament colors assigned to objects or parts |
| glTF 2.0 (`.glb`, `.gltf`) | Meshes, materials, textures, and local buffers |
| STL (`.stl`) | ASCII and binary geometry |
| Wavefront OBJ (`.obj`) | Geometry and vertex colors |
| PLY (`.ply`) | Meshes and point clouds |
| Blender (`.blend`) | Static view of the visible geometry and glTF-compatible materials in the active scene |
| TGA (`.tga`) | Uncompressed and RLE 24-/32-bit true-color and 8-/16-bit grayscale images, including transparency |

OBJ material libraries and glTF assets using Draco, Meshopt, or KTX2 are outside the current format support. Keep the buffers and textures for a glTF file alongside the model or in its subdirectories. A 3MF preview shows model geometry. Use your slicer to inspect its print settings.

The TGA preview supports up to 33,554,432 pixels total and 16,384 pixels per side.

Blender previews require a local Blender 4.2 or newer installation that can open the file. Add Blender to `PATH` or set `MESHORBIT_BLENDER_PATH` to the Blender executable before starting the IDE. MeshOrbit exports a temporary GLB with file scripts disabled. Procedural materials may require baking to appear as intended in glTF.

**Model colors** groups matching solid material colors, Bambu Studio filament colors, and supported discrete vertex colors. Preview color changes preserve textures and transparency.

## Open in desktop apps

The preview toolbar shows an icon next to **Fit** for each detected app that can open the current format. Click an icon to pass the original file to that app.

| App | Formats |
| --- | --- |
| Blender | `.blend` |
| SolidCraft | `.3mf`, `.stl`, `.obj`, `.ply`, `.glb`, `.gltf` |
| Bambu Studio | `.3mf`, `.stl`, `.obj` |

For custom or portable installations, set `MESHORBIT_BLENDER_PATH`, `MESHORBIT_SOLIDCRAFT_PATH`, or `MESHORBIT_BAMBU_STUDIO_PATH` to the executable before starting the IDE.

## Install

In IntelliJ IDEA 2026.1–2026.3, open **Settings → Plugins**, choose **Install Plugin from Disk** from the gear menu, and select the plugin ZIP. After installation, double-click a supported file in **Project**.

## Build and test

Install JDK 25 and Node.js 24. Use the Gradle wrapper from the repository root.

```sh
./gradlew test buildPlugin
npm --prefix viewer test
./gradlew verifyPlugin
```

The installable archive is written to `build/distributions/`. Run `./gradlew runIde` to try it in an isolated IntelliJ IDEA instance.

Pass `-PlocalIdePath=/path/to/idea` to build or verify against an existing IntelliJ IDEA installation. The embedded preview requires JCEF. 3D models also require WebGL 2.

See [Marketplace listing](docs/marketplace.md) and [Changelog](CHANGELOG.md).

## License

MeshOrbit is licensed under the [MIT License](LICENSE). The bundled viewer includes the license notices for Three.js and fflate.
