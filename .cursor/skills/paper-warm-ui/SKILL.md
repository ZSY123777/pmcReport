---
name: paper-warm-ui
description: >-
  report 项目前端「纸金暖调」UI 规范，含页面/抽屉/说明书三层说明，按笔记本分辨率与视口排版。
  新建或改版 budget Vue 页面、组件、弹窗、表格、操作说明书、流程抽屉时默认采用。用户提到纸金暖调、
  暖色 UI、简约页面、好看的前端、说明书、操作说明、抽屉说明、笔记本分辨率时使用。
---

# 纸金暖调 UI

report 项目 `budget/` 前端默认视觉：**纸金暖调** — 米纸底、暖金主色、留白多、元素少。

## 何时使用

- 新建 `budget/src/pages/**` 页面
- 改版现有页面 UI
- 加/改操作说明书、流程抽屉、步骤说明
- 用户要求「好看」「简约」「暖色」「纸金」

**先读本 skill**，再写 Vue 模板与样式。优先复用共享样式，不要另起一套配色。

## 视口：笔记本优先（整页按此写）

用户原话（照此执行）：

> 整个页面以笔记本的分辨率和大小去写

| 项 | 约定 |
|----|------|
| **主设计视口** | 宽约 **1366～1440**、高约 **768～900**（常见 14–15.6″ 笔记本，含系统栏/浏览器栏后的内容区） |
| **验收底线** | 至少在 **1366×768** 下首屏可用：顶栏/步骤不挤爆、表格可滚动、主按钮可见 |
| **不要按什么写** | 不要按 27″ / 4K 大屏「铺满超宽」来定栏宽与字号；大屏只是多留白，不是变疏变大 |
| **宽度** | 优先 `%` / `flex` / `minmax`；固定 `px` 宽慎用。简约页 `paper-shell` ≤720；台账/多列表格页可用 **100% 内容宽**（约 960–1280，勿写死 1600+） |
| **高度** | 一屏内完成主任务：顶栏与步骤条紧凑，**表格/主内容区吃剩余高度**（`flex:1; min-height:0; overflow:auto`），避免整页外再套一层无意义大空白 |
| **弹窗/抽屉** | 说明书约 640–760 宽；抽屉约 45%～55%（笔记本上别开到 80%+ 把主表挤没）；高度留边距，内容区自滚 |
| **字号/密度** | `el-table size="small"`、按钮高度适中；不为「大屏好看」放大字号或加高行距导致笔记本首屏只剩半截表 |

写样式前默认假设用户在**笔记本浏览器窗口**里用，而不是外接超宽显示器。

## 三层说明（几乎每页都要）

用户原话（照此执行，勿稀释）：

> 页面不需要说明，简洁明了即可。抽屉则初步说明。说明书则详细说明。分三个层次

| 层 | 载体 | 写什么 | 不写什么 |
|----|------|--------|----------|
| **L1 页面** | 主区 / 顶栏 / 步骤条 | 标题、短步骤名（几字）、主操作按钮 | 长段落、规则细则、警告墙、重复副标题 |
| **L2 抽屉** | `el-drawer` 等侧栏 | 本步 1～3 句导语 + 本步操作区；链到说明书 | 全书级流程、大段规则 |
| **L3 说明书** | 「操作说明书」弹窗 | 完整流程、边界、校验、状态机、注意事项 | — |

### 落地约定

1. **顶栏左侧或 `header-extra` 固定「操作说明书」入口**（见 OutTH / modelProdSales）。
2. **流程步骤点开 → 抽屉**：`drawerLead`（或等价）一句说清本步；文末「打开详细说明书 →」并 `openGuide(sectionId)`。
3. **说明书弹窗**：目录 + 可滚动正文；支持按 section 定位（如 `g-flow`、`g-status`）；抽屉与说明书可同时存在时，说明书 z-index 更高且自身可滚动。
4. **弹窗/抽屉内**需要短注时用一行 `guide-note`，不要堆回主页面。
5. **异常提示**：默认 `ElMessage` / 校验弹窗按需出现；页面常态不挂大段警告。

### 文案长度参考

- 页面步骤名：≤ 8 字（如「公共数据」「个人上传」）
- 抽屉导语：1～3 句，说清「做什么 / 产出什么」
- 说明书：分节完整写清；可用流程图节点，细节放 `guide-note` / 列表

### 参考实现

| 层 | OutTH | 机种产销 |
|----|-------|----------|
| L1 | 顶栏说明书按钮 + 状态看板，主区少说明 | 左侧步骤名，主区无长文 |
| L2 | 表单/操作抽屉内短注 + 链说明书 | `el-drawer` + `drawerLead` + 「打开详细说明书 →」 |
| L3 | `FormGuideDialog.vue` | `OpsGuideDialog.vue` |

新业务页默认按此三层搭；极简查询页（如料号）可无抽屉，但仍建议有说明书或等价「？」入口，页面本身不堆说明。

## 快速接入

1. 页面 `App.vue` 或根组件引入：

```js
import '@/styles/paper-warm-theme.css'
```

2. 根节点：

```html
<div class="paper-warm-root">
  <div class="paper-shell">...</div>
</div>
```

3. 组合类名：`paper-panel`、`paper-btn paper-btn--primary`、`paper-link`、`paper-result`、`paper-table`

