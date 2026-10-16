# 全屏后台布局改造计划（渐进式）

> 依据用户《Web 后台管理系统：全屏布局与 UI/UX 统一改造规范》。  
> 冲突以当前代码为准；本计划只描述分析结论与分阶段动作。

## 1. 项目分析结论

| 项 | 现状 |
|----|------|
| 技术栈 | Vue 3 + Vue Router + Element Plus；MPA（`budget`，vue-cli） |
| 门户壳 | `budget/src/pages/budget/views/Main.vue`：左侧菜单 + 右侧 `iframe` 工作区，已是 Flex 全宽结构 |
| 鉴权壳 | `FileVaultAuthShell` + `main-paper-theme`（纸暖色顶栏） |
| 菜单 | 权限驱动分组、`el-menu`、可拖宽（默认 220）、可折叠；逻辑不可改 |
| 子页 | 各 MPA（`scheduledTasks`、`agentCommand` 等）经 iframe 加载 |
| 留白根因 | Agent 页使用 `ops-page--narrow`（`max-width: 64rem; margin: 0 auto`）在 iframe 内居中；部分其它页也有独立 `max-width` |
| 设计分裂 | 门户纸暖色 / ops 冷灰蓝 / 个别页自有主题并存 |

**结论**：不要重写门户壳；优先消灭子页居中限宽，统一 ops Token 与全宽规则，再逐步收敛视觉。

## 2. 改造计划

### 第一阶段（本次实施）

1. 更新全局规范：`ops-workbench-ui.md` 增加全屏禁令与布局验收。  
2. 删除 Agent 页窄版居中；`ops-page` 默认铺满工作区。  
3. 微调门户 `main-main`/`main-panel` 内边距，iframe 区尽量贴边铺满。  
4. Token：ops 与门户主色对齐 `#2e74a8` / 侧栏蓝系，避免两套主色打架。  
5. 验收：`/main/` 打开定时任务、Agent；核对无左右大留白、菜单折叠后主区变宽。

### 后续阶段（不在本次一次做完）

- 逐页清除 `scriptVault` / `webFetch` 等 `max-width + margin:auto`（高频页优先）。  
- 门户顶栏纸暖色与 ops 冷灰是否完全合一（需产品确认，避免误伤外发泰国等专题页）。  
- 窄屏抽屉式侧栏（当前已有折叠+热区，可增强）。

## 3. 涉及文件（本次）

| 文件 | 动作 |
|------|------|
| `docs/dev-handbooks/admin-fullscreen-layout-plan.md` | 本计划 |
| `docs/dev-handbooks/ops-workbench-ui.md` | 补全屏布局条款 |
| `budget/src/styles/ops-workbench.css` | 去掉 narrow 居中；全宽高度 |
| `budget/src/pages/agentCommand/views/Home.vue` | 去掉 `ops-page--narrow` |
| `budget/src/pages/budget/views/Main.vue` | 主区内边距/面板边框微调（不改菜单逻辑） |
| `budget/src/pages/scheduledTasks/views/Home.vue` | 确认全宽、高度铺满 |

## 4. 风险点

| 风险 | 缓解 |
|------|------|
| 改 Main.vue 样式影响外发泰国/产销嵌入 | 只动通用 padding/panel，不动 outTH 专用 class |
| 纸暖主题与 ops 冷灰并存 | 本次不强行改顶栏品牌色，只统一工作区铺满与主色变量 |
| 表单页需要窄测宽（如登录） | 门禁卡可保留 `max-width: 420px`；业务主区禁止 |
| 一次改全部 MPA 过大 | 明确后续债：其它限宽页列清单，不声称全局已全部完成 |

## 5. 预期效果

- 左侧菜单稳定；右侧 iframe 工作区占满剩余宽度。  
- 定时任务 / Agent 子页内容贴满工作区，无居中大留白。  
- 业务逻辑、路由、权限、接口不变。
