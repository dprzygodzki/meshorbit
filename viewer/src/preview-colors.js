import { collectModelColors } from './model-colors.js';

function bindColor(picker, field, initial, apply) {
  function show(value) {
    picker.value = value;
    field.value = value.toUpperCase();
  }

  show(initial);
  picker.addEventListener('input', () => {
    show(picker.value);
    apply(picker.value);
  });
  field.addEventListener('input', () => {
    const digits = field.value.replace(/^#/, '');
    if (!/^[\da-f]{6}$/i.test(digits)) return;
    picker.value = `#${digits.toLowerCase()}`;
    apply(picker.value);
  });
  field.addEventListener('blur', () => show(picker.value));
  field.addEventListener('keydown', (event) => {
    if (event.key === 'Enter') show(picker.value);
  });
  return show;
}

export function setupPreviewColors(stage) {
  const panel = document.querySelector('#preview-colors');
  const resetBackground = panel.querySelector('#reset-background');
  const defaultBackground = getComputedStyle(stage).getPropertyValue('--stage').trim();
  const showBackground = bindColor(
    panel.querySelector('#background-color'),
    panel.querySelector('#background-hex'),
    defaultBackground,
    setBackground,
  );

  function setBackground(value) {
    stage.style.setProperty('--preview-background', value);
    resetBackground.disabled = false;
  }

  panel.querySelectorAll('[data-background-color]').forEach((preset) => {
    preset.addEventListener('click', () => {
      const { backgroundColor } = preset.dataset;
      showBackground(backgroundColor);
      setBackground(backgroundColor);
    });
  });
  resetBackground.addEventListener('click', () => {
    stage.style.removeProperty('--preview-background');
    showBackground(defaultBackground);
    resetBackground.disabled = true;
  });

  const modelSection = panel.querySelector('#model-colors');
  const modelList = panel.querySelector('#model-color-list');
  const resetModel = panel.querySelector('#reset-model-colors');
  let model;
  let renderModel;
  let refreshPending = false;
  let entries;

  function refreshModel() {
    if (refreshPending) return;
    refreshPending = true;
    requestAnimationFrame(() => {
      refreshPending = false;
      renderModel();
    });
  }

  function buildModelColors() {
    if (!model || entries) return;
    entries = collectModelColors(model).map((entry) => {
      const row = document.createElement('div');
      row.className = 'model-color-item';
      const picker = document.createElement('input');
      picker.type = 'color';
      picker.setAttribute('aria-label', `Model color ${entry.color.toUpperCase()}`);
      const field = document.createElement('input');
      field.type = 'text';
      field.maxLength = 7;
      field.spellcheck = false;
      field.autocomplete = 'off';
      field.setAttribute('aria-label', `Hex value for model color ${entry.color.toUpperCase()}`);
      row.append(picker, field);
      modelList.append(row);

      const show = bindColor(picker, field, entry.color, (value) => {
        if (value === entry.color) entry.reset();
        else entry.set(value);
        resetModel.disabled = entries.every((item) => !item.changed());
        refreshModel();
      });
      return {
        changed: () => picker.value !== entry.color,
        reset() {
          entry.reset();
          show(entry.color);
        },
      };
    });
    modelSection.hidden = !entries.length;
  }

  panel.addEventListener('toggle', (event) => {
    if (event.newState === 'open') buildModelColors();
  });
  resetModel.addEventListener('click', () => {
    for (const entry of entries) {
      if (entry.changed()) entry.reset();
    }
    resetModel.disabled = true;
    refreshModel();
  });

  return (object, render) => {
    model = object;
    renderModel = render;
    if (panel.matches(':popover-open')) buildModelColors();
  };
}
