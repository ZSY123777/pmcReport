# 项目运营指令执行工作台 — 完整需求文档（可复刻级）

> 版本基准：2026-08-20 线上代码状态。按本文档可完整复刻本应用的前后端功能、数据结构与交互细节。

---

## 1. 应用概述

| 项 | 说明 |
|---|---|
| 应用名称 | 项目运营指令执行工作台 |
| 目标用户 | 项目运营团队（PC 端高频操作） |
| 核心目的 | 高效执行自动化指令（BOM 下载、工单导出、台账导出等）、实时追踪执行状态、历史可溯 |
| 页面架构 | 两个页面：主工作台 `/`（无全局导航，五模块垂直流式）+ 指令配置页 `/config`（工作台页头右上角入口进入，配置页左上角返回） |
| 技术栈 | React 19 + TypeScript + React Router v6 + Tailwind + shadcn/ui（前端）；NestJS 10 + Drizzle ORM + PostgreSQL（后端） |
| 设计风格 | Grid 网格工业精密感：冷灰白底 + 钢蓝主色 + 2px 锐角圆角（rounded-sm）+ 无阴影 + 1px 实线边框分割 + 等宽字体数据字段 |

---

## 2. 主工作台页面（路由 `/`）

页面结构自上而下依次为：**深墨色页头横幅 → 指令选择区 → 执行反馈区 → 定时任务区 → 历史记录区 → 使用说明区**，模块间 `space-y-5` 分隔，整体 `max-w-4xl` 居中。

### 2.1 页头横幅

- 深墨色背景横幅，含应用品牌名、副标题
- 左侧显示当前日期
- 右侧：「系统正常」状态徽标（绿点）+「指令配置」按钮（跳转 `/config`）

### 2.2 指令选择区

**布局**：指令卡片网格（`sm:2 列 / xl:4 列`），每张卡片展示指令名称 + 类型徽章（手动触发 / 定时执行）。

**交互**：
1. 点击卡片选中，选中态高亮（primary 描边）；再次点击其他卡片切换选中
2. 选中的指令若 `needsParams = true`（如 BOM 下载、物料查询），卡片下方展开参数输入框（label 取指令的 `paramLabel`，如"料号"）+「查询」按钮
3. 底部固定「立即执行」主按钮：
   - 未选中指令时禁用
   - 点击后触发执行（见第 5 节执行链路）
   - 执行进行中（触发中/轮询中）时，所有卡片与按钮禁用，防止并发触发
4. 卡片列表数据来源 `GET /api/commands`

### 2.3 执行反馈区

**三步步骤条**（节点：排队中 → 执行中 → 结果）：
- 节点状态：`done`（绿色描边 + 对勾）/ `current`（钢蓝实心填充 + 白字 + 脉冲动画）/ `failed`（红色）/ `pending`（中性灰）
- 节点状态由前端 phase + 后端 status 组合推导；切换动效 200ms ease-out

**状态条**：
- 显示当前进度文案（如"排队中""执行中：xxx""执行成功"）与执行编号（等宽字体）
- 触发失败时显示红色错误提示 +「重试」按钮

**步骤时间线**：
- 数据来源 `GET /api/executions/:executionId/steps`，按时间升序
- 每条含步骤名称、详情、时间戳（等宽字体）；容器可滚动
- 步骤类型分三类：`progress`（进行中，蓝）/ `success`（绿）/ `failed`（红）

**结果操作**（仅终态显示）：
- 成功：「下载文件」按钮（跳转 `resultFileUrl`）+「发送到群」按钮（调用飞书群消息插件，将指令名/执行编号/结果链接发送到指令配置的 `notifyChatId` 群）
- 失败：红色错误区块显示 `failureReason` +「重试」按钮

### 2.4 定时任务区

**表格列（5 列）**：任务名称 / 执行周期 / 下次执行时间 / 上次结果 / 操作

