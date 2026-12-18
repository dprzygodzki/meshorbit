# MeshOrbit 3D Viewer

3D model viewer for 3MF, GLB, and glTF. Open a file from the IntelliJ IDEA Project panel and inspect it in an interactive editor tab.

- Drag to orbit, scroll to zoom, and right-drag to pan.
- Fit the entire model in view or reset the camera to its starting angle.
- Recognize each format by its own icon in the Project panel and editor tabs.
- Preview files locally. The viewer reads model geometry and leaves the source files untouched.

## Supported formats

| Format | Preview |
| --- | --- |
| 3MF (`.3mf`) | Meshes, components, and supported material colors |
| glTF 2.0 (`.glb`, `.gltf`) | Meshes, materials, textures, and local buffers |
| STL (`.stl`) | ASCII and binary geometry |
| Wavefront OBJ (`.obj`) | Geometry and vertex colors |
| PLY (`.ply`) | Meshes and point clouds |

OBJ material libraries and glTF assets using Draco, Meshopt, or KTX2 are outside the current format support. Keep the buffers and textures for a glTF file alongside the model or in its subdirectories. A 3MF preview shows model geometry. Use your slicer to inspect its print settings.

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

Pass `-PlocalIdePath=/path/to/idea` to build or verify against an existing IntelliJ IDEA installation. The embedded preview requires JCEF and WebGL 2.

See [Marketplace listing](docs/marketplace.md) and [Changelog](CHANGELOG.md).

## License

MeshOrbit is licensed under the [MIT License](LICENSE). The bundled viewer includes the license notices for Three.js and fflate.
