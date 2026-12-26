import assert from 'node:assert/strict';
import { test } from 'node:test';
import { decodeTga } from '../src/tga.js';

function image({ width = 2, height = 2, type = 2, depth = 24, descriptor = 0x20, id = [], pixels }) {
  const header = new Uint8Array(18);
  const fields = new DataView(header.buffer);
  header[0] = id.length;
  header[2] = type;
  fields.setUint16(12, width, true);
  fields.setUint16(14, height, true);
  header[16] = depth;
  header[17] = descriptor;
  return Uint8Array.from([...header, ...id, ...pixels]).buffer;
}

const red = [0, 0, 255];
const green = [0, 255, 0];
const blue = [255, 0, 0];
const white = [255, 255, 255];
const rgba = [255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255, 255, 255, 255, 255];

test('decodes BGR, all four image origins and a nonempty image ID', () => {
  for (const [descriptor, rows] of [
    [0x20, [red, green, blue, white]],
    [0x30, [green, red, white, blue]],
    [0x00, [blue, white, red, green]],
    [0x10, [white, blue, green, red]],
  ]) {
    const decoded = decodeTga(image({ descriptor, id: [1, 2, 3], pixels: rows.flat() }));
    assert.equal(decoded.width, 2);
    assert.equal(decoded.height, 2);
    assert.deepEqual([...decoded.data], rgba);
  }
});

test('honors descriptor alpha for BGRA and grayscale with alpha', () => {
  const decodePixel = (type, depth, descriptor, pixels) =>
    [...decodeTga(image({ width: 1, height: 1, type, depth, descriptor, pixels })).data];

  assert.deepEqual(decodePixel(2, 32, 0x28, [30, 20, 10, 5]), [10, 20, 30, 5]);
  assert.deepEqual(decodePixel(2, 32, 0x20, [30, 20, 10, 0]), [10, 20, 30, 255]);
  assert.deepEqual(decodePixel(3, 8, 0x20, [42]), [42, 42, 42, 255]);
  assert.deepEqual(decodePixel(3, 16, 0x28, [42, 11]), [42, 42, 42, 11]);
  assert.deepEqual(decodePixel(3, 16, 0x20, [42, 0]), [42, 42, 42, 255]);
});

function withExtension(buffer, alphaType) {
  const extension = buffer.byteLength;
  const footer = extension + 495;
  const bytes = new Uint8Array(footer + 26);
  bytes.set(new Uint8Array(buffer));
  const fields = new DataView(bytes.buffer);
  fields.setUint16(extension, 495, true);
  fields.setUint32(footer, extension, true);
  bytes[extension + 494] = alphaType;
  bytes.set(new TextEncoder().encode('TRUEVISION-XFILE.\0'), footer + 8);
  return bytes.buffer;
}

test('honors TGA 2.0 alpha attributes and unpremultiplies color for Canvas', () => {
  const base = image({ width: 1, height: 1, depth: 32, descriptor: 0x28, pixels: [0, 32, 64, 128] });
  for (const [alphaType, expected] of [
    [0, [64, 32, 0, 255]],
    [1, [64, 32, 0, 255]],
    [3, [64, 32, 0, 128]],
    [4, [128, 64, 0, 128]],
  ]) {
    assert.deepEqual([...decodeTga(withExtension(base, alphaType)).data], expected);
  }
  assert.throws(() => decodeTga(withExtension(base.slice(0, -1), 3)), /Incomplete TGA pixel data/);
});

test('decodes raw and repeated RLE packets, including a run across a scan line', () => {
  const decoded = decodeTga(image({ type: 10, pixels: [0x82, ...red, 0, ...blue] }));
  assert.deepEqual([...decoded.data], [
    255, 0, 0, 255, 255, 0, 0, 255, 255, 0, 0, 255, 0, 0, 255, 255,
  ]);

  const gray = decodeTga(image({ type: 11, depth: 16, descriptor: 0x28, pixels: [0x81, 80, 10, 1, 20, 255, 40, 0] }));
  assert.deepEqual([...gray.data], [80, 80, 80, 10, 80, 80, 80, 10, 20, 20, 20, 255, 40, 40, 40, 0]);
});

test('rejects unsupported, oversized, truncated and out-of-bounds inputs', () => {
  assert.throws(() => decodeTga(new ArrayBuffer(17)), /Incomplete TGA header/);
  assert.throws(() => decodeTga(image({ width: 0, pixels: [] })), /Invalid TGA image dimensions/);
  assert.throws(() => decodeTga(image({ width: 8192, height: 8192, pixels: [] })), /preview limit/);
  assert.throws(() => decodeTga(image({ width: 16385, height: 1, pixels: [] })), /preview limit/);
  assert.throws(() => decodeTga(image({ type: 9, pixels: [] })), /without a color map/);
  assert.throws(() => decodeTga(image({ depth: 16, pixels: [] })), /Unsupported TGA pixel depth/);
  assert.throws(() => decodeTga(image({ descriptor: 0x40, pixels: [] })), /Interleaved TGA/);
  assert.throws(() => decodeTga(image({ pixels: red })), /Incomplete TGA pixel data/);
  assert.throws(() => decodeTga(image({ type: 10, pixels: [0x81, ...red] })), /Incomplete TGA RLE packet/);
  assert.throws(() => decodeTga(image({ type: 10, pixels: [0x83, 0] })), /Incomplete TGA RLE pixel data/);
  assert.throws(() => decodeTga(image({ type: 10, pixels: [0x84, ...red] })), /exceeds image dimensions/);
});
