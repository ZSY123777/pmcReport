// 步骤类型元数据：驱动任务配置页表单 + 后端执行器
export const STEP_TYPES = [
  { type: 'ensureApp', label: '打开/激活浏览器', icon: '🧭', fields: [{ key: 'name', label: '浏览器', type: 'text', placeholder: 'chrome' }] },
  { type: 'openUrl', label: '打开网页', icon: '🌐', fields: [{ key: 'url', label: '网址 URL', type: 'text', placeholder: '/demo 或 https://example.com' }] },
  { type: 'click', label: '点击元素', icon: '🖱️', fields: [
    { key: 'selector', label: '选择器 (CSS)', type: 'text', placeholder: '#submit 或 button.login' },
    { key: 'waitAfter', label: '点击后等待(毫秒)', type: 'number', placeholder: '0' },
  ]},
  { type: 'clickText', label: '按文字点击', icon: '🔤', fields: [{ key: 'text', label: '元素可见文字', type: 'text', placeholder: 'iCoRD' }] },
  { type: 'input', label: '输入文本', icon: '⌨️', fields: [
    { key: 'selector', label: '选择器 (CSS)', type: 'text', placeholder: '#q' },
    { key: 'text', label: '输入内容 (支持 {{变量}})', type: 'text', placeholder: '待输入的文字' },
  ]},
  { type: 'press', label: '按键', icon: '⏎', fields: [
    { key: 'selector', label: '选择器 (可选)', type: 'text', placeholder: '留空则作用于页面' },
    { key: 'key', label: '按键', type: 'text', placeholder: 'Enter / Tab / Control+A' },
  ]},
  { type: 'wait', label: '等待', icon: '⏳', fields: [{ key: 'seconds', label: '等待时长(秒)', type: 'number', placeholder: '0.2 或 1' }] },
  { type: 'screenshot', label: '截图', icon: '📷', fields: [
    { key: 'name', label: '截图名称', type: 'text', placeholder: '页面截图' },
    { key: 'fullPage', label: '整页截图', type: 'checkbox' },
  ]},
  { type: 'extract', label: '提取文本', icon: '📤', fields: [
    { key: 'selector', label: '选择器 (CSS)', type: 'text', placeholder: '#result 或 h1' },
    { key: 'saveAs', label: '保存为变量名', type: 'text', placeholder: '变量名，如 title' },
  ]},
  { type: 'loginIfNeeded', label: '按需登录', icon: '🔐', fields: [
    { key: 'username', label: '登录账号', type: 'text', placeholder: 'jinrong.lai / admin' },
    { key: 'credentialId', label: '密码凭据 ID', type: 'text', placeholder: 'IPORTAL_PASSWORD' },
    { key: 'loggedInMarker', label: '已登录标记(可选)', type: 'text', placeholder: '出现则跳过登录' },
    { key: 'usernameSelector', label: '账号选择器(可选)', type: 'text', placeholder: '留空则自动识别' },
    { key: 'passwordSelector', label: '密码选择器(可选)', type: 'text', placeholder: '留空则自动识别' },
  ]},
  { type: 'navigateMenu', label: '菜单导航', icon: '🧭', fields: [
    { key: 'name', label: '父菜单文字', type: 'text', placeholder: '物料' },
    { key: 'text', label: '子菜单文字', type: 'text', placeholder: '外发泰国' },
    { key: 'url', label: '兜底直开 URL(可选)', type: 'text', placeholder: '菜单找不到时直接打开' },
  ]},
  { type: 'switchTab', label: '切换标签页', icon: '🪟', fields: [{ key: 'url', label: 'URL 识别片段', type: 'text', placeholder: '/outTH/' }] },
  { type: 'verifyScreen', label: '页面断言', icon: '✅', fields: [
    { key: 'containsAny', label: '应包含任一(逗号分隔)', type: 'text', placeholder: '外发泰国,OutTH,导出' },
    { key: 'notContainsAny', label: '不应包含任一(逗号分隔)', type: 'text', placeholder: '请输入真实姓名与密码' },
  ]},
  { type: 'prepareIcordHome', label: '准备 iCoRD 页', icon: '🔎', fields: [{ key: 'zoom', label: '缩放比例', type: 'number', placeholder: '0.5' }] },
  { type: 'downloadAndStage', label: '下载并暂存', icon: '📥', fields: [
    { key: 'text', label: '触发按钮文字', type: 'text', placeholder: '开始导出' },
    { key: 'pattern', label: '文件匹配', type: 'text', placeholder: '*.xlsx' },
  ]},
];

export function stepLabel(type) {
  const m = STEP_TYPES.find((x) => x.type === type);
  return m ? m.label : type;
}

export function defaultConfig(meta) {
  const cfg = {};
  meta.fields.forEach((f) => { cfg[f.key] = f.type === 'checkbox' ? false : ''; });
  return cfg;
}

export function stepSummary(step) {
  const c = step.config || {};
  switch (step.type) {
    case 'ensureApp': return c.name || 'chrome';
    case 'openUrl': return c.url || '';
    case 'click': return c.selector || '';
    case 'clickText': return c.text || '';
    case 'input': return [c.selector, c.text && `"${c.text}"`].filter(Boolean).join(' ← ');
    case 'press': return [c.selector, c.key].filter(Boolean).join(' · ');
    case 'wait': return (Number(c.seconds) || 0) + ' s';
    case 'screenshot': return c.fullPage ? '整页' : '可视区域';
    case 'extract': return (c.selector || '') + (c.saveAs ? ' → ' + c.saveAs : '');
    case 'loginIfNeeded': return (c.username || '') + ' · ' + (c.credentialId || '');
    case 'navigateMenu': return [c.name, c.text].filter(Boolean).join(' → ') + (c.url ? '（兜底）' : '');
    case 'switchTab': return c.url || '';
    case 'verifyScreen': return [c.containsAny && `含[${c.containsAny}]`, c.notContainsAny && `不含[${c.notContainsAny}]`].filter(Boolean).join(' ');
    case 'downloadAndStage': return (c.text || '') + ' ' + (c.pattern || '');
    case 'prepareIcordHome': return '缩放 ' + (Number(c.zoom) || 0.5) * 100 + '%';
    default: return '';
  }
}