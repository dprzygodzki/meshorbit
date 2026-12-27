import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  BufferGeometry, Color, Float32BufferAttribute, Group, Loader, Mesh, MeshStandardMaterial, Texture,
} from 'three';
import { strToU8, zipSync } from 'three/addons/libs/fflate.module.js';
import { applyBambuColors } from '../src/bambu-colors.js';
import { collectModelColors, markFallbackMaterial } from '../src/model-colors.js';

test('palette groups equal colors and leaves fallback and textured materials untouched', () => {
  const scene = new Group();
  const red = new MeshStandardMaterial({ color: 0xff0000, opacity: 0.3 });
  const anotherRed = new MeshStandardMaterial({ color: 0xff0000 });
  const blue = new MeshStandardMaterial({ color: 0x0000ff });
  const fallback = markFallbackMaterial(new MeshStandardMaterial({ color: 0xff0000 }));
  const textured = new MeshStandardMaterial({ color: 0xff0000, map: new Texture() });
  for (const material of [red, anotherRed, blue, fallback, textured]) {
    scene.add(new Mesh(new BufferGeometry(), material));
  }
  const palette = collectModelColors(scene);
  assert.deepEqual(palette.map((entry) => entry.color), ['#ff0000', '#0000ff']);
  palette[0].set('#123456');
  assert.deepEqual([red, anotherRed, blue, fallback, textured].map((material) => material.color.getHexString()),
    ['123456', '123456', '0000ff', 'ff0000', 'ff0000']);
  assert.equal(red.opacity, 0.3);
  palette[0].reset();
  assert.equal(red.color.getHexString(), 'ff0000');
  assert.equal(anotherRed.color.getHexString(), 'ff0000');
});

test('shared vertex colors are edited together and reset to their original RGB and alpha', () => {
  const colors = new Float32BufferAttribute([1, 0, 0, 0.3, 0, 0, 1, 0.7, 0.999, 0, 0, 0.9], 4);
  const original = colors.array.slice();
  const geometry = new BufferGeometry().setAttribute('color', colors);
  const material = new MeshStandardMaterial({ vertexColors: true });
  const scene = new Group().add(new Mesh(geometry, material), new Mesh(geometry, material));
  const [red, blue] = collectModelColors(scene);
  assert.equal(red.color, '#ff0000');
  assert.equal(blue.color, '#0000ff');
  red.set('#00ff00');
  assert.deepEqual([...colors.array], [0, 1, 0, original[3], 0, 0, 1, original[7], 0, 1, 0, original[11]]);
  blue.set('#00ff00');
  red.reset();
  assert.deepEqual([...colors.array.slice(0, 4)], [...original.slice(0, 4)]);
  assert.equal(colors.getY(1), 1);
  blue.reset();
  assert.deepEqual(colors.array, original);

  const textured = new MeshStandardMaterial({ vertexColors: true, map: new Texture() });
  scene.add(new Mesh(geometry, textured));
  assert.deepEqual(collectModelColors(scene), []);
});

test('gradient attributes are omitted without affecting the solid palette', () => {
  const samples = Array.from({ length: 64 }, (_, index) =>
    new Color().setHex(index * 3 << 16).toArray()).flat();
  const geometry = new BufferGeometry().setAttribute('color', new Float32BufferAttribute(samples, 3));
  const scene = new Group().add(
    new Mesh(geometry, new MeshStandardMaterial({ vertexColors: true })),
    new Mesh(new BufferGeometry(), new MeshStandardMaterial({ color: 0xffffff })),
  );
  assert.deepEqual(collectModelColors(scene).map((entry) => entry.color), ['#ffffff']);
});

test('Bambu component filaments are editable independently of each other and of loader fallback', (t) => {
  const node = (attributes = {}, children = [], selections = {}, localName) => ({
    children,
    localName,
    getAttribute: (name) => attributes[name] ?? null,
    getAttributeNS: () => null,
    querySelectorAll: (selector) => selections[selector] ?? [],
  });
  const extruder = (value) => node({ key: 'extruder', value }, [], {}, 'metadata');
  const assignment = node({ id: '1' }, [extruder('1')], {
    part: [node({ id: '3' }, [extruder('2')])],
  });
  const parent = node({ id: '1' }, [], {
    'components > component': [node({ objectid: '2' }), node({ objectid: '3' })],
  });
  const documents = {
    settings: node({}, [], { 'config > object': [assignment] }),
    rels: node({}, [node({ Target: '/3D/test.model' })]),
    model: node({}, [], {
      'resources > object': [parent],
      'build > item': [node({ objectid: '1' }), node({ objectid: '4' })],
    }),
  };
  // Node does not provide the browser DOM. Supply the XML elements used for the assignments.
  const previousParser = globalThis.DOMParser;
  globalThis.DOMParser = class {
    parseFromString(text) {
      return { documentElement: documents[text], querySelector: () => null };
    }
  };
  t.after(() => {
    if (previousParser) globalThis.DOMParser = previousParser;
    else delete globalThis.DOMParser;
  });

  const fallback = markFallbackMaterial(new MeshStandardMaterial({ name: Loader.DEFAULT_MATERIAL_NAME }));
  const mesh = () => new Mesh(new BufferGeometry(), fallback);
  const [first, second, unassigned] = [mesh(), mesh(), mesh()];
  const model = new Group().add(new Group().add(first, second), unassigned);
  const archive = zipSync({
    'Metadata/project_settings.config': strToU8('{"filament_colour":["#ff0000","#0000ff"]}'),
    'Metadata/model_settings.config': strToU8('settings'),
    '_rels/.rels': strToU8('rels'),
    '3D/test.model': strToU8('model'),
  });
  applyBambuColors(model, archive.buffer);
  const palette = collectModelColors(model);
  assert.deepEqual(palette.map((entry) => entry.color), ['#ff0000', '#0000ff']);
  palette[0].set('#00ff00');
  assert.deepEqual([first, second, unassigned].map(({ material }) => material.color.getHexString()),
    ['00ff00', '0000ff', 'ffffff']);
  palette[0].reset();
  assert.equal(first.material.color.getHexString(), 'ff0000');
});
