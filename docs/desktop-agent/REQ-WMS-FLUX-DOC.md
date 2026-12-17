# 需求：撰写《新 WMS（FLUX）材料库存导出 Agent》项目文档

> **文档性质**：给「写作 Agent / 文档 Agent」的交付需求，不是最终对外文档本身。  
> **你要产出的成果**：一篇可粘贴到飞书的项目说明文档（风格接近财务报销 Agent 示例），带目录、技术栈、流程步骤、架构、环境与代码路径，并嵌入操作截图。  
> **产出路径（建议）**：`docs/desktop-agent/WMS-FLUX-MATERIAL-STOCK.md`（同步可再出一版 HTML 便于浏览器预览）。

---

## 1. 任务目标

写一份 **Agent 项目说明文档**，主题为：

**Agent项目 · 新仓库系统（FLUX WMS）材料库存自动导出**

读者：产品 / 业务 / 其他开发 Agent。  
用途：说明「这个 Agent 做什么、怎么跑、页面怎么点、依赖什么、成功标准是什么」。

风格参考图：`wms-flux-doc-assets/ref-doc-style-sample.png`  
（飞书式：标题 + 摘要 + 技术栈表 + 项目介绍 + 核心能力 + 系统架构 + 环境准备 + 核心代码路径；中文简体。）

---

## 2. 必须写出的章节（目录）

写作 Agent **必须**按下列目录组织，可微调标题措辞，但不可缺章：

1. **摘要**（3～6 句）
2. **技术栈**（表格：组件 / 版本或角色 / 用途）
3. **项目介绍**
   - 背景（旧 WMS server21 vs 新 FLUX）
   - 目标与价值
4. **核心能力**（编号列表，至少 5 条）
5. **系统架构**
   - 调用链文字说明
   - 建议补一张简易 Mermaid 流程图（从下发命令 → 导出 → 飞书）
6. **业务触发**
   - `businessType`、关键字、下发 JSON 示例
7. **端到端流程**（Agent 10 步总览）
8. **页面导出操作 SOP（含图）** —— 重点章节，必须嵌图
9. **环境准备与凭证**
10. **核心代码路径**
11. **成功标准 / 验收**
12. **风险与注意点**
13. **相关文档链接**

---

## 3. 业务事实（写作时以此为准，勿臆造）

### 3.1 业务一句话

从公司门户进入 **WMS(新) / FLUX WMS**，打开 **材料库存查询(新-PMC)**，按厂区查询库存，全选后走「导出所选数据 → 确认所有页 → 导出配置 → 后台下载」，得到 Excel，暂存后由 PMC 飞书机器人推群。

### 3.2 标识

| 项 | 值 |
|----|-----|
| businessType | `wms_flux_material_stock` |
| 页面卡片常见名 | WMS材料库存导出（新） |
| 目标页 | 材料库存查询(新-PMC) |
| 系统名 | FLUX WMS |
| 与旧能力区分 | 旧：`wms_material_stock`（server21）；新：本能力（FLUX） |

### 3.3 URL

| 用途 | URL |
|------|-----|
| 门户 | `https://portal.innolight.com:50001/` |
| FLUX 直开 | `https://wms.apps.innolight.com:18888/?culture=zh&ssoclient=WMS` |
| 材料库存路由（实现侧） | `#/C0104_ASN_INVPMC`（文档里可写「直开材料库存查询路由」） |

### 3.4 账号与凭证（只写 credential id，不要写真实密码）

| 系统 | 用户名 | 凭证 ID |
|------|--------|---------|
| iPortal | `jinrong.lai` | `IPORTAL_PASSWORD` |
| FLUX WMS | `E265P4` | `WMS_FLUX_PASSWORD` |

### 3.5 厂区与等待

| 环境 | 厂区 | 等待加载上限 | 轮询 |
|------|------|--------------|------|
| 本地 / dev | 仅 `2000` | 约 10 分钟 | 约每 20 秒识别底栏总数 |
| 生产 / prod | `1000,2000,5000,5001` | 约 20 分钟 | 同上 |

判定有数据：底栏出现「总数 / 总共 / 合计 N」且 **N > 0**；出现「数据加载中」时不得开始全选导出。

### 3.6 触发关键字（命中任一即可规划任务）

- `wms_flux_material_stock`
- `WMS材料库存导出（新）` / `WMS材料库存导出(新)`
- `flux wms`
- `材料库存查询(新-PMC)` / `材料库存查询（新-PMC）`
- `WMS(新)` / `WMS（新）`

### 3.7 下发 JSON 示例（可写进文档）

```json
{
  "commandId": "WMS-FLUX-MATERIAL-STOCK-001",
  "businessType": "wms_flux_material_stock",
  "source": "debug_console",
  "params": {
    "chatId": "（PMC飞书群 chatId，按环境配置）",
    "botKey": "pmc"
  }
}
```

说明：具体 chatId / 飞书推送开关以运行环境配置为准；文档写「由 PMC 导出机器人推群」，不要编造未确认的群号。若需引用旧文档中的群号，请标注「示例/以配置为准」。

