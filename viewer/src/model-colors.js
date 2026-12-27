import { Color } from 'three';

const fallbackMaterials = new WeakSet();
const maxVertexColors = 32;
const maxScannedVertices = 500_000;

export function markFallbackMaterial(material) {
  fallbackMaterials.add(material);
  return material;
}

function isSolidMaterial(material) {
  return material?.color?.isColor && !material.map && !fallbackMaterials.has(material);
}

function collectVertexColors(attribute) {
  const colors = new Map();
  const sample = new Color();
  for (let index = 0; index < attribute.count; index++) {
    sample.setRGB(attribute.getX(index), attribute.getY(index), attribute.getZ(index));
    const color = '#' + sample.getHexString();
    let indices = colors.get(color);
    if (!indices) {
      if (colors.size === maxVertexColors) return null;
      colors.set(color, indices = []);
    }
    indices.push(index);
  }
  return colors;
}

function vertexTarget(attribute, indices) {
  let original;
  return {
    set(color) {
      if (!original) {
        original = new Float64Array(indices.length * 3);
        indices.forEach((index, offset) => {
          original[offset * 3] = attribute.getX(index);
          original[offset * 3 + 1] = attribute.getY(index);
          original[offset * 3 + 2] = attribute.getZ(index);
        });
      }
      for (const index of indices) attribute.setXYZ(index, color.r, color.g, color.b);
      attribute.needsUpdate = true;
    },
    reset() {
      if (!original) return;
      indices.forEach((index, offset) => {
        attribute.setXYZ(index, original[offset * 3], original[offset * 3 + 1], original[offset * 3 + 2]);
      });
      original = undefined;
      attribute.needsUpdate = true;
    },
  };
}

export function collectModelColors(object) {
  const palette = new Map();
  const materials = new Set();
  const blockedMaterials = new Set();
  const vertexAttributes = new Map();
  const white = new Color(0xffffff);

  object.traverse((part) => {
    if (!part.material || !part.geometry) return;
    const attribute = part.geometry.getAttribute('color');
    const partMaterials = (Array.isArray(part.material) ? part.material : [part.material]).filter(Boolean);
    for (const material of partMaterials) {
      if (part.instanceColor || (material.vertexColors && attribute)) blockedMaterials.add(material);
      if (isSolidMaterial(material) && (!material.vertexColors || !attribute)) materials.add(material);
    }
    if (attribute && partMaterials.some((material) => material.vertexColors)) {
      // The attribute can be shared by multiple meshes. Only edit it when every
      // material that reads it draws those vertex colors without a tint or map.
      const editable = !part.instanceColor && partMaterials.every((material) =>
        !material.vertexColors || (material.color?.equals(white) && !material.map));
      vertexAttributes.set(attribute, editable && vertexAttributes.get(attribute) !== false);
    }
  });

  function addTarget(color, target) {
    if (!palette.has(color)) palette.set(color, []);
    palette.get(color).push(target);
  }

  for (const material of materials) {
    if (blockedMaterials.has(material)) continue;
    const original = material.color.clone();
    addTarget('#' + original.getHexString(), {
      set: (color) => material.color.copy(color),
      reset: () => material.color.copy(original),
    });
  }

  let remainingVertices = maxScannedVertices;
  for (const [attribute, editable] of vertexAttributes) {
    if (!editable || attribute.itemSize < 3 || attribute.count > remainingVertices) continue;
    remainingVertices -= attribute.count;
    const colors = collectVertexColors(attribute);
    if (!colors) continue;
    for (const [color, indices] of colors) addTarget(color, vertexTarget(attribute, indices));
  }

  return [...palette].map(([color, targets]) => ({
    color,
    set(value) {
      if (!/^#[0-9a-f]{6}$/i.test(value)) return;
      const replacement = new Color(value);
      for (const target of targets) target.set(replacement);
    },
    reset() {
      for (const target of targets) target.reset();
    },
  }));
}
