// 轮询一个 run 的日志，打印新增日志行，run 结束时退出。用法：node _mon_run.js <runId>
const runId = process.argv[2];
if (!runId) { console.error('usage: node _mon_run.js <runId>'); process.exit(2); }
const base = 'http://localhost:3000/api/runs/' + runId;
let seen = 0;

const key = /\[\d+\/\d+\]|下载面板行数|行文本|目标 <|已合成点击|未定位到下载图标|点击探针|Maa 真实点击|坐标兜底|下载超时|执行失败|staged|✓ 下载|传输完成|错误|error|失败/i;

(async () => {
  const deadline = Date.now() + 25 * 60 * 1000;
  while (Date.now() < deadline) {
    let r;
    try { r = await (await fetch(base)).json(); } catch (e) { console.log('(fetch err, retrying)'); await new Promise(s => setTimeout(s, 5000)); continue; }
    const logs = r.logs || [];
    for (let i = seen; i < logs.length; i++) {
      const l = logs[i];
      const msg = String(l.message || '');
      if (key.test(msg)) {
        const st = l.step != null && l.step !== 0 ? `[s${l.step}] ` : '';
        console.log(`${st}${msg}`);
      }
    }
    seen = logs.length;
    if (r.status !== 'running') {
      console.log(`=== RUN ${r.status} === error=${r.error || '-'} staged=${JSON.stringify((r.staged || []).map(s => s.name))}`);
      process.exit(0);
    }
    await new Promise(s => setTimeout(s, 20000));
  }
  console.log('=== MONITOR TIMEOUT (run still running after 25min) ===');
  process.exit(0);
})();