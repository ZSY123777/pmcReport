# Agent 框架（给前期介绍用，尽量短）

## 1. 这套东西在做什么

前端发一个任务指令（`instruction`）→ Agent 在桌面上完成“看页面 + OCR/定位 + 点击/下载”→ 返回结果给前端。

## 2. 系统分层（4 个模块）

1. **前端（妙搭助手）**：创建任务 + 轮询结果  
2. **Ubuntu Agent（大脑）**：规划步骤、OCR/定位、调用执行端  
3. **Windows Executor（手脚）**：真实桌面操作（截图/鼠标键盘/Playwright 浏览器自动化）  
4. **业务目标页面**：iPortal / iCoRD / Excel 下载

## 3. 架构流程图（建议直接贴到文档）

```mermaid
flowchart LR
  FE[妙搭助手前端] --> BE[现有业务后端(可选)]
  BE --> UA[Ubuntu Agent<br/>HTTP:18081 /tasks]
  UA --> WE[Windows Executor<br/>HTTP:18080]
  WE --> BROWSER[Chrome / iPortal / iCoRD / Excel]
  UA --> LOGS[任务落盘<br/>data/tasks/<taskId>/]
```

## 4. 任务生命周期（Plan → Observe/Act → Verify）

```mermaid
flowchart TD
  A[POST /tasks<br/>instruction] --> B[plan 生成步骤(15步等)]
  B --> C[for each step: execute]
  C --> D[Observe: screenshot + OCR + DOM候选]
  D --> E[Act: click/open/download via Windows Executor]
  E --> F[Verify: OCR/文本校验]
  F -->|OK| G[SUCCESS/返回 stagedPath]
  F -->|Fail| C
```

## 5. “观察/截图/OCR/定位”怎么串起来

```mermaid
flowchart LR
  S1[Ubuntu: observe()] --> S2[Windows: 截图(mss)]
  S2 --> S3[Ubuntu: OCR/识别文本]
  S3 --> S4[Locator: 找到目标(文本/OCR bbox/DOM)]
  S4 --> S5[执行 click / navigate / download]
```

## 6. 前端怎么接（接口最少要懂这两个）

- `POST http://<agent_host>:18081/tasks`
  - body：`{ taskId, instruction }`
- `GET http://<agent_host>:18081/tasks/<taskId>`
  - 看 `status`，直到 `SUCCESS/FAILED/HUMAN_REQUIRED`

## 7. 执行过程在哪里看（写演示/排查用）

任务目录：

```
D:\report\desktop-agent\ubuntu-agent\data\tasks\<taskId>\
```

- `step.log`：人类可读的步骤日志
- `events.jsonl`：每一步/每个动作的结构化事件（可做前端展示）

> 默认不会把截图图片文件持久化为 png/jpg；日志会记录 OCR 计数、校验结果等。

## 附：可直接打开的流程图页面

你也可以打开（用于前期讲解/演示）：
- `D:\report\budget\public\agent_diagrams.html`