- 数据来源 `GET /api/scheduled-tasks`（返回所有 `type = scheduled` 的指令及最近一次执行状态）
- 上次结果状态徽章：成功（绿）/ 失败（红）/ 未执行（灰）
- 操作列「查看详情」→ 打开 Dialog，展示该指令最近 5 条执行记录（`GET /api/scheduled-tasks/:commandCode/recent-records`）

### 2.5 历史记录区

**可折叠面板**（默认收起；左侧 ChevronDown 图标 180° 旋转指示展开状态，200ms 过渡）。

展开后：
1. **筛选器（4 个）**：指令（下拉）/ 状态（下拉：排队中、执行中、成功、失败）/ 开始日期（DatePicker）/ 结束日期（DatePicker）
2. **表格（10 列）**：执行编号 / 指令名称 / 触发方式（手动/定时）/ 触发人 / 开始时间 / 结束时间 / 状态 / 结果文件 / 失败原因 / 操作
3. **分页**：pageSize = 10，传统分页器
4. **操作**：「查看详情」→ Dialog 展示完整记录（含执行日志、步骤时间线）
5. 数据来源 `GET /api/execution-records?commandCode=&status=&startTime=&endTime=&page=&pageSize=`

### 2.6 使用说明区

- 可折叠面板（默认收起），**首次展开才发起加载**（懒加载 `GET /api/commands`）
- 每条指令一张说明卡：图标 + 指令名称 + 类型徽章 + 描述文本（描述内含使用步骤说明）

### 2.7 通用 UI 规范

- 状态徽章统一胶囊形：`rounded-full px-2.5 py-0.5 text-xs font-medium`；成功绿、失败红、执行中蓝、排队中灰
- 表格行高统一 `h-12`，hover 背景 `bg-accent/60`
- 空态：统一 Empty 组件（图标 + 标题 + 描述）；加载态：Skeleton 骨架屏；错误态：红色边框 + 重试按钮
- 所有执行编号、时间戳使用等宽字体（JetBrains Mono 系）

---

## 3. 指令配置页（路由 `/config`）

### 3.1 列表表格

表格列：指令编码 / 指令名称 / 触发方式 / 执行周期 / 执行 API / 下次执行 / 查询参数 / 结果通知群 / 操作

操作列：编辑（打开表单 Dialog，预填）/ 删除（AlertDialog 二次确认）

### 3.2 新建 / 编辑表单（同一个 Dialog）

| 字段 | 控件 | 校验规则 |
|---|---|---|
| 指令编码 commandCode | 输入框 | 必填；字母开头，仅字母数字下划线；**编辑时不可修改** |
| 指令名称 name | 输入框 | 必填 |
| 触发方式 type | 单选：手动触发 manual / 定时执行 scheduled | 必填 |
| 执行 API 地址 apiUrl | 输入框 | http/https 开头 |
| 是否需要查询参数 needsParams | 开关 | 开启时 paramLabel 必填 |
| 参数标签 paramLabel | 输入框 | needsParams 开启时必填（如"料号"） |
| 执行周期 scheduleCycle | 输入框 | 定时类型必填（如"每周四 09:00"） |
| 下次执行时间 nextRunAt | 日期时间选择器 | 定时类型可选 |
| 结果通知群 notifyChatId | 飞书群选择器 | 可选 |
| 描述 description | 多行文本 | 建议包含使用步骤 |

### 3.3 权限

- 查询接口公开；创建 / 更新 / 删除需登录（后端 `@NeedLogin()`）

---

## 4. 数据模型（PostgreSQL）

### 4.1 command_config（指令配置）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | uuid PK | |
| command_code | varchar(100) 唯一 | 指令编码 |
| name | varchar(255) | 指令名称 |
| type | varchar(20) | manual / scheduled |
| needs_params | boolean | 是否需要查询参数 |
| param_label | varchar(255) | 参数标签 |
| schedule_cycle | varchar(100) | 执行周期描述 |
| next_run_at | timestamptz | 下次执行时间（可空） |
| notify_chat_id | varchar(100) | 结果通知群 ID |
| description | text | 指令说明 |
| api_url | varchar(1000) | 下发接口完整 URL（含 query） |
| status_api_url | varchar(1000) | 状态查询接口完整 URL |
| _created_at / _created_by / _updated_at / _updated_by | 系统字段 | |

