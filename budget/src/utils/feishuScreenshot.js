import html2canvas from 'html2canvas'

/**
 * 截取 Demand Plan 当前页面可见区域为 PNG Blob
 * @param {string} [selector='.lplan-container']
 */
export async function capturePageScreenshot (selector = '.lplan-container') {
  const el = document.querySelector(selector)
  if (!el) {
    throw new Error('未找到页面截图区域')
  }

  const canvas = await html2canvas(el, {
    useCORS: true,
    allowTaint: true,
    backgroundColor: '#f0f2f5',
    scale: Math.min(1.5, window.devicePixelRatio || 1),
    logging: false,
    scrollX: 0,
    scrollY: -window.scrollY,
    windowWidth: document.documentElement.clientWidth,
    windowHeight: document.documentElement.clientHeight,
    onclone: (doc) => {
      const mask = doc.querySelector('.el-loading-mask')
      if (mask) mask.remove()
      const cloned = doc.querySelector(selector)
      if (cloned) {
        cloned.style.overflow = 'visible'
      }
    }
  })

  return new Promise((resolve, reject) => {
    canvas.toBlob((blob) => {
      if (!blob) reject(new Error('截图生成失败'))
      else resolve(blob)
    }, 'image/png', 0.9)
  })
}
