---
name: execute-query-workbench
description: >-
  Build or restyle mid-platform（中台/中间档）执行+查询工作台页面：触发执行、轮询进度、
  结果下载，以及筛选查询历史/记录表。Use when the user mentions 执行页面、查询页面、
  执行和查询、联调测试、Agent 指令、下发指令、操作工作台、execute-query、workbench，
  or asks for a skill that is 偏中间化 / 中台化 for ops tools. Prefer this over
  frontend-design, AGENTS.md industrial steel-blue, or big-screen aesthetics.
---

# Execute / Query Workbench（执行+查询 · 偏中间化）

面向运营/联调工具页：一半是**执行**（选业务 → 填参 → 触发 → 看进度），一半是**查询**（筛选 → 表格 → 详情/下载）。视觉走**中台中间档**：干净、好扫、略有层次，不炫技。

## When to use

- 用户要「执行和查询页面」或说 skill「偏中间化 / 中台化」
- Agent 指令联调、下发/查询、定时任务旁的操作台、类似 webFetch / scheduledTasks 的工具页
- **不要**用：数据大屏、品牌落地页、钢蓝工业锐角（`code/AGENTS.md`）、过度玻璃拟态

Companion：视觉层优先用 `ui-styling`（shadcn/ui token + Tailwind）；骨架可参考 `office-web-ui-system`。本仓库 Vue 页用 Tailwind 工具类 + shadcn CSS 变量（见 `budget/src/styles/shadcn.css`），交互控件可继续用 Element Plus。

## Visual direction（中间档）

| Token | 建议值 | 说明 |
|-------|--------|------|
| 页底 | `#f0f3f7` → `#e8eef5` 轻渐变 | 冷灰，不纯白铺满 |
| 卡片 | `#fff` + `1px #d5deea` + `radius: 8–10px` | 轻阴影可选 `0 1px 2px rgba(21,32,51,.04)` |
| 主色 | `#2e74a8` / Element primary | 与管理中心一致 |
| 标题 | `#152033` 20–22px / 650–700 | 页头，非深墨横幅 |
| 次文 | `#5a6a7e` 13px | 说明一行即可 |
| 等宽 | IBM Plex Mono / JetBrains Mono | 仅 ID、时间、路径 |
| 圆角 | 8px 容器 · 控件跟随 Element | **禁止** 2px 全站锐角 |

**禁止**：全宽深色页头当主视觉、科技发光、大圆角药丸堆、彩虹状态条、营销 Hero、emoji 当主图标（可用小色块图标）。

强度：`office-web-ui-system` 的 **Balanced** — 页头干净 + 一块执行区 + 一块查询区；其余克制。

## Page composition（固定骨架）

```
eq-page
├── eq-header          标题 + 一行说明 + 右侧次要操作（说明书/刷新）
├── eq-execute         执行区（主任务，靠上）
│   ├── eq-picker      业务/指令选择（卡片或列表，选中态清晰）
│   ├── eq-params      参数表单（需要时）
│   ├── eq-actions     立即执行 / 停止 / 重试
│   └── eq-feedback    进度条/步骤/成功文件/失败信息
└── eq-query           查询区（可折叠或始终可见）
    ├── eq-filters     指令、状态、时间等
    └── eq-table       历史/结果表 + 行内详情
```

规则：
1. **执行在上、查询在下**（或 Tab：执行 | 查询）；不要左右两栏抢宽度除非大屏桌面。
2. 选中指令后，参数与主按钮必须同屏可见，不必滚动才找到「立即执行」。
3. 反馈区默认展示「空态提示」；执行中固定吸顶或至少不把失败截图压过当前步骤。
4. 查询区：筛选条与表格同属一块白底容器；表格为主，详情用抽屉/对话框。
5. 嵌入门户时（`embed=1`）去掉重复登录壳，继承父页鉴权。

## Interaction

- 执行中：禁用切换业务或明确 dim 未选卡片；提供停止（若后端支持）。
- 轮询：状态文案 + commandId（等宽）；成功露出下载；失败露出错误与可选截图。
- 查询：改筛选即查或点「查询」；空表文案说明「尚无记录」而非报错风。
- 文案中文；业务名/状态下拉选项必须中文（枚举值可保留英文码在 tag 里）。

## Implementation notes（本仓库）

- Vue3 + Element Plus MPA：`budget/src/pages/<page>/`
- 主色对齐 Element；自定义 CSS 用语义 class：`eq-page`、`eq-header`、`eq-execute`、`eq-query`…
- 参考实现气质：`scheduledTasks`、`webFetch`（浅底、8px 圆角、筛选条、表格主导）
- 验收到浏览器实页截图：层次、选中态、执行条、查询表四块都要一眼可读

## Anti-patterns

- ❌ 复刻 `code/AGENTS.md` 钢蓝 2px 工业风当「好看」
- ❌ 深色顶栏占掉第一屏情绪，内容却挤在下面
- ❌ 指令选择做成窄左侧列表、执行记录塞死高度滚动盒（除非用户明确要监控墙）
- ❌ 用 frontend-design 做独特品牌实验，冲掉中台一致性

## Checklist before done

- [ ] 页头是浅色中台头，不是深墨横幅
- [ ] 执行区：选卡 → 参数 → 主按钮 → 反馈，同屏闭环
- [ ] 查询区：筛选 + 表格完整可用
- [ ] 圆角≈8px、主色≈`#2e74a8`、无大屏装饰
- [ ] 浏览器实页核对过选中/执行中/空态
