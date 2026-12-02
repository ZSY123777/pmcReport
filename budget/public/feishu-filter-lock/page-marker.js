/**
 * 业务页标记：让系统页面知道扩展已安装（用于显示「已安装 / 未安装」）。
 * 跨域时父页面读不到飞书 iframe，所以扩展在业务页也留一个标记属性。
 */
(function () {
  try {
    document.documentElement.setAttribute('data-feishu-filter-lock-ext', '1.1.0')
  } catch (e) { /* ignore */ }
})()
