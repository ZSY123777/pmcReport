import api from './api.js';
import { esc, formatTime, toast } from './util.js';
import { STEP_TYPES } from './steps.js';

const TYPE_META = {};
for (const t of STEP_TYPES) TYPE_META[t.type] = t;

const statusText = { running: '运行中', success: '成功', failed: '失败' };
const statusBadgeText = { running: '⏳ 执行中', success: '✅ 执行成功', failed: '❌ 执行失败' };
const stepStatusText = { running: '执行中', done: '完成', failed: '失败', pending: '未执行' };

let es = null;
let selectedStep = null;      // null = 自动跟随（最新 / 失败步骤）
let expanded = new Set();     // 左树已展开的步骤 index（文件目录式展开）
let current = null;           // 当前渲染上下文 { run, el }，供树点击回调复用

const pad = (n) => String(n).padStart(2, '0');
const typeIcon = (type) => (TYPE_META[type] && TYPE_META[type].icon) || '📄';
const typeLabel = (type) => (TYPE_META[type] && TYPE_META[type].label) || type;
const shortTime = (iso) => { const d = new Date(iso); return Number.isNaN(d.getTime()) ? '—' : d.toLocaleTimeString('zh-CN', { hour12: false }); };

export async function mountRun(el) {
  if (es) { es.close(); es = null; }
  selectedStep = null;
  expanded = new Set();
  current = null;

  el.innerHTML = `
    <div class="view-head"><h2>执行中心</h2><p>选择任务运行；左侧为步骤目录，点击任一步骤在右侧查看截图、识别信息与小步骤</p></div>
    <div class="run-bar">
      <select id="run-task"></select>
      <input id="run-command-id" placeholder="指令 ID（可选，如 OUTTH-EXPORT-001）" style="padding:9px 12px;border:1px solid var(--border);border-radius:8px;font-size:13px;min-width:220px;">
      <button class="btn primary" id="run-start">▶ 运行任务</button>
      <span class="badge" id="run-status" style="display:none"></span>
    </div>

    <div class="run-workspace">
      <aside class="panel run-steps-panel">
        <div class="run-steps-head"><h3>📁 步骤目录</h3><span class="muted" id="run-step-summary"></span></div>
        <div class="step-tree" id="run-step-tree"><div class="empty">尚未运行任务</div></div>
      </aside>
      <section class="panel run-detail-panel">
        <div id="run-detail"><div class="empty">点击左侧步骤，查看截图 / 识别信息 / 小步骤</div></div>
      </section>
    </div>

    <section class="panel" style="margin-top:20px;"><h3>⬇ 下载暂存文件</h3><div id="run-staged" class="staged"></div></section>
    <section class="panel">
      <h3>最近运行</h3>
      <table><thead><tr><th>开始时间</th><th>任务</th><th>业务类型</th><th>状态</th><th>耗时</th><th>截图</th><th></th></tr></thead>
      <tbody id="run-history"></tbody></table>
    </section>
  `;

  el.querySelector('#run-step-tree').addEventListener('click', (e) => {
    if (!current) return;
    const node = e.target.closest('.step-node');
    if (!node) return;
    const index = Number(node.dataset.step);
    const act = e.target.dataset && e.target.dataset.act;
    if (act === 'toggle') {
      if (expanded.has(index)) expanded.delete(index); else expanded.add(index);
    } else if (!expanded.has(index)) {
      expanded.add(index);
    }
    selectedStep = index;
    renderRun(current.run, current.el);
  });

  const tasks = await api('/api/tasks');
  const select = el.querySelector('#run-task');
  select.innerHTML = tasks.map((t) => `<option value="${t.id}">${esc(t.name)}</option>`).join('');

  const pending = window.RPA && window.RPA.takePendingTask && window.RPA.takePendingTask();
  if (pending && tasks.some((t) => t.id === pending)) select.value = pending;

  el.querySelector('#run-start').addEventListener('click', () => {
    const commandId = el.querySelector('#run-command-id').value.trim() || null;
    startRun(select.value, commandId, el);
  });
  await loadHistory(el);
}

