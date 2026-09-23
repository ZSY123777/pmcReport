# SAP ZPPR041 · 物料库存综合查询 — Agent 业务交接文档

> **给下一位开发者**：本文是完整接力入口。业务口径、关键词、截图步骤、推送逻辑、已改代码与待办都在这里。  
> 对照已落地业务可看：`AGENT_PORTAL_ICORD_STEPS.md`、`skills/portal_icord.py`、`skills/out_th_export.py`。  
> 截图目录：[`docs/sap_zppr041/`](./docs/sap_zppr041/)

**当前状态（2026-09-22）**

| 项 | 状态 |
|---|---|
| 业务步骤骨架（本文） | ✅ |
| Phase1 截图步骤（图1→图4，做到打开 ZPPR041） | ✅ 已写入本文 + skill |
| 测试台卡片（agentCommand） | ✅ `ready=true`，可下发联调 Phase1 |
| skill / planner | ✅ `skills/sap_zppr041.py` + `businessType=sap_zppr041` |
| 自定义动作 | ✅ `sap_open_connection` / `sap_wait_login_dialog` / `sap_login_failover` / `sap_open_zppr041` |
| 联调实跑（2026-09-22） | 🟡 双击 `in office` ✅；OCR 点用户/口令粘贴 ✅（多「用户」取离「口令」最近）；打开 ZPPR041 待继续 |
| Phase2：料号-RD / 勾选研发OPR / 去#版 / 导出 / 推送 | ❌ 未做 |

---

## 1. 业务一句话

每周从 **SAP（优先 SUNJ；登录失败或账号占用则 LIUHX）** 打开 **ZPPR041（生产综合报表查询 → 物料库存综合查询）**，用 **料号-RD** 物料号查询（勾选 **查询研发 OPR**），整理 **去 # 版**，导出后暂存，由 **PMC 机器人** 推 MC 群（报表名含 **【SAP】**）。是否推送：`botNotify → Agent推送`。

---

## 2. 关键词速查

### 2.1 业务 / GUI 关键词（来自实机截图）

| 关键词 | 值 / 含义 |
|---|---|
| SAP Logon 窗口 | **SAP Logon 740** |
| 连接项（双击） | 右侧列表 **`in office`**（系统 ID `PRO`，组/服务器 `10.160.0.25`，实例 `01`） |
| 登录客户端 | **800**（生产；信息区也写了 600=QAV） |
| 账号 1 | `SUNJ` + 凭证 `SAP_SUNJ_PASSWORD` |
| 账号 2 | `LIUHX` + 凭证 `SAP_LIUHX_PASSWORD` |
| 登录字段 | **客户端 / 用户 / 口令 / 登录语言** |
| 占用弹窗标题 | **多次登录许可信息** |
| 占用时选择 | **第2项**「继续此登录，但是不结束系统中其他任何登录」→ OCR 复核已选中 → 点右下角绿色 ✔（禁止第1/第3项） |
| 登录成功主页 | **SAP 轻松访问**（标题含「用户菜单 …」） |
| 菜单文件夹 | **生产综合报表查询** |
| 菜单子项 | **ZPPR041-物料库存综合查询**（也可事务码 `ZPPR041` / `/nZPPR041`） |
| 料号来源（Phase2） | **料号-RD** 表物料号 |
| 查询勾选（Phase2） | **查询研发 OPR** |
| 整理（Phase2） | **去 # 版** |
| 推送 | PMC / `botKey=pmc` / Agent推送 Tab |

### 2.2 代码标识

| 关键词 | 值 |
|---|---|
| `commandCode` | `sap_zppr041_stock_query` |
| `commandId` | `SAP-ZPPR041-001` |
| `businessType` | `sap_zppr041` |
| skill | `ubuntu-agent/skills/sap_zppr041.py` |
| 登录复合动作 | `sap_login_failover` |
| 打开报表复合动作 | `sap_open_zppr041` |
| 旧占位枚举 | `sap`（勿当本业务） |

### 2.3 飞书推送（已落地，Phase2 才用到）

| 关键词 | 值 |
|---|---|
| feature 配置载体 | `agent_export` |
| 默认发信 bot | `pmc`（`META=__agent_sender_bot_key__`） |
| API | `PUT /feishu/pmc-notify/agent-push` |
| 服务 | `AgentFeishuFileService.resolveAgentExportBot()` |

---

## 3. Phase1 实机步骤（图1 → 图4）— **当前已实现到此**

### 图1 · SAP Logon：双击 `in office`

![图1 SAP Logon](./docs/sap_zppr041/01_sap_logon_in_office.png)

1. 启动/激活 **SAP Logon 740**
2. 左侧选中 **连接**
3. 右侧列表找到 **`in office`** → **双击**
4. 等待弹出登录窗（图2）

