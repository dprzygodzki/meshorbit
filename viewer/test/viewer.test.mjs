import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { test } from 'node:test';
import { loadModel, previewUrl } from '../src/model.js';

const routes = {
  '/model/ascii.stl': 'solid triangle\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\nvertex 0 1 0\nendloop\nendfacet\nendsolid',
  '/model/a%20%23%25.obj': 'v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n',
  '/model/empty.obj': 'o empty\n',
  '/model/points.ply': [
    'ply', 'format ascii 1.0', 'element vertex 3', 'property float x', 'property float y',
    'property float z', 'end_header', '0 0 0', '1 0 0', '0 1 0',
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

  assert.ok((await load('stl', 'ascii.stl')).children[0].isMesh);
  assert.ok((await load('obj', 'a #%.obj')).children[0].children[0].isMesh);
  assert.ok((await load('ply', 'points.ply')).children[0].isPoints);
  assert.ok((await load('gltf', 'mesh.gltf')).children[0].children[0].isMesh);
  await assert.rejects(load('obj', 'empty.obj'), /no usable geometry/);
  await assert.rejects(load('gltf', 'remote.gltf'), /must be local/);
});
