const fs = require('fs');
const maa = require('@maaxyz/maa-node');
const toArrayBuffer = (b) => b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength);
const { pngInfo } = require('./maaEngine');

(async () => {
  const [tplName, shotPath] = process.argv.slice(2); // tplName with .png
  const res = new maa.Resource();
  res.inference_device = 'CPU';
  await res.post_image('templates').wait();
  const tskr = new maa.Tasker();
  tskr.resource = res;
  const img = fs.readFileSync(shotPath);
  const job = tskr.post_recognition('TemplateMatch', { template: [tplName], threshold: [0.6], method: 5 }, toArrayBuffer(img));
  await job.wait();
  const td = tskr.task_detail(job.id);
  const node = td && td.nodes && td.nodes[0];
  const nd = tskr.node_detail(node);
  if (!nd || !nd.reco || !nd.reco.detail) { console.log('no result'); process.exit(0); }
  const det = nd.reco.detail;
  const hits = [...(det.all||[]), ...(det.filtered||[])].map(e => ({box:e.box, score:e.score}));
  console.log('template file:', tplName, 'size:', JSON.stringify(pngInfo(fs.readFileSync('templates/'+tplName))));
  console.log('hits:', JSON.stringify(hits));
  if (det.best) console.log('best:', JSON.stringify(det.best));
  process.exit(0);
})().catch(e => { console.error(e); process.exit(1); });