### 图2 · 登录窗：填账号口令，Enter

![图2 登录](./docs/sap_zppr041/02_sap_login.png)

1. 确认 **客户端 = 800**（一般已带出）
2. **用户** 输入 `SUNJ`（框常为黄底焦点）
3. **口令** 用凭证键入（禁止明文进仓库）
4. **Enter** 触发登录
5. 可能出现图3；否则进图4

### 图3 · 多次登录许可信息 → 选第2项 + 绿勾

![图3a 弹窗全貌](./docs/sap_zppr041/03a_multi_logon_dialog.png)

![图3b 第2项文字](./docs/sap_zppr041/03b_multi_logon_option2.png)

![图3c 右下角绿色 ✔](./docs/sap_zppr041/03c_multi_logon_green_check.png)

业务规则（Enter 后多层 OCR）：

1. **可能直接进轻松访问** → 跳过弹窗，继续后续步骤  
2. 若出现 **多次登录许可信息**：
   - OCR 识别第2项全文：**继续此登录，但是不结束系统中其他任何登录**（图3b）
   - **禁止**第1项「…结束系统中其他登录」、第3项「终止此次登录」
   - 点击第2项左侧单选后，**再次 OCR + 像素复核**确认第2项已选中
   - 复核通过后才点右下角 **绿色 ✔**（图3c红圈），正式进系统  
3. **识别不到 / 复核失败**：不乱点，立即停止，截图并记入 step 日志  
4. 仍停在登录窗且无弹窗（如口令错误）→ 再试下一账号 `LIUHX`

### 图4 · 轻松访问：打开 ZPPR041

![图4 轻松访问](./docs/sap_zppr041/04_easy_access_menu.png)

1. 确认标题含 **SAP 轻松访问** / **用户菜单**
2. 左侧用户菜单中找到文件夹 **生产综合报表查询**（可能需滚动；当前截图未滚到该文件夹）
3. 展开后双击 **ZPPR041-物料库存综合查询**
4. **回退方案**（skill 已做）：菜单找不到时输入事务码 `/nZPPR041` + Enter  
5. **本阶段到此结束**（尚未查询/导出）

---

## 4. 端到端逻辑（Phase1）

```text
ensure_app(saplogon)
  → 双击「in office」
  → sap_login_failover:
        试 SUNJ → Enter
          ├─ 轻松访问? → 成功
          ├─ 多次登录? → OCR选第2项 → 复核 → 绿勾 → 轻松访问
          ├─ 识别失败? → 截图停止（不乱点）
          └─ 仍登录窗? → 试 LIUHX（同上）
  → sap_open_zppr041:
        滚动找「生产综合报表查询」→ 双击 ZPPR041…
          └─ 失败则 /nZPPR041
  → verify 物料库存/ZPPR041 → SUCCESS（Phase1）
```

完整周报链路（含推送）见文末流程图；查询以后为 Phase2。

```mermaid
flowchart TD
  A[SAP Logon 740] --> B[双击 in office]
  B --> C[登录窗 客户端800]
  C --> D[SUNJ + 口令 Enter]
  D -->|直接进| G[轻松访问]
  D -->|多次登录| E[OCR选第2项并复核]
  E --> E2[点右下角绿色✔]
  E2 --> G
  D -->|仍登录窗| F[LIUHX + 口令 Enter]
  F -->|成功/弹窗同左| G
  D -->|OCR失败| X[截图停止]
  E -->|复核失败| X
  G --> H[文件夹 生产综合报表查询]
  H --> I[ZPPR041-物料库存综合查询]
  I --> J[Phase1 结束]
  J -.->|Phase2| K[料号-RD / 研发OPR / 去#版 / 导出 / PMC推送]
```

---

## 5. Agent 步骤表（与 skill 对齐）

### 5.1 完整 Phase1（`businessType=sap_zppr041`，共 11 步）

| # | 步骤 | action | 说明 |
|---|---|---|---|
| 1 | 打开/激活 SAP Logon 740 | `ensure_app` name=`saplogon` | **只启 saplogon，不应开 Chrome** |
| 2 | 短暂等待 | `wait` 0.4s | |
| 3 | 双击 `in office` | `sap_open_connection` | UIA 定位连接项 |
| 4 | 等待登录窗 | `wait` 1.2s | |
| 5 | 确认登录界面 | `sap_wait_login_dialog` | 窗口标题 `SAP` |
| 6 | SUNJ→占用终止→LIUHX | `sap_login_failover` | OCR 认「用户」+「口令」；多「用户」取**离口令最近**；Ctrl+A/V 粘贴；Enter |
| 7 | 等待主页 | `wait` 1.0s | |
| 8 | 确认轻松访问 | `sap_wait_login_dialog` | 标题含轻松访问/用户菜单 |
| 9 | 打开 ZPPR041 | `sap_open_zppr041` | 菜单或事务码 `/nZPPR041` |
| 10 | 等待查询页 | `wait` 1.0s | |
| 11 | 确认查询页 | `sap_wait_login_dialog` | ZPPR041/物料库存 |

