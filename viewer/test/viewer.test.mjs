import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { test } from 'node:test';
import { formatFileSize, loadModel, previewUrl } from '../src/model.js';
import { collectModelColors } from '../src/model-colors.js';

test('file sizes use decimal units without rounding into the next unit', () => {
  assert.equal(formatFileSize(0), '0 B');
  assert.equal(formatFileSize(999), '999 B');
  assert.equal(formatFileSize(1000), '1 kB');
  assert.equal(formatFileSize(999999), '999.9 kB');
  assert.equal(formatFileSize(1000000), '1 MB');
  assert.equal(formatFileSize(1257000000), '1.2 GB');
  assert.equal(formatFileSize(NaN), '');
});

const routes = {
  '/model/ascii.stl': 'solid triangle\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\nvertex 0 1 0\nendloop\nendfacet\nendsolid',
  '/model/a%20%23%25.obj': 'v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n',
  '/model/empty.obj': 'o empty\n',
  '/model/colors.obj': 'v 0 0 0 1 0 0\nv 1 0 0 0 1 0\nv 0 1 0 1 0 0\nf 1 2 3\n',
  '/model/points.ply': [
    'ply', 'format ascii 1.0', 'element vertex 3', 'property float x', 'property float y',
    'property float z', 'end_header', '0 0 0', '1 0 0', '0 1 0',
  ].join('\n'),
  '/model/colors.ply': [
    'ply', 'format ascii 1.0', 'element vertex 3', 'property float x', 'property float y',
    'property float z', 'property uchar red', 'property uchar green', 'property uchar blue',
    'end_header', '0 0 0 255 0 0', '1 0 0 0 255 0', '0 1 0 255 0 0',
  ].join('\n'),
};

const gltf = {
  asset: { version: '2.0' },
  scenes: [{ nodes: [0] }],
  nodes: [{ mesh: 0 }],
  meshes: [{ primitives: [{ attributes: { POSITION: 0 } }] }],
  accessors: [{ bufferView: 0, componentType: 5126, count: 3, type: 'VEC3', min: [0, 0, 0], max: [1, 1, 0] }],
  bufferViews: [{ buffer: 0, byteLength: 36 }],
  buffers: [{ byteLength: 36, uri: 'mesh%20data.bin' }],
};
routes['/model/mesh.gltf'] = JSON.stringify(gltf);
routes['/model/colors.gltf'] = JSON.stringify({
  ...gltf,
  materials: [{ pbrMetallicRoughness: { baseColorFactor: [1, 0, 0, 1] } }, {}],
  meshes: [{ primitives: [
    { attributes: { POSITION: 0 }, material: 0 },
    { attributes: { POSITION: 0 }, material: 1, mode: 0 },
    { attributes: { POSITION: 0 } },
  ] }],
});
routes['/model/mesh%20data.bin'] = Buffer.from(new Float32Array([0, 0, 0, 1, 0, 0, 0, 1, 0]).buffer);
routes['/model/remote.gltf'] = JSON.stringify({
  ...gltf,
  buffers: [{ byteLength: 36, uri: 'https://other.invalid/private.bin' }],
});

test('preview URL encodes a filename as one path segment', () => {
  assert.equal(previewUrl('a #%.obj', 'https://mesh-preview.invalid'), 'https://mesh-preview.invalid/model/a%20%23%25.obj');
  assert.throws(() => previewUrl('../scene.obj', 'https://mesh-preview.invalid'));
});

test('geometry loaders accept project assets and reject empty scenes and remote dependencies', async (t) => {
  // Three's Fetch loader reports transfer progress using this browser event.
  globalThis.ProgressEvent ??= class extends Event {
    constructor(type, options) {
      super(type);
      Object.assign(this, options);
    }
  };
  const server = createServer((request, response) => {
    const body = routes[request.url];
    response.writeHead(body === undefined ? 404 : 200);
    response.end(body);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  t.after(() => new Promise((resolve) => server.close(resolve)));
  const origin = 'http://127.0.0.1:' + server.address().port;
  const load = (format, filename) => loadModel(format, previewUrl(filename, origin));

  const stl = await load('stl', 'ascii.stl');
  const obj = await load('obj', 'a #%.obj');
  const ply = await load('ply', 'points.ply');
  const gltfModel = await load('gltf', 'mesh.gltf');
  assert.ok(stl.children[0].isMesh);
  assert.ok(obj.children[0].children[0].isMesh);
  assert.ok(ply.children[0].isPoints);
  assert.ok(gltfModel.children[0].children[0].isMesh);
  for (const model of [stl, obj, ply, gltfModel]) assert.deepEqual(collectModelColors(model), []);

  const imported = await load('gltf', 'colors.gltf');
  const [red, white] = collectModelColors(imported);
  assert.deepEqual(collectModelColors(imported).map((entry) => entry.color), ['#ff0000', '#ffffff']);
  const parts = imported.children[0].children[0].children;
  white.set('#123456');
  assert.deepEqual(parts.map(({ material }) => material.color.getHexString()), ['ff0000', '123456', 'ffffff']);
  white.reset();
  assert.equal(parts[1].material.color.getHexString(), 'ffffff');
  assert.equal(red.color, '#ff0000');

  for (const [format, filename] of [['obj', 'colors.obj'], ['ply', 'colors.ply']]) {
    const colored = await load(format, filename);
    assert.deepEqual(collectModelColors(colored).map((entry) => entry.color), ['#ff0000', '#00ff00']);
  }
  await assert.rejects(load('obj', 'empty.obj'), /no usable geometry/);
  await assert.rejects(load('gltf', 'remote.gltf'), /must be local/);
});
