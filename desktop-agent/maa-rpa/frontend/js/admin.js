import api from './api.js';
import { esc, formatTime, toast } from './util.js';

const statusText = { running: '运行中', success: '成功', failed: '失败' };

export async function mountAdmin(el) {
  el.innerHTML = `
    <div class="view-head"><h2>管理台</h2><p>平台运行概览 · 凭据 · 暂存 · 指令下发</p></div>
    <div class="admin-root">
      <div class="stats" id="stats"></div>
      <div class="admin-grid">
        <section class="panel"><h3>任务列表</h3><div id="admin-tasks"></div></section>
        <section class="panel"><h3>最近运行</h3><table>
          <thead><tr><th>时间</th><th>任务</th><th>状态</th></tr></thead><tbody id="admin-runs"></tbody></table></section>
      </div>

      <section class="panel">
        <h3>🧾 指令下发（等价 poi-service dispatch）</h3>
        <div class="run-bar" style="margin:0;box-shadow:none;border:0;padding:0;">
          <select id="dispatch-bt"></select>
          <input id="dispatch-cid" placeholder="指令 ID，如 OUTTH-EXPORT-001" style="padding:9px 12px;border:1px solid var(--border);border-radius:8px;font-size:13px;min-width:240px;">
          <button class="btn primary" id="dispatch-go">下发</button>
          <span id="dispatch-result" class="badge" style="display:none"></span>
        </div>
      </section>

      <section class="panel">
        <h3>🔐 凭据配置（密文存本地，不落明文日志）</h3>
        <div id="admin-credentials"></div>
      </section>

      <section class="panel">
        <h3>📦 暂存文件（供 poi-service 推飞书）</h3>
        <div id="admin-staging"></div>
      </section>

      <section class="panel"><h3>🖼 截图库</h3><div class="shots" id="admin-shots"></div></section>
    </div>
  `;

  const [stats, tasks, runs, creds, stagingFiles] = await Promise.all([
    api('/api/stats'), api('/api/tasks'), api('/api/runs?limit=30'),
    api('/api/credentials'), api('/api/staging'),
  ]);
  renderStats(el, stats);
  renderTasks(el, tasks);
  renderRuns(el, runs);
  renderCredentials(el, creds);
  renderStaging(el, stagingFiles);
  renderDispatch(el, stats.businessTypes || []);

  const shots = runs.flatMap((r) => (r.screenshots || []).map((s) => ({ ...s, runName: r.taskName }))).slice(0, 24);
  renderShots(el, shots);
}

function renderStats(el, s) {
  const items = [
    { label: '任务总数', value: s.tasks, cls: '' },
    { label: '累计运行', value: s.runs, cls: '' },
    { label: '成功', value: s.success, cls: 'green' },
    { label: '失败', value: s.failed, cls: 'red' },
    { label: '成功率', value: s.successRate + '%', cls: 'blue' },
  ];
  el.querySelector('#stats').innerHTML = items.map((i) => `
    <div class="stat"><div class="stat-label">${i.label}</div><div class="stat-value ${i.cls}">${i.value}</div></div>`).join('');
}

function renderTasks(el, tasks) {
  const box = el.querySelector('#admin-tasks');
  if (!tasks.length) { box.innerHTML = '<div class="empty">暂无任务</div>'; return; }
  box.innerHTML = tasks.map((t) => `
    <div class="admin-task-item">
      <span>${esc(t.name)}${t.businessType ? ` <span class="badge running">${esc(t.businessType)}</span>` : ''}</span>
      <span style="color:var(--muted)">${(t.steps || []).length} 步</span>
    </div>`).join('');
}

function renderRuns(el, runs) {
  const tbody = el.querySelector('#admin-runs');
  if (!runs.length) { tbody.innerHTML = '<tr><td colspan="3" class="empty">暂无运行记录</td></tr>'; return; }
  tbody.innerHTML = runs.map((r) => `
    <tr><td>${formatTime(r.startedAt)}</td><td>${esc(r.taskName)}</td>
    <td><span class="badge ${r.status}">${statusText[r.status] || r.status}</span></td></tr>`).join('');
}

function renderCredentials(el, creds) {
  const box = el.querySelector('#admin-credentials');
  if (!creds.ids.length) { box.innerHTML = '<div class="empty">暂无需配置的凭据</div>'; return; }
  box.innerHTML = creds.ids.map((c) => `
    <div class="cred-row" data-id="${esc(c.id)}">
      <span class="cred-id">${esc(c.id)}</span>
      <span class="badge ${c.configured ? 'success' : 'failed'}">${c.configured ? '已配置(' + (c.source || '') + ')' : '未配置'}</span>
      <input type="password" placeholder="输入密文后保存" autocomplete="new-password">
      <button class="btn sm">保存</button>
    </div>`).join('');
  box.querySelectorAll('.cred-row').forEach((row) => {
    row.querySelector('button').addEventListener('click', async () => {
      const id = row.dataset.id;
      const secret = row.querySelector('input').value;
      if (!secret) { toast('请输入密文', 'error'); return; }
      try {
        await api('/api/credentials/' + id, { method: 'PUT', body: { secret } });
        row.querySelector('input').value = '';
        toast('已保存凭据 ' + id);
      } catch (e) { toast(e.message, 'error'); }
    });
  });
}

function renderStaging(el, files) {
  const box = el.querySelector('#admin-staging');
  if (!files.length) { box.innerHTML = '<div class="empty">暂无暂存文件</div>'; return; }
  box.innerHTML = files.map((f) => `
    <div class="staged-item">
      <span>📄 ${esc(f.name)} <span style="color:var(--muted);font-size:12px">(${(f.size / 1024).toFixed(1)} KB)</span></span>
      <a class="btn sm primary" href="/${esc(f.path)}" download>下载</a>
    </div>`).join('');
}

function renderDispatch(el, businessTypes) {
  const sel = el.querySelector('#dispatch-bt');
  sel.innerHTML = businessTypes.map((bt) => `<option value="${esc(bt)}">${esc(bt)}</option>`).join('');
  el.querySelector('#dispatch-go').addEventListener('click', async () => {
    const bt = sel.value;
    const cid = el.querySelector('#dispatch-cid').value.trim() || null;
    const result = el.querySelector('#dispatch-result');
    result.style.display = '';
    result.textContent = '下发中…';
    result.className = 'badge running';
    try {
      const r = await api('/api/agent/commands/dispatch' + (cid ? '?commandId=' + encodeURIComponent(cid) + '&businessType=' + encodeURIComponent(bt) : '?businessType=' + encodeURIComponent(bt)), { method: 'POST' });
      result.textContent = (r.reused ? '复用成功 ' : '已下发 ') + r.id;
      result.className = 'badge success';
      toast('指令已下发，去「执行中心」查看实时日志');
    } catch (e) {
      result.textContent = '下发失败';
      result.className = 'badge failed';
      toast(e.message, 'error');
    }
  });
}

function renderShots(el, shots) {
  const box = el.querySelector('#admin-shots');
  if (!shots.length) { box.innerHTML = '<div class="empty">暂无截图</div>'; return; }
  box.innerHTML = shots.map((s) => `
    <figure class="shot">
      <img src="/${esc(s.path)}" alt="${esc(s.name || '')}" loading="lazy">
      <figcaption>${esc(s.runName)} · ${esc(s.name || '')}</figcaption>
    </figure>`).join('');
  box.querySelectorAll('.shot img').forEach((img) => img.addEventListener('click', () => {
    const a = document.createElement('a'); a.href = img.src; a.target = '_blank'; a.click();
  }));
}