### 5.2 快捷：只登录（`instruction` 含 `from_login`）

| # | 步骤 | action |
|---|---|---|
| 1 | 确认登录窗 | `sap_wait_login_dialog` |
| 2 | 填账密登录 | `sap_login_failover` |
| 3 | 确认主页 | `sap_wait_login_dialog`（轻松访问） |

### 5.3 快捷：只到双击连接（`to_connection`）

| # | 步骤 | action |
|---|---|---|
| 1 | 打开 SAP Logon | `ensure_app` saplogon |
| 2 | 等待 | `wait` |
| 3 | 双击 in office | `sap_open_connection` |

实现文件：

- `ubuntu-agent/skills/sap_zppr041.py`
- `ubuntu-agent/agent/executor.py`（`_sap_login_failover` / `_ocr_user_nearest_password` / `_sap_open_zppr041`）
- `ubuntu-agent/agent/planner.py` / `models/commands.py`

**关于浏览器**：SAP 流程不需要 Chrome。若曾弹出浏览器，是 `observe()` 误调 `browser/snapshot` 拉起了 Playwright；已改为「浏览器未打开则跳过 DOM」，SAP 只走截图 OCR + 键鼠。

---

## 6. 联调方式

```http
GET /poi-api/agent/commands/dispatch?commandId=SAP-ZPPR041-001&businessType=sap_zppr041&source=debug_console
GET /poi-api/agent/commands/SAP-ZPPR041-001
```

或测试台选 **SAP物料库存综合查询** → 立即执行。

前置：

1. 本机已启 **windows-executor :18080** + **ubuntu-agent :18081**
2. `.env`（gitignored）含 `SAP_SUNJ_PASSWORD` / `SAP_LIUHX_PASSWORD`
3. OCR 可用更稳（RapidOCR）；否则依赖 UIA 名称匹配

### 进度怎么看

| 入口 | 看什么 |
|---|---|
| **Agent 指令测试台**（budget `agentCommand`） | 「执行反馈」下的 **步骤进度** 清单：每步 ○待执行 / …执行中 / ✓成功 / ×失败，并带明细日志 |
| `GET .../agent/commands/{commandId}` | `progress.steps[].status` = `pending\|running\|success\|failed`，`progress.log` 为可读摘要 |
| Agent 本机文件 | `ubuntu-agent/data/tasks/{commandId}/step.log`、`events.jsonl`、`task.json` |
| Agent 控制台 | 打印 `========== 步骤 i/n：… ==========`，结束时 `✓ 步骤成功` / `× 步骤失败` |

---

## 7. 飞书「Agent推送」（Phase2 用）

与外发泰国 `outth_form` 独立。配置页 Tab **Agent推送**：是否推送 / 凭证机器人（默认 pmc）/ 推送群。  
详见历史实现：`FeishuPmcNotifyConfigService.saveAgentPushConfig`。

---

## 8. Phase2 待办（下一步你可继续填）

1. 查询页：粘贴 **料号-RD** 物料号（来源路径待定）
2. 勾选 **查询研发 OPR** → 执行查询
3. **去 # 版**（GUI 还是导出后 Excel？）
4. 导出文件名含 **【SAP】** → staging
5. 走 Agent推送 → PMC → MC 群
6. 测占用弹窗、LIUHX 切换、菜单滚动找不到时的事务码回退

---

## 9. 安全

- 密码只进本机 `.env` / Credential Manager，**禁止提交 Git**
- 聊天里出现过的口令视为已暴露，建议轮换

---

## 10. 修订记录

| 日期 | 说明 |
|---|---|
| 2026-09-22 | 初稿：骨架 + Agent推送模块 |
| 2026-09-22 | 据实机图1–4 固化 Phase1；实现 skill/动作；测试台 ready=true；截图入库 `docs/sap_zppr041/` |
| 2026-09-22 | 联调：UIA 双击 `in office` 成功；登录窗靠窗口标题 `SAP` 识别（标签无 Name）；进主页仍需消多重 SAP 窗/核对凭证与占用弹窗 |
| 2026-09-22 | **中英文输入法**：账密改为关 IME + 剪贴板粘贴，避免 `SUNJ` 被打成 `SUNJ啊Su南京`；登录前 Ctrl+A/Delete 清脏串 |
