// FLUX 后台下载面板：精确定位「下载」触发元素并点击（CDP Runtime.evaluate 的表达式源码）。
// 以纯 JS 文件形式存在，避免在 maaRunner 里手拼模板字符串转义出错。
// 返回 { panelFound, panelRect, panelHTML, candidates, clicked } 供落盘诊断。
(() => {
  const vis = (el) => {
    if (!el || !el.getBoundingClientRect) return false;
    const r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) return false;
    const st = window.getComputedStyle(el);
    return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) !== 0;
  };
  const txt = (el) => String((el && (el.innerText || el.textContent)) || '');
  const rectOf = (el) => {
    const r = el.getBoundingClientRect();
    return [Math.round(r.left), Math.round(r.top), Math.round(r.width), Math.round(r.height)];
  };

  // 1) 找「后台下载」面板：包含「后台下载」+ 文件名/xlsx 的最小可见容器。
  let panel = null, panelArea = Infinity;
  for (const el of document.querySelectorAll('div, section, li, ul, [class*="download"], [class*="Download"], [class*="progress"], [class*="panel"], [class*="popover"], [class*="popup"], [class*="float"], [class*="toast"], [class*="dialog"], [class*="message"]')) {
    if (!vis(el)) continue;
    const t = txt(el);
    if (!/后台下载/.test(t)) continue;
    if (!/\.xlsx|材料库存/.test(t)) continue;
    const r = el.getBoundingClientRect();
    const a = r.width * r.height;
    if (a > 0 && a < panelArea) { panelArea = a; panel = el; }
  }

  const isDownloadEl = (b) => {
    const bt = String(b.innerText || b.textContent || b.getAttribute('title') || '').replace(/\s+/g, '');
    const cls = (b.className || '').toString().toLowerCase();
    return bt === '下载' || /download|下载/.test(cls) || /download/.test(bt.toLowerCase());
  };

  const candidates = [];
  let target = null;

  if (panel) {
    // 2) 收集面板内所有疑似「下载」触发元素（含其 rect / 层级信息）。
    for (const b of panel.querySelectorAll('button, a, span, i, [class*="download"], [class*="Download"]')) {
      if (!vis(b)) continue;
      if (!isDownloadEl(b)) continue;
      candidates.push({
        tag: b.tagName, cls: (b.className || '').toString().slice(0, 60),
        title: (b.getAttribute('title') || '').slice(0, 20), text: txt(b).replace(/\s+/g, '').slice(0, 20),
        rect: rectOf(b), parentTag: b.parentElement ? b.parentElement.tagName : null,
        onclick: !!b.getAttribute('onclick'), cursor: window.getComputedStyle(b).cursor,
      });
    }

    // 3) 选目标：优先含「下载」文本/中文 class，其次最后一个 download 元素。
    //    不在这里合成点击（isTrusted=false 不触发下载），只返回目标元素中心供真实鼠标点击。
    const els = Array.from(panel.querySelectorAll('button, a, span, i, [class*="download"], [class*="Download"]')).filter((e) => vis(e) && isDownloadEl(e));
    const isZhBtn = (e) => {
      const bt = String(e.innerText || e.textContent || e.getAttribute('title') || '').replace(/\s+/g, '');
      const cls = (e.className || '').toString().toLowerCase();
      return bt === '下载' || /下载/.test(cls);
    };
    const el = els.find(isZhBtn) || els[els.length - 1] || null;
    if (el) {
      const r = el.getBoundingClientRect();
      target = {
        tag: el.tagName, cls: (el.className || '').toString().slice(0, 60),
        rect: rectOf(el), cx: Math.round(r.left + r.width / 2), cy: Math.round(r.top + r.height / 2),
      };
    }
  }

  return {
    panelFound: !!panel,
    panelRect: panel ? rectOf(panel) : null,
    panelHTML: panel ? panel.outerHTML.slice(0, 5000) : null,
    candidates,
    target,
  };
})()