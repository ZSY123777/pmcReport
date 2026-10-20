# 运营工作台 UI/UX 设计规范

适用范围：**定时任务**（`scheduledTasks`）、**Agent 指令 · 执行与查询**（`agentCommand`）。  
目标：专业、耐看、易用、统一；不换技术栈、不大改业务逻辑。

## 1. 技术栈结论（不擅自重写）

| 项 | 现状 | 决策 |
|----|------|------|
| 框架 | Vue 3 MPA（`budget`） | 保持 |
| 组件库 | Element Plus | 保持；表单/表格/对话框继续用 |
| 样式 | 定时任务：页面 scoped CSS；Agent：Tailwind + shadcn token | **统一 CSS 变量**（`ops-workbench.css`）；Agent 可继续用 Tailwind 映射同一套 token |
| shadcn/ui | React 原生组件不可直接用 | **只复用 token/视觉语言**，不引入 React / 不整页重写 |

Skill 依据：`frontend-design`（克制、少装饰）、`office-web-ui-system`（运营密度）、`execute-query-workbench`（执行+查询骨架）、`ui-styling`（token 体系）。

## 2. 设计原则

1. **数据优先**：标题 → 操作/筛选 → 主工作面（表或执行区）。
2. **一层表面**：白底面板 + 1px 边框；禁止卡片套卡片、玻璃拟态、荧光色。
3. **中间档中台**：与管理中心主色一致，不做深墨 Hero、不做大屏科技风。
4. **状态可读**：成功/失败/执行中/暂停 靠文字 + 色标双重表达。
5. **焦点可见**：键盘 `focus-visible` 使用主色 ring。

## 3. Design Tokens

| Token | 值 | 用途 |
|-------|-----|------|
| `--ops-bg` | `#f0f3f7` | 页底（纯色，不用径向光斑） |
| `--ops-surface` | `#ffffff` | 面板/表/筛选条 |
| `--ops-border` | `#d5deea` | 边框 |
| `--ops-text` | `#152033` | 主文字 |
| `--ops-text-muted` | `#5a6a7e` | 说明/次要 |
| `--ops-primary` | `#2e74a8` | 主操作（对齐门户） |
| `--ops-primary-soft` | `rgba(46,116,168,.10)` | 选中/轻强调底 |
| `--ops-success` | `#1f7a4d` | 成功/运行中 |
| `--ops-danger` | `#c0392b` | 失败/危险 |
| `--ops-warning` | `#9a6b2f` | 警告 |
| `--ops-radius` | `8px` | 面板/筛选/按钮容器 |
| `--ops-radius-sm` | `6px` | 小控件 |
| `--ops-shadow` | `0 1px 2px rgba(21,32,51,.04)` | 可选轻阴影，默认面板可不用 |
| `--ops-space-1`…`6` | `4/8/12/16/20/24px` | 间距阶梯 |
| 标题字号 | `22px / 650` | 页头 h1 |
| 面板标题 | `14px / 600` | section h2 |
| 正文 | `13px` | 说明、表单 |
| 元信息 | `12px` | 标签、次文 |
| 等宽 | IBM Plex Mono / JetBrains Mono / Consolas | 仅 ID、cron、时间 |

Tailwind（Agent 页）映射：`--primary` 等 HSL 分量对齐 `#2e74a8`（约 `206 57% 42%`）。

## 4. 页面骨架（全屏铺满）

门户壳（`Main.vue`）已提供左侧菜单 + 右侧 iframe。子页必须：

- **禁止**业务主区 `max-width` + `margin: 0 auto` 居中留白。
- **禁止**再套一层缩窄「高级感」容器。
- 使用 `ops-page`：宽高铺满 iframe（`width/height: 100%`，`min-width: 0`）。
- 门禁/登录小卡可保留窄宽；表格与执行区必须全宽。

详见 [admin-fullscreen-layout-plan.md](./admin-fullscreen-layout-plan.md)。

### 4.1 定时任务（CRUD / 列表）

```
ops-page（全宽，嵌入门户）
├── ops-header（标题 + 刷新）
├── ops-summary（可选概览条）
├── ops-filter（筛选）
└── ops-table-wrap（表格主导，铺满）
```

### 4.2 Agent（执行 + 查询）

```
ops-page（全宽，禁止 narrow 居中）
├── ops-header（标题 + 说明书/日期/状态）
├── ops-panel 执行：指令列表 → 参数 → 主按钮
├── ops-panel 执行反馈
└── ops-panel 查询：定时概览 + 历史筛选表
```

## 5. 组件约定

| 区域 | 约定 |
|------|------|
| 按钮 | 主操作 `type="primary"` / `.ops-btn-primary`；危险操作用 outline danger；圆角 6–8px。实心主色只覆盖非 plain；`plain` 必须浅底 + 主色字，禁止蓝字蓝底 |
| 筛选条 | 白底 + 边框 + 内边距 10–12px；控件一排，窄屏换行 |
| 表格 | `border` + `stripe`；空态文案中文；加载用 `v-loading` |
| 状态徽标 | `.ops-badge--ok|off|run|fail`，圆角胶囊，有文字 |
| 指令卡 | 单层边框；选中：`border-primary + primary-soft`；禁用 dim |
| 空/错/门禁 | `.ops-empty` / `.ops-alert--danger` / `.ops-gate` 统一样式 |

## 6. 状态与响应式

- **加载**：表格/列表 `v-loading`；按钮 `:loading`
- **空**：明确「暂无…」，非报错红
- **错误**：红边提示条 + 可操作（重试/回门户）
- **悬停**：行/卡 `border` 或底色轻微变化，无放大动画
- **焦点**：`outline: 2px solid var(--ops-primary); outline-offset: 2px`
- **窄屏（≤900px）**：筛选控件 100% 宽；指令卡单列；页头操作换行

## 7. 反模式（禁止）

- 全宽深色页头当主视觉、backdrop-blur 玻璃条
- 径向/多层渐变背景装饰
- 层层嵌套卡片、过大圆角（≥16px）、荧光/霓虹
- 为美观替换 Element Plus / 引入 React shadcn 组件树

## 8. 涉及文件

| 文件 | 动作 |
|------|------|
| `docs/dev-handbooks/ops-workbench-ui.md` | 本规范（新建） |
| `budget/src/styles/ops-workbench.css` | 共享 token + 布局类（新建） |
| `budget/src/styles/shadcn.css` | token 对齐门户主色 |
| `budget/tailwind.config.js` | content 含两页；颜色映射 |
| `budget/src/pages/scheduledTasks/main.js` | 引入 `ops-workbench.css` |
| `budget/src/pages/scheduledTasks/views/Home.vue` | 类名/样式对齐 |
| `budget/src/pages/agentCommand/main.js` | 引入共享样式 |
| `budget/src/pages/agentCommand/views/Home.vue` | 页头/面板/状态对齐 |
| `docs/dev-handbooks/scheduledTasks.md` / `agentCommand.md` | 补一句指向本规范 |

## 9. 验收清单

- [ ] 两页主色、边框、圆角、页头字号一致
- [ ] 定时任务：概览 → 筛选 → 表，无多余装饰渐变
- [ ] Agent：执行区与查询区同面板语言；选中卡清晰
- [ ] 加载/空/错误/悬停/焦点可辨
- [ ] 浏览器实页截图核对
