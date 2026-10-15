// 轮询 runs/:id，进度变化时输出一行；终态退出。
const runId = process.argv[2];
const url = `http://localhost:3000/api/runs/${runId}`;
let last = '';
async function tick() {
  let r;
  try { r = await (await fetch(url)).json(); } catch (e) { console.log('poll-err ' + e.message); return false; }
  const logs = r.logs || [];
  const mx = logs.reduce((a, b) => Math.max(a, b.step || 0), 0);
  const total = (r.steps || []).length;
  const st = r.status;
  const ls = logs[logs.length - 1];
  const msg = ls ? String(ls.message || '').slice(0, 70) : '';
  const line = `${st} | step ${mx}/${total}` + (st !== 'running' && r.error ? ` | ERR ${r.error}` : '') + ` | ${msg}`;
  if (line !== last) { console.log(line); last = line; }
  return st !== 'running';
}
(async () => {
  while (true) { if (await tick()) break; await new Promise((res) => setTimeout(res, 15000)); }
})();
