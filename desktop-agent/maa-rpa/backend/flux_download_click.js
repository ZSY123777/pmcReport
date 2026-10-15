// FLUX 后台下载面板：定位「已完成」行的下载图标并 el.click()，同时深度插桩：
//   - 拦截 window.open / HTMLAnchorElement 点击，记录 href/download/target（判断下载为何不落地）。
//   - 收集点击探针（完整属性）。
//   - 收集文档中疑似下载链接的 <a href>（供直连/复现下载 URL）。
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
  const snap = (el) => {
    if (!el) return null;
    return {
      tag: el.tagName,
      cls: String(el.className || '').slice(0, 60),
      id: el.id || '',
      title: el.getAttribute ? (el.getAttribute('title') || '') : '',
      href: el.getAttribute ? (el.getAttribute('href') || '') : '',
      download: el.getAttribute ? (el.getAttribute('download') || '') : '',
      target: el.getAttribute ? (el.getAttribute('target') || '') : '',
      text: txt(el).replace(/\s+/g, ' ').slice(0, 40),
    };
  };

  // 拦截 window.open（记录参数，判断是否走新窗口）。
  window.__openLog = window.__openLog || [];
  if (!window.__openHooked) {
    window.__openHooked = true;
    const _open = window.open.bind(window);
    window.open = function (...a) { window.__openLog.push({ url: String(a[0] || '').slice(0, 300), name: String(a[1] || '') }); return _open(...a); };
  }

  window.__clk = window.__clk || [];
  if (!window.__clkInstalled) {
    window.__clkInstalled = true;
    document.addEventListener('click', (e) => {
      window.__clk.push(Object.assign({}, snap(e.target), { trusted: e.isTrusted }));
    }, true);
  }

  // 后台下载行。
  const rows = Array.from(document.querySelectorAll('div[id^="sec:asyncexport"]')).filter(
    (r) => vis(r) && (/材料库存|\.xlsx/.test(txt(r)))
  );
  const score = (r) => {
    const t = txt(r);
    let s = 0;
    if (/100\s*%/.test(t)) s += 100;
    if (/传输完成|已完成|完成|成功/.test(t)) s += 50;
    return s;
  };
  rows.sort((a, b) => score(b) - score(a));
  const row = rows[0] || null;

  let target = null;
  if (row) target = row.querySelector('i.fa-download[title="下载"]') || row.querySelector('i[title="下载"]') || row.querySelector('i.fa-download');
  if (!target) {
    let panel = null;
    for (const el of document.querySelectorAll('div')) {
      if (!vis(el)) continue;
      const t = txt(el);
      if (/后台下载/.test(t) && /\.xlsx|材料库存/.test(t)) { panel = el; }
    }
    if (panel) target = panel.querySelector('i.fa-download[title="下载"]') || panel.querySelector('i[title="下载"]');
  }

  const before = document.activeElement && document.activeElement.tagName;
  if (target && vis(target)) {
    const r = target.getBoundingClientRect();
    const cx = Math.round(r.left + r.width / 2);
    const cy = Math.round(r.top + r.height / 2);
    const at = document.elementFromPoint(cx, cy);
    target.click();
    window.__clkT = Date.now();
    window.__elementAtClick = snap(at);
    window.__clickedEl = snap(target);
  } else {
    window.__clickedEl = null;
  }

  // 给同步/异步的后续点击（下载 <a>）一点时间，再采集。
  return new Promise((resolve) => {
    setTimeout(() => {
      const anchors = [];
      try {
        for (const a of document.querySelectorAll('a')) {
          const href = a.getAttribute('href') || '';
          if (/download|export|asyncexport|\.xlsx|attach|file/i.test(href)) anchors.push(snap(a));
        }
      } catch {}
      resolve({
        rowCount: rows.length,
        rowId: row ? row.id : null,
        rowText: row ? txt(row).replace(/\s+/g, ' ').slice(0, 80) : null,
        target: window.__clickedEl,
        elementFromPoint: window.__elementAtClick,
        clicked: !!window.__clickedEl,
        clk: window.__clk,
        openLog: window.__openLog,
        anchors,
        activeBefore: before,
        activeNow: document.activeElement ? document.activeElement.tagName : null,
        locationNow: String(location.href).slice(0, 300),
      });
    }, 500);
  });
})()