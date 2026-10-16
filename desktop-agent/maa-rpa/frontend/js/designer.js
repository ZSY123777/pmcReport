import api from './api.js';
import { esc, toast } from './util.js';
import { STEP_TYPES, defaultConfig, stepSummary } from './steps.js';

const state = { tasks: [], selectedId: null };
let rootEl = null;

export async function mountDesigner(el) {
  rootEl = el;
  el.innerHTML = `
    <div class="view-head">
      <h2>任务配置</h2>
      <p>低代码搭建自动化流程：添加步骤 → 配置参数 → 保存 → 去执行中心运行</p>
    </div>
    <div class="designer">
      <aside class="task-list-panel">
        <div class="panel-head">
          <h3 style="margin:0">任务列表</h3>
          <button class="btn sm primary" id="task-new">+ 新建</button>
        </div>
        <div class="task-list" id="task-list"></div>
      </aside>
      <section class="editor" id="editor"></section>
    </div>
  `;

  el.querySelector('#task-new').addEventListener('click', onCreateTask);
  el.querySelector('#task-list').addEventListener('click', onTaskListClick);
  el.querySelector('#editor').addEventListener('click', onEditorClick);
  el.querySelector('#editor').addEventListener('input', onEditorInput);

  await loadTasks();
}

async function loadTasks() {
  try {
    state.tasks = await api('/api/tasks');
  } catch (e) {
    toast(e.message, 'error');
    state.tasks = [];
  }
  if (!state.selectedId && state.tasks.length) state.selectedId = state.tasks[0].id;
  if (state.selectedId && !state.tasks.some((t) => t.id === state.selectedId)) state.selectedId = state.tasks[0]?.id || null;
  renderTaskList();
  renderEditor();
}

function currentTask() {
  return state.tasks.find((t) => t.id === state.selectedId) || null;
}

function renderTaskList() {
  const list = rootEl.querySelector('#task-list');
  if (!state.tasks.length) {
    list.innerHTML = '<div class="empty">暂无任务，点击“+ 新建”创建</div>';
    return;
  }
  list.innerHTML = state.tasks.map((t) => `
    <div class="task-item ${t.id === state.selectedId ? 'active' : ''}" data-id="${t.id}">
      <div class="task-item-main">
        <div class="task-item-name">${esc(t.name)}</div>
        <div class="task-item-meta">${(t.steps || []).length} 个步骤</div>
      </div>
      <div class="task-item-actions">
        <button class="icon-btn" data-act="run" title="去运行">▶</button>
        <button class="icon-btn danger" data-act="del" title="删除">✕</button>
      </div>
    </div>`).join('');
}

async function onTaskListClick(e) {
  const item = e.target.closest('.task-item');
  if (!item) return;
  const act = e.target.closest('[data-act]');
  const id = item.dataset.id;

  if (act && act.dataset.act === 'run') {
    window.RPA && window.RPA.run(id);
    return;
  }
  if (act && act.dataset.act === 'del') {
    if (!confirm('确定删除该任务？')) return;
    try {
      await api('/api/tasks/' + id, { method: 'DELETE' });
      toast('已删除');
      if (state.selectedId === id) state.selectedId = null;
      await loadTasks();
    } catch (err) { toast(err.message, 'error'); }
    return;
  }
  if (id !== state.selectedId) {
    state.selectedId = id;
    renderTaskList();
    renderEditor();
  }
}

async function onCreateTask() {
  try {
    const t = await api('/api/tasks', { method: 'POST', body: { name: '新任务', description: '', steps: [] } });
    state.selectedId = t.id;
    await loadTasks();
    toast('已创建新任务，请添加步骤');
  } catch (e) { toast(e.message, 'error'); }
}

function renderEditor() {
  const editor = rootEl.querySelector('#editor');
  const t = currentTask();
  if (!t) {
    editor.innerHTML = '<div class="empty">请选择或新建一个任务</div>';
    return;
  }
  editor.innerHTML = `
    <input class="task-name-input" id="t-name" value="${esc(t.name)}" placeholder="任务名称">
    <textarea class="task-desc" id="t-desc" placeholder="任务描述（可选）">${esc(t.description || '')}</textarea>
    <div class="task-opts">
      <label class="opt-row"><input type="checkbox" id="t-shot-every" ${t.screenshotEveryStep ? 'checked' : ''}> 每步自动截图（每一步执行完都截图并记录识别信息，便于逐步骤回看）</label>
    </div>
    <div class="steps" id="steps">${renderSteps(t)}</div>
    <div class="add-step">
      <span class="add-step-label">＋ 添加步骤：</span>
      ${STEP_TYPES.map((s) => `<button class="btn sm step-add" data-type="${s.type}">${s.icon} ${s.label}</button>`).join('')}
    </div>
    <div class="editor-foot">
      <span class="hint">💡 用 CSS 选择器定位元素；输入内容支持 {{变量}} 引用「提取文本」结果</span>
      <button class="btn primary" data-act="save">💾 保存任务</button>
    </div>
  `;
}