共享令牌文件：`budget/src/styles/paper-warm-theme.css`

## 设计原则

| 原则 | 做法 |
|------|------|
| 简约 | 能删则删：少标题、少说明、少边框层级、少用 `el-card` |
| 三层说明 | 页面几乎不说；抽屉初步说；说明书详细说（见上节） |
| 笔记本优先 | 整页按 1366～1440 宽写；见「视口」节 |
| 居中窄栏 | 简约页 `paper-shell` 最大宽度 **720px**；复杂表格页可铺满内容区（约 960–1280，勿按超宽屏定宽） |
| 暖纸质感 | 背景 `#f5f0e6`，卡片 `#fffdf8`，不用冷灰/纯蓝主色 |
| 主操作突出 | 一个主按钮（金渐变），次要操作用 ghost / 文字链 |
| 信息后置 | 结果区、导出按钮等有数据后再出现 |

## 色彩令牌（禁止随意改）

| 用途 | 变量 / 色值 |
|------|-------------|
| 页面底 | `--paper-bg` `#f5f0e6` |
| 卡片面 | `--paper-surface` `#fffdf8` |
| 输入底 | `--paper-input-bg` `#fffcf6` |
| 主文字 | `--paper-text` `#2c2820` |
| 次文字 | `--paper-text-secondary` `#6b6458` |
| 辅助文字 | `--paper-text-tertiary` `#9a9286` |
| 主色 | `--paper-primary` `#b8956a` |
| 主色深 | `--paper-primary-strong` `#a67c52` |
| 边框 | `--paper-border` `#e6ddd0` |

**禁止**：Element Plus 默认蓝 `#409eff` 作为主色；冷灰背景 `#f5f7fa`；过多 `el-tag` / `el-divider` 文案。

## 布局模板

```vue
<template>
  <div class="paper-warm-root">
    <div class="paper-shell">
      <header class="paper-header">
        <h1 class="paper-title">页面标题</h1>
      </header>

      <section class="paper-panel">
        <!-- 主内容 -->
        <div class="paper-actions" style="display:flex;gap:10px;margin-top:16px">
          <button type="button" class="paper-btn paper-btn--primary">主操作</button>
          <button type="button" class="paper-btn paper-btn--ghost">次要</button>
        </div>

        <div class="paper-section-divider" style="display:flex;gap:14px;align-items:center">
          <button type="button" class="paper-btn paper-btn--soft">辅助操作</button>
          <button type="button" class="paper-link">文字链</button>
        </div>
      </section>

      <section v-if="rows.length" class="paper-result">
        <div class="paper-result-bar">{{ rows.length }} 条结果</div>
        <el-table :data="rows" class="paper-table" size="small" />
      </section>
    </div>
  </div>
</template>
```

## Element Plus 约定

- 表单：根节点加 `paper-input`，用 `:deep` 或共享 CSS 覆盖，**不要**默认 `label-width` 大表单
- 表格：`class="paper-table"`，`size="small"`，去掉 `border stripe` 除非必要
- **固定列底色**：`fixed="left/right"`（勾选、操作列）须与普通列同色；已在 `paper-warm-theme.css` 统一。OutTH 主表另强制 `#fff` 与数据行一致，勿单独给操作列加偏暖/偏灰底
- 上传：`show-file-list="false"` 保持简洁；模板用 `paper-link` 文字链放按钮旁
- 消息：继续用 `ElMessage`，不额外加 banner

## 视觉参考实现

| 页面 | 路径 | 说明 |
|------|------|------|
| 料号查询 | `budget/src/pages/mtrPartQuery/views/Home.vue` | **首选视觉模板**：简约单卡片 |
| 外发泰国 | `budget/src/pages/outTH/views/OutTH.vue` | 完整纸金变量 `--out-*` + 三层说明 |
| 机种产销 | `budget/src/pages/modelProdSales/views/Home.vue` | 步骤抽屉 + `OpsGuideDialog` 三层范本 |

新页面视觉以 **mtrPartQuery** 的简约度为准；有流程的业务页说明结构跟 **modelProdSales / OutTH**；复杂页可借 OutTH 布局/token，色值仍须暖色一致。

## 新页面检查清单

- [ ] 已 `import '@/styles/paper-warm-theme.css'`
- [ ] 根节点 `paper-warm-root`，`body/#app` 背景 `#f5f0e6`
- [ ] 主色为金棕，无默认 Element 蓝主按钮
- [ ] 按笔记本视口排版（约 1366×768 可用）；无超宽固定栏、无整页大空白挤掉表格
- [ ] 单页主任务清晰，无多余副标题/分隔文案（L1）
- [ ] 有流程时：抽屉导语短 + 链到说明书（L2）；顶栏有「操作说明书」（L3）
- [ ] 说明书可滚动、可按节定位；不与抽屉抢操作焦点时 z-index 合理
- [ ] 表格/结果区使用 `paper-table` / `paper-result`，主表吃剩余高度可滚
- [ ] 窄屏/笔记本：shell 左右 `padding: 20px` 已保留

## 命名

- 页面私有类前缀：`paper-` 或业务缩写（如 `mtr-`），但**色值必须来自本规范**
- CSS 变量优先用 `--paper-*`；业务 scoped 样式可映射：`--mtr-primary: var(--paper-primary)`