### 3.8 运行环境说明

- 方案与外发泰国类似：`ubuntu-agent` 编排 + executor 执行浏览器动作。
- **当前实现现状**：`wms_flux_material_stock` **目前主要依赖 windows-executor**（Playwright 页面动作在 `flux_wms.py`）。文档须如实写，勿写成 Ubuntu 无头已完全对齐。
- 联调入口可参考：`http://localhost:8091/agentCommand/index.html`（卡片「WMS材料库存导出（新）」若已配置）。

---

## 4. Agent 端到端 10 步（必须写进「端到端流程」）

1. 打开或激活 Chrome  
2. 打开 iPortal 门户  
3. 必要时登录 iPortal  
4. 点击「WMS(新)」；失败则直开 FLUX URL  
5. FLUX 登录 `E265P4`（含强制登录 / 选择仓库确认）  
6. 打开菜单 → PMC操作 → 材料库存查询(新-PMC)（也可用功能检索「材料库存查询」选带「新-PMC」项）  
7. 当前厂区勾选目标厂区并点「查询」  
8. 等待库存加载（底栏总数 > 0）  
9. **导出链路**（见第 5 节）并暂存文件  
10. 截图收尾；成功后推 PMC 飞书群  

对应 skill：`desktop-agent/ubuntu-agent/skills/wms_flux_material_stock.py`  
动作实现：`desktop-agent/windows-executor/browser/flux_wms.py`（尤其 `flux_select_all_and_export_download`）

---

## 5. 页面导出 SOP（必须嵌图，这是交付重点）

### 5.1 图片资产（已放仓库，相对本需求文档同目录）

目录：`docs/desktop-agent/wms-flux-doc-assets/`

| 文件 | 图号 | 含义 | 写作时必须说明的要点 |
|------|------|------|----------------------|
| `fig01-page-loading.png` | 图1 | 页面正常尺寸；数据加载中 | 浏览器/页面须正常尺寸（约 100% 缩放）；可见「数据加载中，请稍等…」时不要操作导出 |
| `fig02-data-ready.png` | 图2 | 数据已出；准备全选与导出 | 底栏有总数；表头左侧全选框；工具栏有「导出」 |
| `fig03-export-menu.png` | 图3 | 导出下拉小弹窗 | 点「导出所选数据」，不要点「更多…」 |
| `fig04-confirm-all-pages.png` | 图4 | 信息确认弹窗 | 文案类似「确认对所有页进行操作？」→ 点「确认」 |
| `fig05-export-config.png` | 图5 | 导出配置大弹窗 | 格式默认 Excel-2007(*.xlsx)；点右下角蓝色「导出」 |
| `fig06-bg-download-start.png` | 图6 | 后台下载启动提示 | 点红色「下载」启动后台任务 |
| `fig07-bg-download-progress.png` | 图7 | 后台下载进度 | 等待进度完成；完成后点文件旁「下载」落地；再由 Agent 轮询本机下载目录 |

文风参考（不必嵌进正文，仅参考排版）：`ref-doc-style-sample.png`

### 5.2 导出子步骤编号（必须与下表一致写进文档）

| 步骤 | 操作 | 配图 |
|------|------|------|
| 1 | 浏览器页面正常打开 / 正常尺寸 | 图1 |
| 2 | 数据加载完成（无「数据加载中」，底栏总数>0） | 图2 |
| 2.1 | 勾选**表头行**勾选框（全选） | 图2 |
| 2.2 | 点击上方工具栏「导出」 | 图2 |
| 2.3 | 「导出」下方弹出小菜单 | 图3 |
| 2.4 | 点击「导出所选数据」 | 图3 |
| 2.5 | 弹出「信息」双重确认 | 图4 |
| 2.6 | 确认后出现「导出」配置弹窗 | 图5 |
| 2.7 | 点击弹窗右下角「导出」 | 图5 |
| 2.8 | 出现「后台下载」提示弹窗 | 图6 |
| 2.9 | 点击「下载」启动后台任务 | 图6 |
| 3.0 | 出现/聚焦「后台下载」进度界面 | 图7 |
| 3.1 | 等待加载完成；进度完成后点击文件旁「下载」，Agent 暂存 `.xlsx` | 图7 |

### 5.3 实现侧额外硬约束（写进「风险与注意点」）

- 导出前强制页面缩放 **100%**，避免点错控件。  
- 大数据量必走「后台并行下载」，不能假定同步立刻下完。  
- 未出现「所有页」确认弹窗时，实现允许跳过并继续找导出配置窗（文档可写「通常会出现；偶发未弹窗时 Agent 会继续」）。  
- 不要点错旧菜单「材料库存」；必须是 **材料库存查询(新-PMC)**。  
- 门户入口名称必须是 **WMS(新)**，不要点旧版 WMS。

---

## 6. 技术栈表（写作 Agent 可整理润色，内容覆盖下列项）

