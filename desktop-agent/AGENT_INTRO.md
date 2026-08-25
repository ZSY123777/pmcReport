# Agent 框架与 iPortal/iCoRD 工单导出业务步骤拆解

## 1. 总体目标（适配妙搭助手前端）

实现一个可被外部调用的桌面自动化 Agent：
- 前端发起自然语言/指令请求
- Agent 在本机（或远端）完成：规划 → OCR/定位 → 点击/下载 → 返回结果
- 任务执行过程可落盘留痕，便于排查与演示

本仓库主要由两部分组成：
- `ubuntu-agent`：Agent 大脑（规划、OCR、状态机、对接 Windows Executor）
- `windows-executor`：Agent 手脚（真实桌面能力：截图/键鼠/浏览器/下载/窗口/文件）

## 2. 架构概览（分层职责）

### 2.1 组件与职责

1) **妙搭助手前端（发指令）**
- 触发任务创建
- 轮询任务状态，拿到最终 `SUCCESS/FAILED`

2) **现有业务后端（可选转发/对接飞书）**
- 负责把前端请求转成 Agent 的任务创建
- 也可以在任务完成后做后续文件上传、通知等

3) **Ubuntu Agent（大脑：规划 + OCR + 下发）**
- 入口：`D:\report\desktop-agent\ubuntu-agent\main.py`
- 运行方式：`python main.py --serve`
- 核心能力：
  - 根据 `instruction` 规划任务步骤（MVP 先匹配规则技能）
  - `observe()`：截图 + OCR + DOM 文本候选
  - 按步骤 `execute()`：调用 Windows Executor 执行动作
  - `verify_screen`：对关键页面进行 OCR/文本校验，失败则重试

4) **Windows Executor（手脚：真实桌面操作）**
- 入口：`D:\report\desktop-agent\windows-executor\main.py`
- 核心能力：
  - 截屏：`windows-executor\screenshot\capture.py`（mss 抓屏）
  - 浏览器自动化：Playwright（Chrome / iPortal / Excel 导出）
  - 鼠标键盘 / 窗口 / 文件：在 Windows 上完成实际交互

### 2.2 接口契约（Ubuntu Agent）

Ubuntu Agent（大脑）提供 HTTP 接口（默认端口 `18081`）：
- `POST /tasks`
  - 入参：`{ "taskId": "...", "instruction": "..." }`
- `GET /tasks/{taskId}`
  - 返回：`status`、进度信息、最终字段（例如下载的 `stagedPath`）

Windows Executor 提供内部动作 API（默认端口 `18080`），由 Ubuntu Agent 调用。

## 3. 任务执行的“框架流程”（通用描述）

一次任务大体经历：
1. `plan`：把自然语言指令转成一个步骤列表（每步是标准 Action）
2. `execute`（循环每一步）
   - 通过 Windows Executor 完成动作（截图、点击、打开网页、下载等）
   - 通过 OCR/DOM 文本做定位或校验
3. `verify`：
   - 关键页面通过 OCR/文本包含关系判断成功与否
4. 成功/失败落盘：
   - 任务最终状态写入 `data/tasks/<taskId>/...`

## 4. 可观测性（在哪里看“执行过程”）

每个任务在固定目录落盘（推荐做前期演示/排查）：

```
D:\report\desktop-agent\ubuntu-agent\data\tasks\<taskId>\
```

你可以看到三个典型文件：
- `step.log`：人类可读步骤日志（每一步标题、下一步、关键动作）
- `events.jsonl`：结构化事件流（每个 Action 的 success/失败、OCR 计数等）
- `task.json`：任务最终状态快照（含 plan、progress、stagedPath 等）

> 关于“图片”：当前实现主要把截图用于 OCR/定位计算，
> 默认不会把截图 PNG/JPG 持久保存为文件；但“截图发生了 + OCR 结果数量/校验结果”会写入事件日志。

## 5. 具体业务步骤拆解（iPortal / iCoRD / 工单信息(苏州) / Excel 导出）

当前 MVP 的该业务流程对应技能：`skills/portal_icord.py`

该任务的规划步骤数固定为 **15 步**（可在日志里看到 `1/15 ... 15/15`）：

1. 打开或激活 `Chrome`
2. 打开 iPortal 门户
3. 等待门户页面加载
4. 观察门户首页（截图）
5. 检测登录状态，必要时输入账号密码登录
6. 等待登录完成
7. 识别并点击 `iCoRD` 入口
8. 等待 iCoRD 新标签页加载
9. 观察 iCoRD 首页（截图）
10. 展开「生产」菜单并进入「工单信息(苏州)」
11. 等待工单列表页面加载
12. 观察工单页面（截图）
13. 确认页面包含工单信息与 Excel 导出按钮（OCR/文本校验）
14. 点击 `Excel导出`，复制到暂存目录（模拟后续上传）
15. 导出完成，记录结果（截图）

### 5.1 在 `events.jsonl` 中能看到哪些关键事件

典型事件包括：
- `action: "screenshot" result: "SUCCESS" ocrCount: xxx`
- `action: "click_text" result: "SUCCESS"`（点击按钮/菜单文字）
- `action: "navigate_menu" result: "SUCCESS"`（展开侧边菜单）
- `action: "verify_screen" result: "SUCCESS"`（页面校验通过）
- `action: "download_and_stage" result: "SUCCESS"`（下载并复制到 staging）

## 6. 适配妙搭助手前端的“演示建议”

前端层可用同一套流程演示：
1. 点击“开始 OCR/工单导出”
2. 调用 `POST /tasks` 创建任务
3. 轮询 `GET /tasks/<taskId>` 展示进度（例如 `EXECUTING` + 步骤描述）
4. `SUCCESS` 后展示 `stagedPath`，并把文件交给你们原有飞书/上传链路