async function startRun(taskId, commandId, el) {
  const statusEl = el.querySelector('#run-status');
  statusEl.style.display = '';
  statusEl.textContent = '启动中…';
  statusEl.className = 'badge running';
  el.querySelector('#run-step-tree').innerHTML = '<div class="empty">任务启动中…</div>';
  el.querySelector('#run-detail').innerHTML = '<div class="empty">任务启动中…</div>';
  el.querySelector('#run-staged').innerHTML = '<div class="empty">暂无暂存文件</div>';
  try {
    const run = await api('/api/tasks/' + taskId + '/run', { method: 'POST', body: { commandId } });
    openStream(run, el);
  } catch (e) {
    statusEl.textContent = '启动失败';
    statusEl.className = 'badge failed';
    toast(e.message, 'error');
  }
}

function openStream(run, el) {
  if (es) es.close();
  selectedStep = null;
  expanded = new Set();
  const state = { run };
  renderRun(state.run, el);

  es = new EventSource('/api/runs/' + run.id + '/stream');
  es.addEventListener('log', (ev) => {
    state.run.logs.push(JSON.parse(ev.data));
    renderRun(state.run, el);
  });
  es.addEventListener('done', (ev) => {
    es.close(); es = null;
    selectedStep = null;
    expanded = new Set();
    renderRun(JSON.parse(ev.data), el);
    loadHistory(el);
  });
}

// ---- 数据归一：分组 + 步骤回退 ----
function deriveStepsFromLogs(logs) {
  const map = new Map();
  for (const l of logs || []) {
    const m = /^\[\s*(\d+)\s*\/\s*\d+\s*\]\s*(.*)$/.exec(l.message || '');
    if (m) map.set(Number(m[1]), { index: Number(m[1]), id: null, type: null, title: m[2] || ('步骤 ' + m[1]) });
  }
  return Array.from(map.values()).sort((a, b) => a.index - b.index);
}

function groupLogs(logs) {
  const byStep = new Map();
  const global = [];
  let curHeader = 0;
  for (const l of logs || []) {
    const m = /^\[\s*(\d+)\s*\/\s*\d+\s*\]/.exec(l.message || '');
    if (m) curHeader = Number(m[1]);
    if (l.step === 0) { global.push(l); continue; }
    const s = typeof l.step === 'number' ? l.step : curHeader; // 兼容旧日志：归属到最近的步骤头
    if (!s) { global.push(l); continue; }
    if (!byStep.has(s)) byStep.set(s, []);
    byStep.get(s).push(l);
  }
  return { byStep, global };
}

function groupByStep(arr) {
  const m = new Map();
  for (const x of arr || []) {
    const k = x.stepIndex;
    if (k == null) continue;
    if (!m.has(k)) m.set(k, []);
    m.get(k).push(x);
  }
  return m;
}

function subLogs(logs) {
  return (logs || []).filter((l) => !/^\[\s*\d+\s*\/\s*\d+\s*\]/.test(l.message || ''));
}

function stepStatus(index, logs, run, failStep, lastWithLog) {
  if ((logs || []).some((l) => l.level === 'error')) return 'failed';
  if (run.status === 'failed' && failStep === index) return 'failed';
  if (run.status === 'running' && index === (lastWithLog || 0)) return 'running';
  if ((logs || []).length) return 'done';
  return 'pending';
}

// ---- 总渲染 ----
function renderRun(run, el) {
  current = { run, el };
  const steps = run.steps && run.steps.length ? run.steps : deriveStepsFromLogs(run.logs || []);
  const { byStep } = groupLogs(run.logs || []);
  const shotsByStep = groupByStep(run.screenshots || []);
  const stagedByStep = groupByStep(run.staged || []);

  const lastWithLog = steps.reduce((m, s) => Math.max(m, byStep.has(s.index) ? s.index : 0), 0);
  const failStep = run.status === 'failed' ? (lastWithLog || (steps[0] && steps[0].index)) : null;
  const defaultStep = failStep || lastWithLog || (steps[0] && steps[0].index) || null;
  const sel = selectedStep != null ? selectedStep : defaultStep;

  const st = el.querySelector('#run-status');
  if (run.status) {
    st.style.display = '';
    st.textContent = statusBadgeText[run.status] || run.status;
    st.className = 'badge ' + run.status;
  }
  el.querySelector('#run-step-summary').textContent =
    `${steps.length} 步 · ${byStep.size} 已执行 · ${(run.screenshots || []).length} 截图`;

  renderTree(el.querySelector('#run-step-tree'), { steps, byStep, shotsByStep, run, failStep, lastWithLog, sel });

  const step = steps.find((s) => s.index === sel) || null;
  renderDetail(el.querySelector('#run-detail'), {
    step,
    total: steps.length,
    logs: byStep.get(sel) || [],
    shots: shotsByStep.get(sel) || [],
    staged: stagedByStep.get(sel) || [],
    status: step ? stepStatus(sel, byStep.get(sel) || [], run, failStep, lastWithLog) : 'pending',
  });

  renderStaged(el.querySelector('#run-staged'), run.staged || []);
}

