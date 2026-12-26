import { decodeTga } from './tga.js';

export async function showTga({ url, stage, canvas, status, fitButton, resetButton }) {
  const response = await fetch(url);
  if (!response.ok) throw new Error('The image could not be read.');
  const { width, height, data } = decodeTga(await response.arrayBuffer());

  const source = document.createElement('canvas');
  source.width = width;
  source.height = height;
  const sourceContext = source.getContext('2d');
  const context = canvas.getContext('2d');
  if (!sourceContext || !context) throw new Error('2D rendering is unavailable.');
  sourceContext.putImageData(new ImageData(data, width, height), 0, 0);

  const palette = getComputedStyle(stage);
  const tile = document.createElement('canvas');
  tile.width = tile.height = 16;
  const tileContext = tile.getContext('2d');
  tileContext.fillStyle = palette.getPropertyValue('--checker-base').trim();
  tileContext.fillRect(0, 0, 16, 16);
  tileContext.fillStyle = palette.getPropertyValue('--checker-alt').trim();
  tileContext.fillRect(0, 0, 8, 8);
  tileContext.fillRect(8, 8, 8, 8);
  const checker = context.createPattern(tile, 'repeat');

  let viewportWidth = 0;
  let viewportHeight = 0;
  let scale = 1;
  let offsetX = 0;
  let offsetY = 0;
  let fitted = true;
  let drag;

  function fitScale() {
    return Math.min(1, Math.max(1, viewportWidth - 32) / width, Math.max(1, viewportHeight - 32) / height);
  }

  function render() {
    if (!viewportWidth || !viewportHeight) return;
    const left = (viewportWidth - width * scale) / 2 + offsetX;
    const top = (viewportHeight - height * scale) / 2 + offsetY;
    context.clearRect(0, 0, viewportWidth, viewportHeight);
    context.fillStyle = checker;
    context.fillRect(left, top, width * scale, height * scale);
    context.imageSmoothingEnabled = scale < 1;
    context.drawImage(source, left, top, width * scale, height * scale);
  }

  function center(fit) {
    fitted = fit;
    scale = fit ? fitScale() : 1;
    offsetX = offsetY = 0;
    render();
  }

  function zoom(factor, x = viewportWidth / 2, y = viewportHeight / 2) {
    const next = Math.min(32, Math.max(fitScale() / 4, scale * factor));
    const ratio = next / scale;
    offsetX = x - viewportWidth / 2 + (offsetX - x + viewportWidth / 2) * ratio;
    offsetY = y - viewportHeight / 2 + (offsetY - y + viewportHeight / 2) * ratio;
    scale = next;
    fitted = false;
    render();
  }

  function pan(x, y) {
    offsetX += x;
    offsetY += y;
    fitted = false;
    render();
  }

  const resize = new ResizeObserver(([entry]) => {
    viewportWidth = entry.contentRect.width;
    viewportHeight = entry.contentRect.height;
    if (!viewportWidth || !viewportHeight) return;
    const density = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.ceil(viewportWidth * density);
    canvas.height = Math.ceil(viewportHeight * density);
    context.setTransform(canvas.width / viewportWidth, 0, 0, canvas.height / viewportHeight, 0, 0);
    if (fitted) center(true);
    else render();
  });
  resize.observe(stage);

  canvas.addEventListener('wheel', (event) => {
    event.preventDefault();
    if (event.deltaY) zoom(event.deltaY < 0 ? 1.2 : 1 / 1.2, event.offsetX, event.offsetY);
  }, { passive: false });
  canvas.addEventListener('pointerdown', (event) => {
    if (event.button !== 0 || drag) return;
    drag = { id: event.pointerId, x: event.clientX, y: event.clientY };
    canvas.setPointerCapture(event.pointerId);
  });
  canvas.addEventListener('pointermove', (event) => {
    if (drag?.id !== event.pointerId) return;
    pan(event.clientX - drag.x, event.clientY - drag.y);
    drag.x = event.clientX;
    drag.y = event.clientY;
  });
  canvas.addEventListener('lostpointercapture', (event) => {
    if (drag?.id === event.pointerId) drag = undefined;
  });
  canvas.addEventListener('keydown', (event) => {
    switch (event.key.toLowerCase()) {
      case 'f': center(true); break;
      case 'r': center(false); break;
      case '+':
      case '=': zoom(1.2); break;
      case '-': zoom(1 / 1.2); break;
      case 'arrowleft': pan(24, 0); break;
      case 'arrowright': pan(-24, 0); break;
      case 'arrowup': pan(0, 24); break;
      case 'arrowdown': pan(0, -24); break;
      default: return;
    }
    event.preventDefault();
  });

  fitButton.addEventListener('click', () => center(true));
  resetButton.addEventListener('click', () => center(false));
  fitButton.disabled = resetButton.disabled = false;
  status.hidden = true;
  stage.classList.add('ready');
  return { width, height };
}
