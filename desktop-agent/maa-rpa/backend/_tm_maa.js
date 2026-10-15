// 诊断 Maa post_image / TemplateMatch 的模板名解析与默认参数。
const maa = require('@maaxyz/maa-node');
const fs = require('node:fs');
const path = require('node:path');

function toArrayBuffer(buf) { return buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength); }

(async () => {
  const templatesDir = path.join(__dirname, 'templates');
  console.log('templatesDir =', templatesDir, 'exists =', fs.existsSync(templatesDir));
  console.log('files =', fs.readdirSync(templatesDir));

  const res = new maa.Resource();
  res.inference_device = 'CPU';
  const imgJob = res.post_image(templatesDir);
  const st = await imgJob.wait();
  console.log('post_image status =', st, '(3000=Succeeded)');
  console.log('res.loaded =', res.loaded);
  console.log('node_list =', JSON.stringify(res.node_list));

  try { console.log('default TemplateMatch param =', JSON.stringify(res.get_default_recognition_param('TemplateMatch'))); } catch (e) { console.log('default param err', e.message); }

  const tskr = new maa.Tasker();
  tskr.resource = res;
  const png = fs.readFileSync(path.join(__dirname, 'data/screenshots/run_mv870042_2_pleq/step45.png'));

  for (const name of ['flux_download_icon', 'flux_download_icon.png', 'templates/flux_download_icon.png', 'templates\\flux_download_icon.png']) {
    const job = tskr.post_recognition('TemplateMatch', { template: [name], threshold: [0.7], method: 5 }, toArrayBuffer(png));
    await job.wait();
    const td = tskr.task_detail(job.id);
    const node = td && td.nodes && td.nodes[0];
    const nd = tskr.node_detail(node);
    const det = nd && nd.reco && nd.reco.detail;
    const best = det && det.best ? { box: Array.from(det.best.box || []), score: det.best.score } : null;
    console.log(`name=${JSON.stringify(name)}  hit=${nd && nd.reco && nd.reco.hit}  best=${JSON.stringify(best)}  filteredN=${det && det.filtered ? det.filtered.length : 0}`);
  }
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });