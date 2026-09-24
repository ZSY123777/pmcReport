(codes) => {
  const out = { ok: [], fail: [], checked: [], debug: "" };
  const want = (codes || []).map(String);
  const norm = (s) => String(s || "").replace(/\s+/g, " ").trim();

  const fuzzy = Array.from(document.querySelectorAll("input")).find((i) =>
    (i.getAttribute("placeholder") || "").includes("模糊")
  );

  const clearFuzzy = () => {
    if (!fuzzy) return;
    try {
      fuzzy.focus();
    } catch (e) {}
    fuzzy.value = "";
    fuzzy.dispatchEvent(new Event("input", { bubbles: true }));
    fuzzy.dispatchEvent(new Event("change", { bubbles: true }));
  };

  // FLUX dhxcombo 多选：checkbox 是 div.dhxcombo_checkbox
  // dhxcombo_chbx_0=未勾，dhxcombo_chbx_1=已勾（没有 input[type=checkbox]）
  const allOptions = () => Array.from(document.querySelectorAll(".dhxcombo_option"));

  const codeOf = (opt) => {
    const tEl = opt.querySelector(".dhxcombo_option_text") || opt;
    const t = norm(tEl.innerText || tEl.textContent || tEl.getAttribute("title") || "");
    const m = t.match(/^\d{3,}$/);
    return m ? m[0] : t;
  };

  const findRow = (code) => {
    for (const opt of allOptions()) {
      if (codeOf(opt) === code) return opt;
    }
    return null;
  };

  const boxOf = (row) =>
    row && row.querySelector && row.querySelector(".dhxcombo_checkbox");

  const isOn = (row) => {
    const box = boxOf(row);
    if (!box) return false;
    return (
      box.classList.contains("dhxcombo_chbx_1") ||
      /\bdhxcombo_chbx_1\b/.test(box.className || "")
    );
  };

  const setOn = (row, wantOn) => {
    if (!row) return false;
    if (isOn(row) === !!wantOn) return true;
    const box = boxOf(row);
    const target = box || row.querySelector(".dhxcombo_option_text") || row;
    try {
      target.click();
    } catch (e) {}
    // 再点一次若未到位
    if (isOn(row) !== !!wantOn) {
      try {
        target.dispatchEvent(new MouseEvent("mousedown", { bubbles: true }));
        target.dispatchEvent(new MouseEvent("mouseup", { bubbles: true }));
        target.click();
      } catch (e) {}
    }
    return isOn(row) === !!wantOn;
  };

  clearFuzzy();

  for (const code of want) {
    const row = findRow(code);
    if (!row) {
      out.fail.push(code);
      continue;
    }
    if (setOn(row, true)) out.ok.push(code);
    else out.fail.push(code);
  }

  // 去掉误勾噪音
  clearFuzzy();
  for (const noise of ["2002", "3000", "4000", "6000", "1001", "2001", "5002", "7000", "7001"]) {
    if (want.includes(noise)) continue;
    const row = findRow(noise);
    if (row && isOn(row)) setOn(row, false);
  }

  clearFuzzy();
  for (const opt of allOptions()) {
    if (!isOn(opt)) continue;
    const c = codeOf(opt);
    if (/^\d{3,}$/.test(c) && !out.checked.includes(c)) out.checked.push(c);
  }

  out.debug =
    "fuzzy=" +
    !!fuzzy +
    ";opts=" +
    allOptions().length +
    ";chbx=" +
    document.querySelectorAll(".dhxcombo_checkbox").length +
    ";checked=" +
    out.checked.join(",");
  out.ok = want.filter((c) => out.checked.includes(c));
  out.fail = want.filter((c) => !out.checked.includes(c));
  return out;
}
