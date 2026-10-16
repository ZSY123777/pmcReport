import { mountDesigner } from './designer.js';
import { mountRun } from './run.js';
import { mountAdmin } from './admin.js';

const routers = { designer: mountDesigner, run: mountRun, admin: mountAdmin };

let pendingTaskId = null;

window.RPA = {
  run(taskId) { pendingTaskId = taskId; switchView('run'); },
  takePendingTask() { const id = pendingTaskId; pendingTaskId = null; return id; },
};

document.querySelectorAll('.nav-item').forEach((btn) => {
  btn.addEventListener('click', () => switchView(btn.dataset.view));
});

async function switchView(name) {
  document.querySelectorAll('.nav-item').forEach((b) => b.classList.toggle('active', b.dataset.view === name));
  document.querySelectorAll('.view').forEach((v) => { v.hidden = v.id !== 'view-' + name; });
  await routers[name](document.getElementById('view-' + name));
}

async function checkHealth() {
  const el = document.getElementById('health');
  try {
    const r = await fetch('/api/health');
    const j = await r.json();
    el.textContent = '服务：运行中';
    el.classList.add('ok');
  } catch {
    el.textContent = '服务：离线';
    el.classList.remove('ok');
  }
}

checkHealth();
setInterval(checkHealth, 30000);
switchView('designer');