# MeshOrbit browser viewer

Run `npm ci` and `npm run build` in this directory. The IDE serves the three files in `dist/` under `/viewer/` and opens `/viewer/index.html?model=<encoded filename>`. Serve the selected file and permitted relative dependencies under `/model/` on the same origin.

The viewer supports 3MF, glTF (GLB and JSON), STL, OBJ, and PLY. OBJ previews geometry and vertex colors. MTL files are outside the supported OBJ features. glTF previews the default scene with local buffers and textures, including packaged and data URI resources. Codec-dependent Draco, Meshopt, and KTX2 assets require decoders that this bundle does not provide. Animation is outside the static preview. 3MF follows its Z-up convention. STL, OBJ, and PLY have no shared axis convention, so they keep their source orientation.

TGA images use a two-dimensional canvas and do not require WebGL. The decoder handles uncompressed and RLE true-color and grayscale pixel data. See the [Truevision TGA format specification](https://raw.githubusercontent.com/DEAKSoftware/Truevision-TGA/master/truevision-tga.pdf).
