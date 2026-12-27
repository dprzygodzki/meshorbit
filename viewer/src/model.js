import {
  Box3, DoubleSide, FileLoader, Group, Loader, LoadingManager, Mesh, MeshStandardMaterial, Points, PointsMaterial, Sphere,
} from 'three';
import { ThreeMFLoader } from 'three/addons/loaders/3MFLoader.js';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { OBJLoader } from 'three/addons/loaders/OBJLoader.js';
import { PLYLoader } from 'three/addons/loaders/PLYLoader.js';
import { STLLoader } from 'three/addons/loaders/STLLoader.js';

import { applyBambuColors } from './bambu-colors.js';
import { markFallbackMaterial } from './model-colors.js';

export const formats = Object.freeze(['3mf', 'glb', 'gltf', 'stl', 'obj', 'ply']);

function createMaterial(vertexColors = false) {
  const material = new MeshStandardMaterial({
    color: vertexColors ? 0xffffff : 0x6596bd,
    vertexColors,
    side: DoubleSide,
    roughness: 0.8,
  });
  return vertexColors ? material : markFallbackMaterial(material);
}

function createMesh(geometry) {
  if (!geometry.hasAttribute('normal')) geometry.computeVertexNormals();
  return new Mesh(geometry, createMaterial(geometry.hasAttribute('color')));
}

function createPoints(geometry) {
  const vertexColors = geometry.hasAttribute('color');
  const material = new PointsMaterial({
    color: vertexColors ? 0xffffff : 0x6596bd,
    vertexColors,
    size: 2,
    sizeAttenuation: false,
  });
  return new Points(geometry, vertexColors ? material : markFallbackMaterial(material));
}

function markGltfFallbacks({ scene, parser }) {
  scene.traverse((part) => {
    if (!part.material) return;
    if (parser.associations.get(part.material)?.materials !== undefined) return;
    // The loader may convert materials when a primitive is drawn as points or lines.
    const association = parser.associations.get(part);
    const primitive = parser.json.meshes?.[association?.meshes]?.primitives[association?.primitives];
    if (primitive?.material === undefined) markFallbackMaterial(part.material);
  });
}

export function previewUrl(filename, origin) {
  if (!filename || filename === '.' || filename === '..' || /[/\\]/.test(filename)) {
    throw new Error('Invalid model filename');
  }

  return new URL('/model/' + encodeURIComponent(filename), origin).href;
}

export function formatFileSize(bytes) {
  if (!Number.isSafeInteger(bytes) || bytes < 0) return '';

  const units = ['B', 'kB', 'MB', 'GB', 'TB', 'PB'];
  let unit = 0;
  let divisor = 1;
  while (bytes >= divisor * 1000 && unit < units.length - 1) {
    divisor *= 1000;
    unit++;
  }
  const amount = unit === 0 ? bytes : Math.floor(bytes / divisor * 10) / 10;
  return `${amount} ${units[unit]}`;
}

export async function loadModel(format, url) {
  let assetError;
  const manager = new LoadingManager(undefined, undefined, (path) => { assetError ??= path; });
  const assetsLoaded = new Promise((resolve) => { manager.onLoad = resolve; });
  const origin = new URL(url).origin;
  manager.setURLModifier((path) => {
    const asset = new URL(path, url);
    if (asset.protocol === 'data:' || (asset.protocol === 'blob:' && asset.origin === origin)) {
      return asset.href;
    }
    if (asset.origin !== origin || !asset.pathname.startsWith('/model/')) {
      throw new Error('Model dependencies must be local project assets.');
    }
    return asset.href;
  });

  let object;
  switch (format) {
    case '3mf': {
      // Keep the manager active while parsing creates any embedded texture requests.
      manager.itemStart(url);
      try {
        const bytes = await new FileLoader(manager).setResponseType('arraybuffer').loadAsync(url);
        object = new ThreeMFLoader(manager).parse(bytes);
        object.traverse((part) => {
          if (part.material?.name === Loader.DEFAULT_MATERIAL_NAME) markFallbackMaterial(part.material);
        });
        applyBambuColors(object, bytes);
      } finally {
        manager.itemEnd(url);
      }
      object.rotation.x = -Math.PI / 2;
      break;
    }
    case 'glb':
    case 'gltf': {
      const gltf = await new GLTFLoader(manager).loadAsync(url);
      markGltfFallbacks(gltf);
      object = gltf.scene;
      break;
    }
    case 'stl':
      object = createMesh(await new STLLoader(manager).loadAsync(url));
      break;
    case 'obj':
      object = await new OBJLoader(manager).loadAsync(url);
      object.traverse((part) => {
        if (part.isMesh) part.material = createMaterial(part.geometry.hasAttribute('color'));
      });
      break;
    case 'ply': {
      const bytes = await new FileLoader(manager).setResponseType('arraybuffer').loadAsync(url);
      const geometry = new PLYLoader(manager).parse(bytes);
      object = isPlyMesh(geometry, bytes) ? createMesh(geometry) : createPoints(geometry);
      break;
    }
    default:
      throw new Error('Unsupported file format');
  }

  await assetsLoaded;
  if (assetError) throw new Error('A model dependency could not be loaded.');
  return normalizeModel(object);
}

function isPlyMesh(geometry, bytes) {
  if (geometry.index) return true;
  if (!geometry.hasAttribute('uv') && !geometry.hasAttribute('color')) return false;

  // Per-face colors or UVs cause PLYLoader to expand indices into triangles.
  let offset = 0;
  let header = '';
  const decoder = new TextDecoder();
  while (offset < bytes.byteLength) {
    const chunk = new Uint8Array(bytes, offset, Math.min(4096, bytes.byteLength - offset));
    header += decoder.decode(chunk, { stream: true });
    const end = header.search(/^end_header\s*$/m);
    if (end !== -1) return /^element[ \t]+face[ \t]+0*[1-9]\d*[ \t]*\r?$/m.test(header.slice(0, end));
    offset += chunk.byteLength;
  }
  return false;
}

export function normalizeModel(object) {
  let hasPositions = false;
  object.traverseVisible((part) => {
    if (part.geometry?.getAttribute('position')?.count) hasPositions = true;
  });
  const bounds = new Box3().setFromObject(object);
  const { center, radius } = bounds.getBoundingSphere(new Sphere());
  if (!hasPositions || !Number.isFinite(radius) || !center.toArray().every(Number.isFinite)) {
    throw new Error('The model contains no usable geometry.');
  }

  const scale = radius > 0 ? 1 / radius : 1;
  if (!Number.isFinite(scale)) throw new Error('The model is too small to display.');
  const holder = new Group();
  holder.scale.setScalar(scale);
  holder.position.copy(center).multiplyScalar(-scale);
  holder.add(object);
  return holder;
}
