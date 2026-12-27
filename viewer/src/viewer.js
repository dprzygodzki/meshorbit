import {
  DirectionalLight, HemisphereLight, PerspectiveCamera, Scene, Vector3, WebGLRenderer,
} from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { showTga } from './image-view.js';
import { formatFileSize, formats, loadModel, previewUrl } from './model.js';
import { setupPreviewColors } from './preview-colors.js';

const params = new URLSearchParams(location.search);
const filename = params.get('model');
const sourceName = params.get('source');
const theme = params.get('theme');
if (theme === 'light' || theme === 'dark') document.documentElement.dataset.theme = theme;
const extension = filename?.split('.').pop().toLowerCase();
const stage = document.querySelector('#stage');
const canvas = document.querySelector('#canvas');
const status = document.querySelector('#status');
const headline = document.querySelector('#headline');
const detail = document.querySelector('#detail');
const fitButton = document.querySelector('#fit');
const resetButton = document.querySelector('#reset');
const format = document.querySelector('#format');
const sourceSize = Number(params.get('size') ?? NaN);
const sizeLabel = formatFileSize(sourceSize);
const setModelColors = setupPreviewColors(stage);

function showFormat(name, dimensions) {
  format.textContent = [name, sizeLabel, dimensions].filter(Boolean).join(' · ');
  if (sizeLabel) format.title = `${sourceSize.toLocaleString('en-US')} bytes`;
}

function labelControl(button, label) {
  button.title = label;
  button.setAttribute('aria-label', label);
}

function showStatus(title, description = '') {
  headline.textContent = title;
  detail.textContent = description;
  status.hidden = false;
}

if (filename) {
  const name = document.querySelector('#filename');
  name.textContent = sourceName || filename;
  name.title = sourceName || filename;
}

async function start() {
  if (!filename) {
    showStatus('No model selected');
    return;
  }
  if (filename.includes('.') && extension === 'tga') {
    showStatus('Loading image…');
    stage.setAttribute('aria-label', 'Image preview');
    canvas.setAttribute('aria-label', 'Interactive image view');
    canvas.classList.add('image-canvas');
    document.documentElement.setAttribute('data-image-preview', '');
    labelControl(fitButton, 'Fit image (F)');
    labelControl(resetButton, 'Actual size (R)');
    const controls = document.querySelector('#controls');
    controls.firstChild.textContent = 'Drag to pan · Scroll to zoom';
    showFormat('TGA');
    try {
      const { width, height } = await showTga({
        url: previewUrl(filename, location.origin),
        stage, canvas, status, fitButton, resetButton,
      });
      showFormat('TGA', `${width} × ${height}`);
    } catch (error) {
      showStatus('Could not preview this image', error.message);
    }
    return;
  }
  if (!filename.includes('.') || !formats.includes(extension)) {
    showStatus('Unsupported file format', 'Open a 3MF, GLB, glTF, STL, OBJ, PLY, TGA, or Blender file.');
    return;
  }

  showFormat(sourceName ? 'BLEND' : extension.toUpperCase());
  let renderer;
  try {
    renderer = new WebGLRenderer({ canvas, antialias: true, alpha: true });
  } catch (error) {
    showStatus('3D rendering unavailable', 'WebGL could not start in this IDE browser.');
    console.error(error);
    return;
  }

  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
  const scene = new Scene();
  const camera = new PerspectiveCamera(38, 1, 0.01, 200);
  const controls = new OrbitControls(camera, canvas);
  controls.enabled = false;
  controls.minDistance = 0.04;
  controls.maxDistance = 100;
  const homeDirection = new Vector3(1.25, 0.85, 1.65).normalize();
  scene.add(new HemisphereLight(0xfffaf4, 0x7d91ad, 2));
  const keyLight = new DirectionalLight(0xffffff, 3);
  keyLight.position.set(3, 5, 4);
  scene.add(keyLight);
  const fillLight = new DirectionalLight(0xb9dcff, 1.5);
  fillLight.position.set(-4, 2, -3);
  scene.add(fillLight);

  let width = 0;
  let height = 0;
  function render() {
    if (width && height) renderer.render(scene, camera);
  }

  function fit(direction) {
    const vertical = camera.fov * Math.PI / 360;
    const horizontal = Math.atan(Math.tan(vertical) * camera.aspect);
    const distance = 1.13 / Math.sin(Math.min(vertical, horizontal));
    controls.target.set(0, 0, 0);
    camera.position.copy(direction).multiplyScalar(distance);
    controls.update();
    render();
  }

  function fitCurrentAngle() {
    fit(camera.position.clone().sub(controls.target).normalize());
  }

  const resize = new ResizeObserver(([entry]) => {
    const size = entry.contentRect;
    if (!size.width || !size.height) return;
    width = size.width;
    height = size.height;
    camera.aspect = width / height;
    camera.updateProjectionMatrix();
    renderer.setSize(width, height, false);
    render();
  });
  resize.observe(stage);
  controls.addEventListener('change', render);

  try {
    const object = await loadModel(extension, previewUrl(filename, location.origin));
    scene.add(object);
    setModelColors(object, render);
    controls.enabled = true;
    fit(homeDirection);
    fitButton.disabled = false;
    resetButton.disabled = false;
    status.hidden = true;
    stage.classList.add('ready');
    fitButton.addEventListener('click', fitCurrentAngle);
    resetButton.addEventListener('click', () => fit(homeDirection));
    controls.listenToKeyEvents(canvas);
    canvas.addEventListener('keydown', (event) => {
      switch (event.key.toLowerCase()) {
        case 'f': fitCurrentAngle(); break;
        case 'r': fit(homeDirection); break;
        case '+':
        case '=': controls.dollyIn(1 / 1.2); break;
        case '-': controls.dollyOut(1 / 1.2); break;
        default: return;
      }
      event.preventDefault();
    });
    canvas.addEventListener('webglcontextlost', (event) => {
      event.preventDefault();
      showStatus('3D rendering paused', 'Waiting for WebGL to recover.');
    });
    canvas.addEventListener('webglcontextrestored', () => {
      status.hidden = true;
      render();
    });
  } catch (error) {
    showStatus('Could not preview this model', 'Check that the file is valid and any dependencies are present beside it.');
    console.error(error);
  }
}

start();
