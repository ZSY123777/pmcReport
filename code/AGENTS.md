# UI 设计指南

> **设计类型**: App 设计（应用架构设计）
> **确认检查**: 本指南适用于可交互的应用/网站/工具。

> ℹ️ Section 1 为设计意图与决策上下文。Code agent 实现时以 Section 2 及之后的具体参数为准。

## 1. Design Archetype (设计原型)

### 1.1 内容理解

- **目标用户**: 项目运营团队，PC端高频操作自动化指令、追踪执行状态
- **核心目的**: 高效执行、状态可控、历史可溯
- **情绪基调**: 冷静专注 / 避免焦虑混乱

### 1.2 设计方向

- **Design Style**: Grid 网格 — 企业自动化工具需精确秩序感，锐利边框+等宽数字强化数据可信度
- **Application Type**: Tool (工作台 + 配置页) — 主工作台无全局导航、垂直流式布局；指令配置为独立 /config 管理页
- **Aesthetic Direction**: 冷静蓝灰基底 + 高对比语义色 + 精密网格秩序感

## 2. Color System (色彩系统)

**色彩关系**: 钢蓝主色 + 冷灰白底 + 深墨文字 + 三态语义色
**配色设计理由**: 运营工具需长时间专注，冷灰蓝降低视觉疲劳；语义色高饱和确保状态一秒可读
**主色推导**: 钢蓝(H:215)传达工业精密感，区别于通用SaaS蓝，契合BOM/工单等业务对象
**使用比例**: 70% 冷灰白底 / 20% 卡片边框分割 / 10% 主色+语义色点缀关键操作与状态

### 2.1 主题颜色

| Token                | HSL 值                  | 说明                          |
| -------------------- | ----------------------- | ----------------------------- |
| `background`         | hsl(216 20% 97%)        | 冷灰白页面底色                |
| `card`               | hsl(0 0% 100%)          | 纯白卡片容器                  |
| `foreground`         | hsl(215 25% 12%)        | 深墨主文字                    |
| `muted-foreground`   | hsl(215 15% 48%)        | 次要说明文字                  |
| `primary`            | hsl(215 65% 48%)        | 钢蓝主操作色                  |
| `primary-foreground` | hsl(0 0% 100%)          | 主按钮文字                    |
| `accent`             | hsl(216 18% 94%)        | hover/focus/skeleton 反馈背景 |
| `accent-foreground`  | hsl(215 25% 18%)        | accent 上文字                 |
| `border`             | hsl(215 18% 88%)        | 卡片/表格/输入框边框          |

### 2.2 导航区配色

无全局导航，不适用。

### 2.3 语义颜色

| 用途     | HSL 值                  | 衍生说明                     |
| -------- | ----------------------- | ---------------------------- |
| 成功/完成 | hsl(152 60% 42%)        | 绿，用于步骤条终态/状态标签  |
| 执行中   | hsl(215 70% 55%)        | 亮钢蓝，步骤条当前节点高亮   |
| 失败/错误 | hsl(0 72% 51%)          | 红，错误提示/重试按钮/状态标签 |
| 排队中   | hsl(215 12% 68%)        | 中性灰蓝，未激活步骤         |

## 3. Typography (字体排版)

- **Heading**: Inter, "PingFang SC", "Microsoft YaHei", sans-serif
- **Body**: Inter, "PingFang SC", "Microsoft YaHei", sans-serif
- **Mono**: JetBrains Mono, "SF Mono", Consolas, monospace (执行ID/时间/编号)
- **字体策略**: 英文标题用 Inter Medium/Bold 建立层级；中文回退苹方/微软雅黑保障可读性；所有ID/时间戳/周期字段强制等宽字体确保对齐扫描效率

## 4. Layout Strategy (布局策略)

- **导航意图**: 主工作台无全局导航，五模块垂直流式排列、模块间 `space-y-5/6` 分隔；指令配置页（/config）经工作台页头右上「指令配置」入口进入，配置页左上角返回按钮回工作台，两页共用深墨色页头横幅
- **页面架构**: PC端单栏工作面，`max-w-4xl` 居中，左右留白呼吸
- **响应式**: 桌面优先；移动端指令卡片改为单列堆叠，表格横向滚动

## 5. Visual Language (视觉语言)

- **形态参数**: 圆角 `rounded-sm (2px)` · 阴影 `shadow-none` · 间距基调 `compact`
- **识别签名**: 全界面2px锐角 + 1px实线边框分割 + 等宽字体数据字段
- **装饰策略**: 无装饰图形；仅靠边框、间距、字重建立层级
- **动效原则**: 步骤条节点切换 200ms ease-out；折叠展开 250ms
- **可及性**: 正文对比度 ≥ 4.5:1；语义色标签配深色文字变体；Focus ring 2px offset primary

## 6. Component Principles (组件原则)

- **状态完整性**: Button/Input/Card/Steps 覆盖 Default/Hover/Focus/Active/Disabled；失败态红色边框+文字双重反馈
- **层级清晰**: Primary 按钮实心填充；Ghost 按钮仅 hover 显 accent 背景；步骤条当前节点 primary 填充+白字，已完成节点 success 描边
- **一致性**: 所有表格行高统一 `h-12`；状态标签统一胶囊形 `rounded-full px-2.5 py-0.5 text-xs font-medium`；折叠面板标题左侧箭头图标旋转指示状态

## 7. Image Direction (图片与视觉资产)

- **Image Role**: 无强制图片需求
- **Image Art Direction**: 无
- **Image Prompt Keywords**: 无
- **Image Avoidance**: 禁止插图/图标装饰/渐变背景；纯靠排版与色彩建立专业感

## 8. 应避免 (Anti-patterns)

- ❌ 使用大圆角或柔和阴影弱化工业工具的精密感
- ❌ 语义色仅靠颜色区分而无文字/图标辅助（色盲不可访问）
- ❌ 历史记录/定时任务表格在移动端强制换行导致数据断裂（应横向滚动保完整）