function renderSteps(t) {
  if (!t.steps || !t.steps.length) return '<div class="empty">还没有步骤，点击下方按钮添加</div>';
  return t.steps.map((s, i) => {
    const meta = STEP_TYPES.find((x) => x.type === s.type);
    return `
      <div class="step-card" data-id="${s.id}">
        <div class="step-head">
          <span class="step-index">${i + 1}</span>
          <span class="step-icon">${meta ? meta.icon : '❓'}</span>
          <span class="step-label">${meta ? meta.label : esc(s.type)}</span>
          <span class="step-summary">${esc(stepSummary(s))}</span>
          <div class="step-actions">
            <button class="icon-btn" data-act="up" ${i === 0 ? 'disabled' : ''}>↑</button>
            <button class="icon-btn" data-act="down" ${i === t.steps.length - 1 ? 'disabled' : ''}>↓</button>
            <button class="icon-btn danger" data-act="del">✕</button>
          </div>
        </div>
        <div class="step-body">${renderStepFields(s)}</div>
      </div>`;
  }).join('');
}

function renderStepFields(s) {
  const meta = STEP_TYPES.find((x) => x.type === s.type);
  if (!meta) return '';
  return meta.fields.map((f) => {
    const val = s.config[f.key] ?? '';
    if (f.type === 'checkbox') {
      return `<label class="field"><span class="field-label">${f.label}</span>
              <input type="checkbox" data-field="${f.key}" ${val ? 'checked' : ''}></label>`;
    }
    return `<label class="field"><span class="field-label">${f.label}</span>
            <input type="${f.type}" data-field="${f.key}" value="${esc(val)}" placeholder="${esc(f.placeholder || '')}"></label>`;
  }).join('');
}

function refreshSteps() {
  const container = rootEl.querySelector('#steps');
  const t = currentTask();
  if (!container || !t) return;
  container.innerHTML = renderSteps(t);
}

function onEditorClick(e) {
  const addBtn = e.target.closest('.step-add');
  if (addBtn) { addStep(addBtn.dataset.type); return; }

  const card = e.target.closest('.step-card');
  if (!card) return;
  const task = currentTask();
  if (!task) return;

  const actEl = e.target.closest('[data-act]');
  if (!actEl || !card) return;

  const act = actEl.dataset.act;
  const idx = task.steps.findIndex((s) => s.id === card.dataset.id);
  if (idx < 0) return;

  if (act === 'save') { onSave(); return; }
  if (act === 'up') { moveStep(idx, -1); return; }
  if (act === 'down') { moveStep(idx, 1); return; }
  if (act === 'del') {
    task.steps.splice(idx, 1);
    toast('已删除步骤');
    refreshSteps();
  }
}

function onEditorInput(e) {
  const field = e.target.closest('[data-field]');
  if (!field) return;
  const card = e.target.closest('.step-card');
  if (!card) return;
  const task = currentTask();
  if (!task) return;
  const step = task.steps.find((s) => s.id === card.dataset.id);
  if (!step) return;

  if (field.type === 'checkbox') step.config[field.dataset.field] = field.checked;
  else step.config[field.dataset.field] = field.value;

  const sum = card.querySelector('.step-summary');
  if (sum) sum.textContent = stepSummary(step);
}

function addStep(type) {
  const task = currentTask();
  if (!task) return;
  const meta = STEP_TYPES.find((x) => x.type === type);
  if (!meta) return;
  task.steps.push({
    id: 'step_' + Date.now().toString(36) + '_' + Math.random().toString(36).slice(2, 6),
    type,
    name: meta.label,
    config: defaultConfig(meta),
  });
  refreshSteps();
}

function moveStep(idx, dir) {
  const task = currentTask();
  if (!task) return;
  const j = idx + dir;
  if (j < 0 || j >= task.steps.length) return;
  const tmp = task.steps[idx];
  task.steps[idx] = task.steps[j];
  task.steps[j] = tmp;
  refreshSteps();
}

async function onSave() {
  const task = currentTask();
  if (!task) return;
  const nameInput = rootEl.querySelector('#t-name');
  const descInput = rootEl.querySelector('#t-desc');
  const name = nameInput.value.trim();
  if (!name) { toast('任务名称不能为空', 'error'); nameInput.focus(); return; }

  const body = {
    name,
    description: descInput.value.trim(),
    enabled: task.enabled,
    screenshotEveryStep: !!rootEl.querySelector('#t-shot-every').checked,
    steps: task.steps.map((s) => ({ id: s.id, type: s.type, config: s.config })),
  };
  try {
    const saved = await api('/api/tasks/' + task.id, { method: 'PUT', body });
    Object.assign(task, saved);
    task.steps = saved.steps;
    renderTaskList();
    toast('已保存');
  } catch (e) { toast(e.message, 'error'); }
}