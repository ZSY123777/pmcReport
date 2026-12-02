/**
 * 到料计划保存结果：淡入，不缩放、不弹跳。
 * 文案用 textContent，避免把服务端消息当成 HTML。
 */
let styleReady = false

function ensureStyle () {
  const css = `
.pva-soft {
  position: fixed;
  inset: 0;
  z-index: 4000;
  display: flex;
  align-items: center;
  justify-content: center;
  font-family: "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
}
.pva-soft-dim {
  position: absolute;
  inset: 0;
  background: rgba(0, 0, 0, 0.35);
  opacity: 0;
  transition: opacity 0.36s ease;
}
.pva-soft-card {
  position: relative;
  width: min(480px, calc(100vw - 48px));
  padding: 28px 28px 22px;
  color: #303133;
  background: #fff;
  border: none;
  border-radius: 12px;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.12);
  opacity: 0;
  transform: translateY(10px);
  transition: opacity 0.42s ease, transform 0.42s cubic-bezier(0.22, 0.8, 0.3, 1);
}
.pva-soft.is-in .pva-soft-dim { opacity: 1; }
.pva-soft.is-in .pva-soft-card { opacity: 1; transform: none; }
.pva-soft.is-out .pva-soft-dim { opacity: 0; transition-duration: 0.22s; }
.pva-soft.is-out .pva-soft-card {
  opacity: 0;
  transform: translateY(6px);
  transition-duration: 0.22s;
}
.pva-soft-title {
  font-size: 18px;
  font-weight: 600;
  color: #1a1a1a;
  line-height: 1.45;
}
.pva-soft-card.is-ok .pva-soft-title,
.pva-soft-card.is-info .pva-soft-title { color: #409eff; }
.pva-soft-card.is-warn .pva-soft-title { color: #b88230; }
.pva-soft-body {
  margin-top: 14px;
  font-size: 16px;
  line-height: 1.7;
  color: #4a4a4a;
  white-space: pre-wrap;
}
.pva-soft-ok {
  display: block;
  margin: 22px 0 0 auto;
  min-width: 88px;
  height: 38px;
  padding: 0 20px;
  border: none;
  border-radius: 8px;
  background: #409eff;
  color: #fff;
  font-size: 15px;
  font-weight: 500;
  cursor: pointer;
  transition: background 0.2s ease;
}
.pva-soft-card.is-ok .pva-soft-ok,
.pva-soft-card.is-info .pva-soft-ok {
  background: #409eff;
}
.pva-soft-card.is-warn .pva-soft-ok {
  background: #e6a23c;
}
.pva-soft-ok:hover { filter: brightness(1.05); }
`
  if (styleReady) {
    const existing = document.querySelector('style[data-pva-soft-alert="1"]')
    if (existing) {
      existing.textContent = css
      return
    }
  }
  styleReady = true
  const style = document.createElement('style')
  style.setAttribute('data-pva-soft-alert', '1')
  style.textContent = css
  document.head.appendChild(style)
}

export function softAlert (message, title, tone) {
  ensureStyle()
  return new Promise((resolve) => {
    const root = document.createElement('div')
    root.className = 'pva-soft'
    const dim = document.createElement('div')
    dim.className = 'pva-soft-dim'
    const card = document.createElement('div')
    const cardClass = tone === 'warning' ? ' is-warn'
      : (tone === 'info' ? ' is-info' : ' is-ok')
    card.className = 'pva-soft-card' + cardClass
    const heading = document.createElement('div')
    heading.className = 'pva-soft-title'
    heading.textContent = title || '提示'
    const body = document.createElement('div')
    body.className = 'pva-soft-body'
    body.textContent = message || ''
    const button = document.createElement('button')
    button.type = 'button'
    button.className = 'pva-soft-ok'
    button.textContent = '确定'
    card.append(heading, body, button)
    root.append(dim, card)
    document.body.appendChild(root)
    requestAnimationFrame(() => root.classList.add('is-in'))
    const close = () => {
      if (root.classList.contains('is-out')) return
      root.classList.remove('is-in')
      root.classList.add('is-out')
      setTimeout(() => {
        root.remove()
        resolve()
      }, 240)
    }
    button.addEventListener('click', close)
  })
}