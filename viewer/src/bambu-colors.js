import { Loader } from 'three';
import { unzipSync } from 'three/addons/libs/fflate.module.js';

const projectSettings = 'Metadata/project_settings.config';
const modelSettings = 'Metadata/model_settings.config';
const relationships = '_rels/.rels';
const production = 'http://schemas.microsoft.com/3dmanufacturing/production/2015/06';
const decoder = new TextDecoder();

function xml(entries, name) {
  if (!entries[name]) return null;
  const document = new DOMParser().parseFromString(decoder.decode(entries[name]), 'application/xml');
  return document.querySelector('parsererror') ? null : document.documentElement;
}

function readEntries(bytes, names, limit) {
  let remaining = limit;
  return unzipSync(bytes, { filter: ({ name, size, originalSize, compression }) => {
    const allocation = compression === 0 ? size : originalSize;
    if (!names.includes(name) || allocation > remaining) return false;
    remaining -= allocation;
    return true;
  } });
}

function extruder(node, colors) {
  const value = [...node.children].find((child) =>
    child.localName === 'metadata' && child.getAttribute('key') === 'extruder')?.getAttribute('value');
  if (!/^[1-9]\d*$/.test(value ?? '')) return undefined;
  const color = colors[Number(value) - 1];
  return typeof color === 'string' && /^#[0-9a-f]{6}$/i.test(color) ? color : undefined;
}

export function applyBambuColors(scene, buffer) {
  const bytes = new Uint8Array(buffer);
  let settings, model, colors;
  try {
    const metadata = readEntries(bytes, [projectSettings, modelSettings, relationships], 4 * 1024 * 1024);
    if (!metadata[projectSettings] || !metadata[modelSettings]) return;
    colors = JSON.parse(decoder.decode(metadata[projectSettings])).filament_colour;
    if (!Array.isArray(colors)) return;
    settings = xml(metadata, modelSettings);
    const rels = xml(metadata, relationships);
    const target = [...(rels?.children ?? [])].map((rel) => rel.getAttribute('Target'))
      .find((path) => path?.endsWith('.model'))?.replace(/^\//, '');
    if (!settings || !target?.startsWith('3D/')) return;
    model = xml(readEntries(bytes, [target], 8 * 1024 * 1024), target);
    if (!model) return;
  } catch {
    // Slicer metadata is optional. ThreeMFLoader has already loaded the geometry.
    return;
  }

  const objects = new Map([...model.querySelectorAll('resources > object')].map((node) =>
    [node.getAttribute('id'), node]));
  const assignments = new Map([...settings.querySelectorAll('config > object')].map((node) =>
    [node.getAttribute('id'), node]));
  const items = model.querySelectorAll('build > item');
  if (items.length !== scene.children.length) return;

  const materials = new Map();
  function paint(mesh, color) {
    if (!mesh.isMesh || mesh.material?.name !== Loader.DEFAULT_MATERIAL_NAME) return;
    let palette = materials.get(mesh.material);
    if (!palette) materials.set(mesh.material, palette = new Map());
    if (!palette.has(color)) {
      const material = mesh.material.clone();
      material.color.set(color);
      palette.set(color, material);
    }
    mesh.material = palette.get(color);
  }

  function paintObject(group, object, color, parts) {
    const components = object?.querySelectorAll('components > component');
    if (!components?.length) {
      if (color) group.traverse((mesh) => paint(mesh, color));
      return;
    }
    if (components.length !== group.children.length) return;
    components.forEach((component, index) => {
      const id = component.getAttribute('objectid');
      const inherited = parts.get(id) ?? color;
      const local = !component.getAttributeNS(production, 'path');
      paintObject(group.children[index], local ? objects.get(id) : undefined, inherited, parts);
    });
  }

  items.forEach((item, index) => {
    const id = item.getAttribute('objectid');
    const assignment = assignments.get(id);
    if (!assignment) return;
    const parts = new Map([...assignment.querySelectorAll('part')].map((part) =>
      [part.getAttribute('id'), extruder(part, colors)]));
    paintObject(scene.children[index], objects.get(id), extruder(assignment, colors), parts);
  });
}