// ---- 步骤树（文件目录式） ----
function renderTree(container, ctx) {
  const { steps, byStep, shotsByStep, run, failStep, lastWithLog, sel } = ctx;
  if (!steps.length) { container.innerHTML = '<div class="empty">暂无步骤</div>'; return; }
  container.innerHTML = steps.map((s) => {
    const logs = byStep.get(s.index) || [];
    const shots = shotsByStep.get(s.index) || [];
    const status = stepStatus(s.index, logs, run, failStep, lastWithLog);
    const isExp = expanded.has(s.index);
    const subs = subLogs(logs);
    const children = isExp && (subs.length || shots.length)
      ? `<div class="step-children">
          ${subs.map((l) => `<div class="sub-log ${l.level || 'info'}"><span class="t">${shortTime(l.time)}</span>${esc(l.message || '')}</div>`).join('')}
          ${shots.map((sh) => `<div class="sub-shot" title="已在右侧展示原图"><img src="/${esc(sh.path)}" alt="${esc(sh.name || '')}" loading="lazy"><span>${esc(sh.name || '')}</span></div>`).join('')}
        </div>`
      : '';
    return `
      <div class="step-node ${status}${s.index === sel ? ' selected' : ''}" data-step="${s.index}">
        <div class="step-row">
          <span class="caret" data-act="toggle">${isExp ? '▾' : '▸'}</span>
          <span class="step-idx">${pad(s.index)}</span>
          <span class="step-icon">${typeIcon(s.type)}</span>
          <span class="step-name" title="${esc(s.title)}">${esc(s.title)}</span>
          <span class="step-meta">
            ${shots.length ? `<span class="shot-pill">📷${shots.length}</span>` : ''}
            ${subs.length ? `<span class="pill">${subs.length}</span>` : ''}
            <i class="dot ${status}"></i>
          </span>
        </div>
        ${children}
      </div>`;
  }).join('');
}

// ---- 步骤详情 ----
function renderDetail(container, { step, total, logs, shots, staged, status }) {
  if (!step) { container.innerHTML = '<div class="empty">点击左侧步骤，查看截图 / 识别信息 / 小步骤</div>'; return; }
  const subs = subLogs(logs);
  const badgeCls = { done: 'success', failed: 'failed', running: 'running', pending: '' }[status] || '';
  container.innerHTML = `
    <div class="detail-head">
      <div class="detail-kicker">${esc(typeLabel(step.type))} · 步骤 ${pad(step.index)}/${pad(total)}</div>
      <div class="detail-title-row">
        <h3>${esc(step.title || ('步骤 ' + step.index))}</h3>
        <span class="badge ${badgeCls}">${stepStatusText[status] || status}</span>
      </div>
      ${configChips(step)}
    </div>
    <div class="detail-body">
      ${shots.map((sh) => shotDetailHTML(sh)).join('')}
      ${staged.map((st) => stagedDetailHTML(st)).join('')}
      ${subs.length ? `
        <div class="detail-block">
          <h4>小步骤 / 执行日志 <span class="muted">(${subs.length})</span></h4>
          <div class="sub-logs">${subs.map((l) => `<div class="sub-log ${l.level || 'info'}"><span class="t">${shortTime(l.time)}</span>${esc(l.message || '')}</div>`).join('')}</div>
        </div>` : ''}
      ${!shots.length && !staged.length && !subs.length ? '<div class="empty">此步骤暂无输出</div>' : ''}
    </div>`;
}

function configChips(step) {
  const c = step.config || {};
  const omit = ['name'];
  const entries = Object.entries(c).filter(([k, v]) => v !== '' && v !== false && v !== 0 && v != null && !omit.includes(k));
  if (!entries.length) return '';
  return `<div class="chips">${entries.map(([k, v]) =>
    `<span class="chip"><b>${esc(k)}</b> ${esc(String(Array.isArray(v) ? v.join(', ') : v))}</span>`).join('')}</div>`;
}