### 4.2 execution_record（执行记录）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | uuid PK | |
| execution_id | varchar(100) 唯一 | 执行编号 |
| command_code / command_name | varchar | 冗余指令信息 |
| trigger_type | varchar(20) | manual / scheduled |
| trigger_user | user_profile | 触发人（定时触发为空） |
| started_at / finished_at | timestamptz | 开始/结束时间 |
| status | varchar(20) | queued / running / success / failed，默认 queued |
| result_file_url | text | 成功时的结果文件链接 |
| failure_reason | text | 失败原因 |
| execution_log | text | 执行日志 |

### 4.3 execution_step（执行步骤事件）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | uuid PK | |
| execution_id | varchar(100) | 关联执行编号（索引：execution_id + occurred_at） |
| step_name | varchar(255) | 步骤名称 |
| step_type | varchar(20) | progress / success / failed |
| detail | text | 步骤详情 |
| occurred_at | timestamptz | 发生时间 |

> 写入规则：追加前与最近一条步骤比对，若 step_type + step_name + detail 完全相同则去重跳过。

---

## 5. 执行链路（核心业务逻辑）

### 5.1 触发执行（POST /api/executions）

1. 按 commandCode 查指令配置，不存在返回 404
2. 指令未配置 `api_url` 返回 400（提示配置执行 API 地址）
3. `needsParams = true` 时校验 params 至少有一个非空值，否则 400
4. **调用外部下发接口**：`GET {api_url}`（URL 已含 commandId 等 query；若前端传了 params，追加为额外 query 参数）；请求走**平台内网转发通道**（服务端 `HttpForwarderService`，应用需绑定内网穿透）
5. 从响应中提取执行编号：依次尝试 `executionId` / `execution_id` / `id` / `taskId` / `instanceId`；均无则生成 `{commandCode}-{Date.now()}`
6. 写入 execution_record（status = queued）+ execution_step（"已提交执行"）
7. 返回 `{ executionId, status }`

**错误处理**：转发通道未配置（报错含 jwtToken / proxy/config）→ 502 + 提示"内网转发通道未配置，请先为应用配置内网穿透后再触发执行"；上游超时/不可达 → 对应 502 文案。

### 5.2 状态查询（GET /api/executions/:executionId/status）

1. 记录已是终态（success / failed）→ 直接返回本地数据，不再请求外部
2. 否则取状态查询地址：优先指令的 `status_api_url`，回退 `api_url`
3. `GET {status_api_url}`（状态接口按 commandId 维度查询，与执行编号无关，无需传参）
4. **外部状态映射**：pending/queued → queued；processing/running → running；succeeded/success → success；fail/failed/error → failed；无法识别 → running
5. 兼容驼峰与下划线双命名字段：progressMessage、resultFileUrl、failureReason、executionLog
6. 更新 execution_record（含 updatedAt）；终态时写 finishedAt、resultFileUrl、failureReason
7. 追加步骤事件：progressMessage → progress 步骤；终态 → "执行完成" / "执行失败" 步骤
8. 响应兼容纯文本返回（非 JSON 时整体作为 status 文本解析）

### 5.3 前端轮询状态机

- 轮询间隔 **2000ms**（外部接口建议值）
- 前端 phase：`idle` → `triggering` → `polling` → `terminal`；异常分支 `trigger-error`
- 终态集合：`success` / `failed`；命中后清除定时器
- 重试：失败 / 触发错误时「重试」按钮复用原指令与参数重新走触发 + 轮询

---

## 6. 后端 API 清单