| 组件 | 用途 |
|------|------|
| Chrome + Playwright | 有头浏览器自动化 |
| desktop-agent / ubuntu-agent | 任务编排、Skill 规划 |
| windows-executor（当前主路径） | FLUX 页面点击、下载轮询、暂存 |
| poi-service AgentCommand | 命令下发 / 进度 / 飞书推送编排 |
| iPortal | 统一入口 |
| FLUX WMS | 新仓库业务系统 |
| 飞书 PMC 机器人 | 导出文件推群 |
| secrets.env / 凭证库 | `IPORTAL_PASSWORD`、`WMS_FLUX_PASSWORD` |

前端调试页（可选写）：`budget` 多页中的 `agentCommand`。

---

## 7. 核心代码路径（必须列出）

| 路径 | 说明 |
|------|------|
| `desktop-agent/ubuntu-agent/skills/wms_flux_material_stock.py` | Skill：10 步计划 |
| `desktop-agent/ubuntu-agent/models/commands.py` | businessType 与默认 instruction |
| `desktop-agent/windows-executor/browser/flux_wms.py` | FLUX 登录 / 查询 / 导出实现 |
| `desktop-agent/windows-executor/browser/playwright_driver.py` | 动作分发包装（含 flux_*） |
| `docs/desktop-agent/wms-flux-swim-mindmap.html` | 竖向泳道业务说明（可链到） |
| `docs/desktop-agent/BACKEND_HOOK.md` | businessType 枚举说明 |
| `docs/desktop-agent/AGENT_WMS_MATERIAL_STOCK_STEPS.md` | **旧** WMS 文档（对比用，勿混淆） |

---

## 8. 架构叙述要求

至少用文字写清这条链：

```text
下发命令 (businessType=wms_flux_material_stock)
  → ubuntu-agent 匹配 Skill，生成 TaskPlan
  → executor 执行 ensure_app / open_url / login / flux_* 动作
  → FLUX「材料库存查询(新-PMC)」查询并等待
  → 全选导出链路 → 本机下载目录落地 xlsx → 暂存
  → poi-service / 飞书 PMC 机器人推群
```

建议追加 Mermaid：

```mermaid
flowchart LR
  A[命令下发] --> B[ubuntu-agent Skill]
  B --> C[windows-executor Playwright]
  C --> D[iPortal]
  D --> E[FLUX WMS]
  E --> F[材料库存查询新-PMC]
  F --> G[全选导出/后台下载]
  G --> H[暂存 xlsx]
  H --> I[PMC 飞书群]
```

---

## 9. 成功标准（写进验收章节）

- [ ] 能进入 FLUX 并打开「材料库存查询(新-PMC)」  
- [ ] 目标厂区查询后底栏总数 > 0  
- [ ] 完成 2.1～3.1 导出链路，本机得到 `.xlsx`（文件名常含「材料库存」）  
- [ ] 文件暂存成功，并按配置推送到 PMC 飞书群  
- [ ] 文档读者不依赖口述即可按 SOP 理解 Agent 在页面上点了什么  

写作 Agent 自身验收（你写完文档后自检）：

- [ ] 7 张业务截图均已嵌入且图注正确  
- [ ] 未把旧 server21 流程写成新 WMS  
- [ ] 未泄露真实密码  
- [ ] 目录齐全，中文简体，可直接粘贴飞书  

---

## 10. 明确不要做的事

- 不要实现/修改业务代码（本需求只写文档）。  
- 不要编造未在本需求出现的 API、厂区、账号。  
- 不要把「财务报销审核」示例内容抄进正文（那张图只作版式参考）。  
- 不要输出「我无法访问图片」——图片已在 `wms-flux-doc-assets/`，请直接引用相对路径。  

---

## 11. 给写作 Agent 的执行指令（可原样粘贴）

请阅读 `docs/desktop-agent/REQ-WMS-FLUX-DOC.md`，严格按其中事实与目录，撰写最终文档：

1. 输出文件：`docs/desktop-agent/WMS-FLUX-MATERIAL-STOCK.md`  
2. 用 Markdown；图片用相对路径引用 `wms-flux-doc-assets/fig0x-*.png`  
3. 每张业务图下方写 1～2 句图注，对应第 5.2 节步骤编号  
4. 文风：简洁、可交付飞书；技术准确；偏「项目说明 + SOP」  
5. 写完后列出你嵌入了哪些图片、对应哪些步骤，便于人工抽查  

可选加分：再生成 `docs/desktop-agent/WMS-FLUX-MATERIAL-STOCK.html`（自适应、可浏览器打开），内容与 Markdown 一致。

---

## 12. 参考材料索引

| 材料 | 路径 |
|------|------|
| 本需求 | `docs/desktop-agent/REQ-WMS-FLUX-DOC.md` |
| 截图 | `docs/desktop-agent/wms-flux-doc-assets/` |
| 泳道图 | `docs/desktop-agent/wms-flux-swim-mindmap.html` |
| Skill | `desktop-agent/ubuntu-agent/skills/wms_flux_material_stock.py` |
| 导出实现 | `desktop-agent/windows-executor/browser/flux_wms.py` |
| 后端钩子说明 | `docs/desktop-agent/BACKEND_HOOK.md` |
