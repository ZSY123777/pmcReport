/**
 * 截图推送 — 前端调用示例（能力本身）
 * 现有系统在 Demand Plan 页这样调，换页面只改 selector、caption、接口路径即可。
 *
 * 依赖：
 *   budget/src/utils/feishuScreenshot.js  → capturePageScreenshot(selector)
 *   POST /poi-api/feishu/notify/demand-plan-screenshot
 */

import { capturePageScreenshot } from '@/utils/feishuScreenshot'

async function pushPageScreenshotToFeishu (selector, caption) {
  const blob = await capturePageScreenshot(selector)
  const formData = new FormData()
  formData.append('file', blob, `screenshot-${Date.now()}.png`)
  if (caption) formData.append('caption', caption)
  return poiRequest.post('/feishu/notify/demand-plan-screenshot', formData, {
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
  })
}

// 例：截当前页容器
// await pushPageScreenshotToFeishu('.lplan-container', '【报表页面截图】')