function shotDetailHTML(sh) {
  const r = sh.recognized || {};
  const hasRec = r && (r.url || r.title || (r.dialogs && r.dialogs.length) || r.text);
  return `
    <div class="detail-block">
      <h4>🖼 截图 <span class="muted">${esc(sh.name || '')}</span></h4>
      <div class="shot-view">
        <img src="/${esc(sh.path)}" alt="${esc(sh.name || '')}" loading="lazy">
        <div class="shot-bar"><a class="btn sm primary" href="/${esc(sh.path)}" target="_blank" rel="noopener">🔍 查看原图</a></div>
      </div>
      ${hasRec ? recognizedHTML(r) : ''}
    </div>`;
}

function recognizedHTML(r) {
  const dialogs = r.dialogs || [];
  return `
    <div class="recognized">
      <h4>🔎 识别信息</h4>
      ${r.url ? `<div class="rec-row"><span class="rec-k">URL</span><span class="rec-v"><a href="${esc(r.url)}" target="_blank" rel="noopener">${esc(r.url)}</a></span></div>` : ''}
      ${r.title ? `<div class="rec-row"><span class="rec-k">页面标题</span><span class="rec-v">${esc(r.title)}</span></div>` : ''}
      ${dialogs.length ? `
        <div class="rec-row"><span class="rec-k">弹窗 (${dialogs.length})</span>
          <div class="rec-dialogs">${dialogs.map((d) => `
            <div class="rec-dialog">
              <div class="rec-dialog-title">${esc(d.title || '(无标题)')}</div>
              <div class="rec-dialog-text">${esc(d.text || '')}</div>
            </div>`).join('')}</div>
        </div>` : ''}
      ${r.text ? `<details class="rec-body"><summary>正文文本（${String(r.text).length} 字）</summary><div class="rec-text">${esc(r.text)}</div></details>` : ''}
      ${!r.url && !r.title && !dialogs.length && !r.text ? '<div class="empty">截图时未采集到可识别文本</div>' : ''}
    </div>`;
}

function stagedDetailHTML(s) {
  return `
    <div class="detail-block">
      <h4>📄 暂存文件${s.reused ? ' <span class="badge success">复用</span>' : ''}</h4>
      <div class="staged-item"><span>${esc(s.name || '')}</span><a class="btn sm primary" href="/${esc(s.path)}" download>下载</a></div>
    </div>`;
}

function renderStaged(el, staged) {
  if (!staged || !staged.length) { el.innerHTML = '<div class="empty">暂无暂存文件</div>'; return; }
  el.innerHTML = staged.map((s) => `
    <div class="staged-item">
      <span>📄 ${esc(s.name)}${s.reused ? ' <span class="badge success">复用</span>' : ''}</span>
      <a class="btn sm primary" href="/${esc(s.path)}" download>下载</a>
    </div>`).join('');
}

function duration(r) {
  if (!r.startedAt) return '—';
  const end = r.finishedAt ? new Date(r.finishedAt) : new Date();
  const ms = end - new Date(r.startedAt);
  if (ms < 1000) return ms + 'ms';
  return (ms / 1000).toFixed(1) + 's';
}

async function loadHistory(el) {
  const tbody = el.querySelector('#run-history');
  let runs;
  try { runs = await api('/api/runs?limit=50'); } catch { return; }
  tbody.innerHTML = runs.map((r) => `
    <tr data-run-id="${r.id}" class="clickable">
      <td>${formatTime(r.startedAt)}</td>
      <td>${esc(r.taskName)}</td>
      <td>${r.businessType ? `<span class="badge running">${esc(r.businessType)}</span>` : '—'}</td>
      <td><span class="badge ${r.status}">${statusText[r.status] || r.status}</span></td>
      <td>${duration(r)}</td>
      <td>${(r.screenshots || []).length} 张</td>
      <td><button class="btn sm" data-act="view">查看</button></td>
    </tr>`).join('');

  tbody.querySelectorAll('tr').forEach((tr) => tr.addEventListener('click', () => {
    loadRunDetail(tr.dataset.runId, el);
  }));
}

async function loadRunDetail(runId, el) {
  const run = await api('/api/runs/' + runId);
  selectedStep = null;
  expanded = new Set();
  renderRun(run, el);
  if (run.status === 'running') openStream(run, el);
}