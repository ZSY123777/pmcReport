# 开发阶段

严格按 MVP 推进，不要一次做完整 Agent。

## Phase 1 — Windows Executor 手脚

- [x] `/screenshot`
- [x] `/mouse/*`
- [x] `/keyboard/*`
- [x] Token、requestId、actionId 幂等

验收：Ubuntu/本机请求截图，返回 base64 图片。

## Phase 2 — 远程 Action

- [x] click / type / press / hotkey 经 HTTP 执行并回传结果

## Phase 3 — OCR 在 Ubuntu

- [x] RapidOCR：文字 + bbox + confidence
- [x] `find_text("登录")`

## Phase 4 — click_text

- [x] 截图 → OCR → 中心点 → `/mouse/click`

## Phase 5 — Vision

- [x] 可选 Vision API
- [x] 无 Key 时回退 OCR

下一步：接入实际界面理解模型，补图片模板匹配。

## Phase 6 — LLM Planner

- [x] 百度搜索规则技能（无 LLM 可跑 Demo）
- [ ] 通用自然语言拆解依赖 `LLM_API_KEY`

## Phase 7 — 闭环

- [x] Observe / Act / Verify / Retry(3) / HUMAN_REQUIRED

## Phase 8 — 对接现有后端

- [x] `POST /tasks` `{taskId, instruction}`
- [x] 完成后返回 `{taskId, status, filePath}`
- [x] poi-service `POST/GET /poi-api/agent/commands`（飞书妙搭入口）

## 最终目标

```text
打开SAP，查询昨天的销售数据并导出Excel
```

SAP 路径优先 UI Automation，其次 OCR，再次 Vision。登录密码走 Credential Manager。
