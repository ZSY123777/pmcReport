# iPortal / iCoRD / 工单信息(苏州) / Excel 导出（业务拆解，15步）

## 1. 前端下发给 Agent 的 instruction（示例口径）

尽量包含这些关键词（便于命中当前 MVP 规则技能）：
- `iPortal` / `iCoRD` / `生产` / `工单信息(苏州)` / `Excel导出`

## 2. 15 步清单（MVP 固定 15 步）

1. 打开或激活 `Chrome`
2. 打开 iPortal 门户
3. 等待门户页面加载
4. 观察门户首页（截图 + OCR）
5. 检测登录状态，必要时登录
6. 等待登录完成
7. 识别并点击 `iCoRD`
8. 等待 iCoRD 新标签页加载
9. 观察 iCoRD 首页（截图 + OCR）
10. 展开「生产」菜单并进入「工单信息(苏州)」
11. 等待工单列表页面加载
12. 观察工单页面（截图 + OCR）
13. 校验页面包含工单信息与 `Excel导出`
14. 点击 `Excel导出` → 复制到暂存目录 staging
15. 导出完成，记录结果

## 3. 业务主流程图（适合做前期介绍）

```mermaid
flowchart TD
  A[portal首页] --> B[登录 if needed]
  B --> C[iCoRD入口]
  C --> D[iCoRD首页]
  D --> E[菜单: 生产 -> 工单信息(苏州)]
  E --> F[校验: 有工单 + Excel导出]
  F --> G[点击 Excel导出 + 下载]
  G --> H[复制到 staging + 返回 SUCCESS]
```

## 4. 在日志里通常能看到什么（对演示很有用）

任务落盘目录：
`D:\report\desktop-agent\ubuntu-agent\data\tasks\<taskId>\`

你会在 `events.jsonl` 或 `step.log` 里看到类似：
- `action: "screenshot"`（并带 `ocrCount`）
- `click_text / navigate_menu`（点击/展开是否成功）
- `verify_screen`（校验是否通过）
- `download_and_stage`（下载并复制到暂存目录）

## 附：主流程图页面

流程图页可直接打开：
`D:\report\budget\public\agent_diagrams.html`