| Method | Path | 用途 | 登录 |
|---|---|---|---|
| GET | /api/commands | 指令列表 | 否 |
| POST | /api/commands | 创建指令 | 是 |
| PATCH | /api/commands/:commandCode | 更新指令（仅更新传入字段） | 是 |
| DELETE | /api/commands/:commandCode | 删除指令 | 是 |
| GET | /api/scheduled-tasks | 定时任务列表（含最近执行状态） | 否 |
| GET | /api/scheduled-tasks/:commandCode/recent-records | 指令最近 5 条执行记录 | 否 |
| POST | /api/executions | 触发执行 | 是 |
| GET | /api/executions/:executionId/status | 查询执行状态（含外部轮询） | 否 |
| GET | /api/executions/:executionId/steps | 步骤时间线 | 否 |
| GET | /api/execution-records | 历史记录分页列表（筛选：commandCode/status/startTime/endTime/page/pageSize，pageSize 默认 10 上限 50） | 否 |
| GET | /api/execution-records/:id | 执行记录详情 | 否 |

统一响应包：成功直接返回数据对象；失败 `{ error: { code, message, details, timestamp } }`。

---

## 7. 初始数据（预置 4 条指令）

| commandCode | 名称 | 类型 | 周期 | 参数 | 下发接口 | 状态查询接口 |
|---|---|---|---|---|---|---|
| bom_download | BOM下载 | manual | — | 需要（料号） | 待配置 | 待配置 |
| material_query | 物料查询 | manual | — | 需要（料号） | 待配置 | 待配置 |
| thursday_work_order_full_download | 周四工单全量下载（icord工单导出） | scheduled | 每周四 09:00 | 无 | `http://10.162.100.175:8081/poi-api/agent/commands/dispatch?commandId=PORTAL-WORKORDER-001&businessType=portal_icord&source=debug_console` | `http://10.162.100.175:8081/poi-api/agent/commands/PORTAL-WORKORDER-001` |
| project_value_analysis_download | 外发泰国台账导出 | scheduled | 每周四 10:00 | 无 | `http://10.162.100.175:8081/poi-api/agent/commands/dispatch?commandId=OUTTH-EXPORT-001&businessType=out_th_export&source=debug_console` | `http://10.162.100.175:8081/poi-api/agent/commands/OUTTH-EXPORT-001` |

每条指令的 description 字段含完整使用步骤文案（选中指令 → 填参数（如需）→ 点击查询/等待定时触发 → 查看结果）。

---

## 8. 外部依赖与集成

| 依赖 | 说明 |
|---|---|
| 内网穿透（anycross） | 外部接口位于客户内网（10.162.100.175），应用必须绑定平台内网代理通道后才能转发；未绑定时触发返回明确的 502 配置提示 |
| 飞书群消息插件 | 「发送到群」功能：客户端调用飞书群消息插件，将指令名、执行编号、结果文件链接发送到指令配置的 notifyChatId 群 |
| 登录态 | 平台内置用户体系；触发人通过 `req.userContext.userId` 获取，前端展示用 UserDisplay 组件 |

## 9. 定时调度说明

当前定时指令的调度由 `command_config` 的 type/scheduleCycle/nextRunAt 字段**描述**，工作台定时任务区据此展示；实际自动下发需由平台自动化任务（cron 触发器，每周四分别调用两条指令的下发接口）承载。复刻时如需自动执行，需创建两个 cron 触发器：`0 9 * * 4`（PORTAL-WORKORDER-001）与 `0 10 * * 4`（OUTTH-EXPORT-001），任务逻辑为调用执行触发服务并写执行记录（trigger_type = scheduled）。

---

## 10. 设计规范摘要（实现时必须遵循）

- **色彩**：背景 hsl(216 20% 97%)；卡片纯白；主文字 hsl(215 25% 12%)；主色钢蓝 hsl(215 65% 48%)；语义色：成功 hsl(152 60% 42%) / 执行中 hsl(215 70% 55%) / 失败 hsl(0 72% 51%) / 排队 hsl(215 12% 68%)
- **字体**：Inter + 苹方/微软雅黑回退；数据字段等宽字体 JetBrains Mono
- **形态**：圆角 rounded-sm（2px）、无阴影、1px 实线边框、紧凑间距
- **动效**：步骤条节点切换 200ms ease-out；折叠展开 250ms
- **反模式**：禁止大圆角/柔和阴影/插图装饰/渐变背景；语义色必须配文字或图标（色盲可及）；移动端表格横向滚动不换行
