const fs = require('fs');
const maa = require('@maaxyz/maa-node');
const toArrayBuffer = (b) => b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength);

async function ocrFile(file, res, tskr) {
  const img = fs.readFileSync(file);
  const job = tskr.post_recognition('OCR', { threshold: 0.3 }, toArrayBuffer(img));
  await job.wait();
  const td = tskr.task_detail(job.id);
  const node = td && td.nodes && td.nodes[0];
  const nd = tskr.node_detail(node);
  if (!nd || !nd.reco || !nd.reco.detail) return [];
  const det = nd.reco.detail;
  return (det.all || []).map(e => ({ text: String(e.text || '').trim(), box: e.box, score: e.score }));
}

(async () => {
  const res = new maa.Resource();
  res.inference_device = 'CPU';
  await res.post_ocr_model('models/ppocr').wait();
  const tskr = new maa.Tasker();
  tskr.resource = res;
  for (const f of process.argv.slice(2)) {
    const hits = await ocrFile(f, res, tskr);
    console.log(`\n===== ${f} ===== (${hits.length} items)`);
    // 按 y 排序，粗略按行输出
    const sorted = hits.slice().sort((a, b) => a.box[1] - b.box[1] || a.box[0] - b.box[0]);
    for (const h of sorted) {
      const [x, y, w, hh] = h.box;
      console.log(`  (${Math.round(x)},${Math.round(y)} ${Math.round(w)}x${Math.round(hh)}) ${h.text}`);
    }
  }
  process.exit(0);
})().catch(e => { console.error(e); process.exit(1); });
