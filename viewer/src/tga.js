const headerSize = 18;
const maxPixels = 32 * 1024 * 1024;
const footerSignature = 'TRUEVISION-XFILE.\0';

function imageMetadata(buffer, bytes, pixelStart) {
  const footer = bytes.length - 26;
  if (footer < pixelStart || footerSignature !== String.fromCharCode(...bytes.subarray(footer + 8))) {
    return { end: bytes.length };
  }

  const view = new DataView(buffer);
  const extension = view.getUint32(footer, true);
  const developer = view.getUint32(footer + 4, true);
  let end = footer;
  for (const offset of [extension, developer]) {
    if (!offset) continue;
    if (offset < pixelStart || offset >= footer) throw new Error('Invalid TGA metadata offset.');
    end = Math.min(end, offset);
  }
  if (!extension) return { end };
  if (extension + 495 > footer || view.getUint16(extension, true) < 495) {
    throw new Error('Incomplete TGA extension area.');
  }
  return { end, alphaType: bytes[extension + 494] };
}

export function decodeTga(buffer) {
  const bytes = new Uint8Array(buffer);
  if (bytes.length < headerSize) throw new Error('Incomplete TGA header.');

  const type = bytes[2];
  const rle = type === 10 || type === 11;
  const grayscale = type === 3 || type === 11;
  if (bytes[1] !== 0 || !(type === 2 || type === 10 || grayscale)) {
    throw new Error('Only true-color and grayscale TGA images without a color map are supported.');
  }

  const width = bytes[12] | (bytes[13] << 8);
  const height = bytes[14] | (bytes[15] << 8);
  const pixels = width * height;
  if (!pixels) throw new Error('Invalid TGA image dimensions.');
  if (pixels > maxPixels || Math.max(width, height) > 16384) {
    throw new Error('This TGA exceeds the preview limit of 32 million pixels or 16,384 pixels per side.');
  }

  const depth = bytes[16];
  if (grayscale ? depth !== 8 && depth !== 16 : depth !== 24 && depth !== 32) {
    throw new Error('Unsupported TGA pixel depth.');
  }

  const descriptor = bytes[17];
  if (descriptor & 0xc0) throw new Error('Interleaved TGA images are unsupported.');
  const fromRight = (descriptor & 0x10) !== 0;
  const fromTop = (descriptor & 0x20) !== 0;
  const stride = depth / 8;
  let input = headerSize + bytes[0];
  const { end, alphaType } = imageMetadata(buffer, bytes, input);
  const hasAlpha = (descriptor & 0x0f) !== 0 && (depth === 16 || depth === 32)
    && (alphaType === undefined || alphaType === 3 || alphaType === 4);
  if (input >= end || (!rle && end - input < pixels * stride)) {
    throw new Error('Incomplete TGA pixel data.');
  }

  const data = new Uint8ClampedArray(pixels * 4);
  let pixel = 0;
  while (pixel < pixels) {
    let count = pixels - pixel;
    let repeated = false;
    if (rle) {
      if (input >= end) throw new Error('Incomplete TGA RLE packet.');
      const packet = bytes[input++];
      count = (packet & 0x7f) + 1;
      repeated = (packet & 0x80) !== 0;
      if (count > pixels - pixel) throw new Error('TGA RLE packet exceeds image dimensions.');
      if (end - input < (repeated ? stride : count * stride)) {
        throw new Error('Incomplete TGA RLE pixel data.');
      }
    }

    for (let index = 0; index < count; index++, pixel++) {
      const row = Math.floor(pixel / width);
      const column = pixel % width;
      const x = fromRight ? width - 1 - column : column;
      const y = fromTop ? row : height - 1 - row;
      const output = (y * width + x) * 4;
      data[output] = bytes[input + (grayscale ? 0 : 2)];
      data[output + 1] = bytes[input + (grayscale ? 0 : 1)];
      data[output + 2] = bytes[input];
      const alpha = hasAlpha ? bytes[input + stride - 1] : 255;
      data[output + 3] = alpha;
      if (alphaType === 4 && alpha > 0 && alpha < 255) {
        data[output] *= 255 / alpha;
        data[output + 1] *= 255 / alpha;
        data[output + 2] *= 255 / alpha;
      }
      if (!repeated) input += stride;
    }
    if (repeated) input += stride;
  }
  return { width, height, data };
}
