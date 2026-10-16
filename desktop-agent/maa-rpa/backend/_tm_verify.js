// 验证 det.all 里是否有下载图标的高分匹配（max-score 方案的前置校验）。
const maa = require('@maaxyz/maa-node');
const fs = require('node:fs');
const path = require('node:path');
const toArrayBuffer = (b) => b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength);

(async () => {
  const res = new maa.Resource();
  res.inference_device = 'CPU';
  await res.post_image(path.join(__dirname, 'templates')).wait();
  const tskr = new maa.Tasker();
  tskr.resource = res;
  const img = fs.readFileSync(path.join(__dirname, 'data/screenshots/run_mv888jb7_2_h1qd/step44.png'));
  const job = tskr.post_recognition('TemplateMatch', { template: ['flux_download_icon.png'], threshold: [0.5], method: 5 }, toArrayBuffer(img));
  await job.wait();
  const td = tskr.task_detail(job.id);
  const node = td && td.nodes && td.nodes[0];
  const nd = tskr.node_detail(node);
  const det = nd.reco.detail;
  const all = (det.all || []).map(e => ({ box: e.box, score: e.score }));
  all.sort((a, b) => b.score - a.score);
  console.log('all top10:', JSON.stringify(all.slice(0, 10)));
  console.log('filtered:', JSON.stringify((det.filtered || []).map(e => ({ box: e.box, score: e.score }))));
  console.log('best:', JSON.stringify(det.best ? { box: det.best.box, score: det.best.score } : null));
  const inRegion = all.filter(h => h.box[0] > 1000 && h.box[0] < 1240 && h.box[1] > 350 && h.box[1] < 650);
  console.log('in-region (max first):', JSON.stringify(inRegion.slice(0, 5)));
  process.exit(0);
})().catch(e => { console.error(e); process.exit(1); });