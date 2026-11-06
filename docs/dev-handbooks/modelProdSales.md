# 机种产销（ModelProdSales）开发手册

> **目录约定**：本手册归属 docs/dev-handbooks/modelProdSales.md（全页索引见 [README.md](./README.md)）。

> 整理自近期会话约定与现行代码，作为改本域时的**产品/工程规则源**。  
> 操作说明以页内「操作说明」+ 泳道图为准；公式细项另见 `ModelProdSales-项公式规则.md`、`ModelProdSales-week-month.md` 等。  
> 冲突时以**当前代码**为准，并回写本文。

---

## 1. 代码与文档落点

| 层 | 路径 |
|----|------|
| 前端页 | `budget/src/pages/modelProdSales/`（主页 `views/Home.vue`，API `api/poi.js`） |
| 后端 | `poi-service/.../com/poi/modelprodsales/`（`ModelProdSalesController` / `ServiceImpl`） |
| 门户授权 | `PortalPageCatalog`：`modelProdSales` / `modelProdSalesManager` |
| 操作说明 | 页内 `OpsGuideDialog.vue`；泳道 HTML：`budget/public/docs/model-prod-sales-*-swim-mindmap.html`（及 `docs/` 副本） |
| 本地改后端 | 收尾按 `.cursor/skills/local-restart-backend` 重启 `poi-service`（:8081） |

---

## 2. 六步业务（开发边界）

| 步 | 名称 | 要点 |
|----|------|------|
| 一 | 公共数据 | 须含 `PCS_DP_DETAIL` 等坑位 |
| 二 | 项目信息 | 主数据 → 按月生成**填写模板**；项目号与 PCS 匹配仅作字段补全，**未匹配仍写入**并弹提醒（不阻断） |
| 三 | 个人填写 / 月集成 | 上传取<strong>第一个 Sheet</strong>（不验名）→ 表头+数据行强校验 → 月集成 bundle |
| 四 | 产销表产出 | **直接生成区**（公式/数据）+ **手改区**；可确认、下载、**生成下月** |
| 五 | 已确认 | 人 + 月唯一；取消确认后才能再确认/删源 |
| 六 | 产销汇总（终表） | **仅管理用户**可执行；普通用户可看**汇总历史** |

目标月一律用 `yyyy-MM`（`collectPeriod` / `sheet_name`）。

---

## 3. 权限（会话硬约定）

### 3.1 两个门户 pageKey

| pageKey | 展示名 | 能力 |
|---------|--------|------|
| `modelProdSales` | 产销汇总（普通） | 仅本人上传/生成数据；可走 1～5 步；**可看**第六步终表历史 |
| `modelProdSalesManager` | 产销汇总（管理） | **含普通全部能力** + 看全部人数据 + **可执行汇总** / 清历史等管理操作 |

- 配置入口：**权限管理**（门户页面授权），不要另做一套「产销管理员」旁路 Tab。
- 菜单：拥有普通 **或** 管理任一 key 即可进页（同一路由 `/modelProdSales`）。
- **全局超级管理员**（文件库 `isManager`）：本页**无限制**，等同管理。
- 默认角色：带普通、**不带**管理（避免人人可汇总）。见 `PortalPageCatalog.defaultRolePageKeys()`。

### 3.2 后端判定

```
isManager(user) =
  全局超管
  OR portal 已授权 modelProdSalesManager
```

- 列表：`filterOwnUploaderUnlessManager` — 普通只见本人 `uploader_username`；管理见全部。
- 汇总 / 清空历史等：`requireManager`。
- 确认：只能确认**本人**直接生成或手改表；人+月唯一。
- **改名同步（会话硬约定）**：个人中心/管理员改姓名时，须同步 `excel_files.uploader_username`、`portal_user_role`、文件库冗余名、外发泰国管理员；并**吊销该用户全部 active token**（禁止只改 user 表、留下旧 token.username，否则 `/auth/me` 与写文件身份分裂，第四步「确认」会误判非本人）。

### 3.3 前端

- `getModelProdSalesPageManagerMe` → `mpsIsPageManager`。
- 汇总按钮 / 汇总弹窗操作：管理可见可点；普通隐藏或禁用，文案说明「可看终表历史、汇总由管理执行」。

---

## 4. 文件分类与列表归属

| category（常量） | 含义 | 主要出现位置 |
|------------------|------|----------------|
| `model_prod_sales_public` | 公共坑位 | 第一步 |
| `model_prod_sales_master` | 项目信息 | 第二步 |
| `model_prod_sales_personal` / `_hist` / `_bundle` | 填写 / 历史 / 月集成 | 第三步 |
| `model_prod_sales_formula` / `_data` | 直接生成区 | 第四步左 |
| `model_prod_sales_edited` | 手改区 | 第四步右 |
| `model_prod_sales_confirmed` | 已确认副本 | 第五步；汇总源 |
| `model_prod_sales_rollup` | 终表 | 第六步 |

删除：

- 已确认源：须先第五步「取消确认」。
- 公式/数据若被确认引用：禁止删。
- 删公式/数据时：同月同人的 `personal_bundle` 一并软删。

### 数据版公式口径（会话硬约定）

- 厂别表（产销1000 等）：按公式版求值后固化为数值或「-」。
- 「汇总」「集团汇总」：**保留活公式**（公式版 / 数据版生成时集团汇总内容一致，都是公式）。销售预测仍直链「项目」；其余类别 = SUM(厂别表)；集团差异行仍是减法。求值缓存随文件写出，手改厂别表后 Excel 重算。
- 第六步「汇总（纯数据）」叠表后仍会整理「集团汇总」Total/月度视图；厂别表落成数值。
- 代码：`ModelProdSalesFormulaValueFlattener` 只固化厂别表。

### 集团汇总 / 数值显示 / 项目视图（会话硬约定，2026-11-05）

- **千分位**：非百分比数量格 `#,##0;-#,##0;"-"`（整数+千分位，**不带小数点**）；百分比仍走 `0%`。含厂别/汇总/集团汇总动态列与项目库存类固定列。
- **页签色**：「项目」「汇总」工作表标签为浅灰（`#D9D9D9`）。OOXML `tabColor` 须写 **4 字节 AARRGGBB**（3 字节 RGB 会被 Excel/WPS 忽略）。
- **集团汇总**：
  - **清空/隐藏周列**（AT 及之后不进大纲，避免「-」落在 AT）。列组合：L1 项目信息 A–R（+/- 在 S）；L2 仅锚点月之前的历史月（默认折叠，+/- 挂在第一个近窗月）；锚点月及之后 + Total + 备注不进大纲、默认可见。
  - 扩套后重写顶部 Total：月列 SUMIF；桥接 Total=`SUM(月列)`。
  - 库存列「上月未开工单 / WIP / Module 库存 / VIM / 未清销售PO」：**暂不 SUM**（已撤回）。
- **汇总 Sheet Top Total**：与集团汇总对齐——桥接 Total=`SUM(本行月列)`；月/周仍 SUMIF；备注列不写公式。
- **厂别月度 / Total**：八项**一律**写 SUM 公式（含光学产能/模块-产能等原 empty 项，含锚点之前的月）；不得因判空跳过。光学产能/模块-产能/PMC：周先 0，月=`SUM(四周)`；桥接 Total=`SUM(月列)`。顶部第 2～9 行的月、Total 也是 SUM。数据版固化时月列和 Total 保留 SUM，不压成数值。
- **项目 / 填写模板视图**：隐藏 Excel 第 1～12 行；冻结至第 14 行。不只终表——填写模板生成、月集成对齐、`ensureProjectSheetMatchesFill`、生成下月、第四/六步产出均调用 `ModelProdSalesProjectSheetViewSupport`。

### 生成口径（会话硬约定，2026-10-19）

- 「项目」动态表头全是周，不再有月列；公式只引用周，不做月÷4。
- 分厂「瓶颈投产-物料」写成数值（生成时 = 项目原瓶颈 × 光学厂别比例）。「项目」瓶颈物料改为 SUM(1000/2000/5000/6000 同项目同周)。只把当月及之后的周格置灰并锁定，其它格子明确放开、可以填写；当月之前的周不锁。产销填写模板不锁、不置灰。
- 写入 Excel 的公式统一多行缩进（`ModelProdSalesExcelFormula`），POI 默认 setCellFormula 会丢掉换行，须走 setCellFormulaPreservingNewlines；重新生成后公式栏才可见错落。
- 厂别套来源：投产厂别比例有数，或销售预测括号厂别唯一命中（即使该厂比例为空也出套）。\n- 1000、2000、5000、6000 都生成；没有数据套的厂只留表头和顶部 Total。页签顺序固定为 1000、2000、5000、6000，5001 在最后，空表不改这个顺序。
- 项目信息列宽按 A–S：5,6,7,10,7,6,6,18,18,6,12,7,10,7,7,7,7,7,25（F 为 SM/MM，按短列 6）。A–R 可组合折叠，S（类别/业务分类）不进组。集团汇总边框与汇总一致（固定列细黑，月周区内灰外黑）。

### 周因子取周（会话硬约定，2026-11-03）

- **模块投入**：源周瓶颈 × 源周 Optics良率 × 源周 Module 厂别比例（|Optics 周期| 定源周）；**模块比例空/-/缺行按 0%**（与光学比例一致）。
- **模块产出**：源周模块投入 × 源周 Module良率（|Module 周期| 定源周；物料与良率同周）。
- **投产计划-DP**：销售按 lead 取源周；**光学良率取 DP 结果周**；**模块良率取销售周往前 |模周期|**；光学厂别比例仍取销售源周（空→0）。细则见 `ModelProdSales-项公式规则.md`。
- **良率、投产厂别显示**：格式固定 `0%`（看起来是整数百分比，100 显示成 100%）。底层小数有几位就留几位，不截断、不按两位收。抓取和公式用底层数值，不读显示文本。投产厂别空 /「-」/ 缺行按 0%。
- **集团汇总·销售预测**：月列 = SUM(各厂别同套的月)，不再用本表周列相加（周列会被清掉，按周求和会变成 0）。Total = SUM(本行月列)。顶部 Total 的月列仍 SUMIF 数据区。

### 飞书内置浏览器上传（会话硬约定，2026-11-03）

- UA 含 `Lark` / `Feishu` 时：本页所有上传入口禁用（公共坑位、项目信息、公式/数据版选 Excel、手改上传）。
- 页顶与生成弹窗展示引导条：说明公司 DLP 不给飞书进程解密；提供「复制上传链接」「用系统浏览器打开」。
- 外开链接带查询参数 `mpsUpload=public|master|mine|edited`，Chrome/Edge 打开后滚到对应上传区；`mine` 再弹出「上传并生成」对话框。浏览器安全限制下不能自动弹出系统选文件框。
- 消费深链后从地址栏去掉该参数，避免刷新反复弹窗。下载不拦截。
- 代码：`budget/src/utils/feishuInAppBrowser.js`、`FeishuUploadGuardBanner.vue`、`views/Home.vue`。

---

## 5. BN-DP 红规则（空 ≡ 0）

**口径**：厂别表（或无厂别时「汇总」）周列上，若  
`瓶颈投产-物料 > 投产计划-DP`（容差约 0.51），相关格**浅红底**，并返回提醒文案。

- **空或 0 都按 0 参与对比**（两侧皆然）；不是「空跳过」。
- 仅**周列**；月列 / Total / 备注不比。
- **按已选月版本限制**：只比对**该月及之后**的周（例：10 月版本不比对 9 月及更早周列如 `26/9/8`）。
- **不中断**生成；手改上传可弹窗二次确认后再入库（`acceptBnDpWarning`）。
- 新项目由用户在表里自行填写修改；系统只做强校验，**无**「增量新项目」按钮。生成产销表仍走第三步→月集成→现有差集/全量生成逻辑。
- 代码：`ModelProdSalesPlantBottleneckDpValidateSupport`。

手改确认文案须写清：「仅比对当月及之后周；空/0 按 0 对比」。

手改/确认/汇总/生成公式版上传表头不符时：**不要罗列缺列/多余列**；能反推则提示「目标月选错了」并给出建议月份；反推失败则提示「该文件的表头不对」。

### 第六步汇总口径（会话硬约定，2026-11-02）

- 「项目」新口径是锚点起 24 个月**全周**；**已确认旧表**仍可能是「近周 + 远月」。汇总校验须兼容：远月列不算多余；缺周但同月已有远月列则不报缺。
- 「集团汇总」：叠表时若来源已有则纵向叠套；**若来源都没有**，在叠好的「汇总」上调用 `ModelProdSalesGroupSummarySupport.buildFromSummary` 补建（与生成产销表同源），终表不得缺此 Sheet。

---

## 6. 「生成下月」（会话硬约定）

### 6.1 行为

- 入口：第四步**直接生成区**与**手改区**行内「生成下月」。
- 源：公式 / 数据 / 手改。
- 结果：**入库**到目标月（不是只下载）。
  - 公式/数据 → 直接生成区  
  - 手改 → 手改区  
- 成功后前端切到目标月并刷新列表；可顺带下载。
- **BN-DP**：按**目标月**做校验（仅比对该月及之后周）；超限则文件标红，并弹与手改上传同款红框（不阻断入库）。

### 6.2 滚动规则（摘要）

- 漂移：`项目汇总`、`产销汇总`、`产销xxxx`。
- 按**标准表头标签**对齐列（不绑死列号）。
- 项目汇总：近窗平移；新进近窗月列数量 **÷4** 拆四周；良率/周期/厂别比例**原样**。
- 公式：旧列→新列重写列引用（含跨表），**行号不变**；历史周按新月版本默认折叠。
- 代码：`ModelProdSalesFinalWorkbookRollSupport`。

### 6.3 异步：刷新不断、受理 ≠ 完成

| 要求 | 实现 |
|------|------|
| 刷新页面也不要停 | 后台线程执行 roll + 入库；`ModelProdSalesFinalGenerateGuard.KIND_ROLL_NEXT` 登记「生成中」 |
| 不要刚发请求就返回「完成」 | Controller 用 **`DeferredResult` 挂起到真正入库** 才 `Result.success` |
| 前端不要轮询 | 只 `await` 一次长请求；**禁止**为完成态做 `setInterval` 轮询 |
| 刷新中断等待 | 任务仍跑；提示「后台继续，稍后刷新列表」；列表接口可拼出 running 行 |

进行中行：

- 公式/数据 → `listIntegrateHistory` 顶置  
- 手改 → `listRollupSources`（`edited`）顶置  

超时：客户端等待可超时，但**不要取消**后台任务；提示用户稍后刷新。

---

## 7. 禁止前端假数据 / Demo Seed

- **不要**在前端 `seedLocalDemoDataIfNeeded` 或类似逻辑灌演示表。
- 刷新后空表 = 接口真实无数据；用假数据会掩盖「点刷新变空」等问题。
- 联调需要数据：走真实上传 / 生成链路。

---

## 8. UI / 交互约定

- **密度**：表格与工具条保持紧凑（接近历史截图水平），勿无故放大字号/行高。
- **整页刷新 vs 面板刷新**：行为应对齐真实接口；不要靠 seed 伪装「有数据」。
- **iframe / 滚轮**：嵌入管理中心时注意父页点击捕获与页内 `wheel`（避免滚不动）。
- **操作说明 / 泳道**：操作路径与规则逻辑拆两图；竖向泳道约定见 `.cursor/skills/vertical-swimlane-mindmap`。
- **操作说明书按钮**：浮在页内布局右上角（`mps-page-guide-fab`），不单独占行、不进壳/Main 顶栏。

---

## 9. Excel 特殊例外（填写模板）

一般导出「视觉分组」：**禁止**真合并单元格（用重复填充 + 边框），以免破坏筛选/排序。

**例外**：机种产销「生成填写模板」——项目信息列必须**真实纵向合并**。  
（与仓库内 Excel 格式化技能一致；改模板生成逻辑时勿改回伪合并。）

---

## 10. 异步任务登记（Guard）

`ModelProdSalesFinalGenerateGuard`（进程内；**重启清空**）：

| kind | 用途 | 列表出现位置 |
|------|------|----------------|
| `export_final` | 生成产销表进行中 | 直接生成区历史 |
| `rollup` | 汇总进行中 | 终表历史 |
| `roll_next` | 生成下月进行中 | 公式/数据→直接生成区；edited→手改源 |

行字段：`run_status=running`、`job_id`、`mode`、`period`、`mode_label` 含「生成中」。  
前端：`isRunningHistoryRow` → 禁用下载/确认/再生成等。

长任务参考：瓶颈集成的 `DeferredResult` + 独立线程池（挂起等待完成，非前端轮询）。

---

## 11. 改本域时检查清单

1. **权限**：新列表/写接口是否按普通仅本人、管理全量？汇总是否 `requireManager`？超管是否仍放行？  
2. **pageKey**：是否只走权限管理里的两个 key？管理是否包含普通能力？  
3. **BN-DP**：空/0 是否按 0？是否只标红提醒、手改是否可二次确认？  
4. **生成下月**：是否入库到正确分区？是否异步 + DeferredResult？前端是否**没有**完成态轮询？刷新是否仍能看到 running / 最终文件？  
5. **假数据**：是否引入了前端 seed？  
6. **确认/删除**：人+月唯一、已确认源不可直接删。  
7. **本地验证**：改 Java/yml 后重启 `poi-service`；前端热更新即可。

---

## 12. 相关文档

| 文档 | 内容 |
|------|------|
| 页内操作说明 / 泳道 HTML | 给业务同学的点哪里、规则总览 |
| `docs/ModelProdSales-week-month.md` | 周月轴、表头 |
| `docs/ModelProdSales-项公式规则.md` | 项级公式 |
| `docs/ModelProdSales-落周示例与验算.md` | 验算样例 |
| `docs/项目架构入门.md` | 整仓拓扑与登录 |

---

## 13. 自测记录（2026-10-12）

### 13.1 普通 / 管理（对本地 :8081 实打 HTTP）

脚本：`poi-service/scripts/verify_mps_roles_and_bndp.py`（账号 `mps_ord_verify` / `mps_mgr_verify`）。

| 用例 | 结果 |
|------|------|
| 超管 `managers/me` → isPageManager / hasManagerPage | PASS |
| 门户目录含 `modelProdSales` + `modelProdSalesManager` | PASS |
| 普通：isPageManager=false，hasOrdinaryPage=true，hasManagerPage=false | PASS |
| 普通调 `/rollup` → 拒绝「仅管理用户…」 | PASS |
| 管理（非超管）：isPageManager=true，hasOrdinaryPage=true，hasManagerPage=true | PASS |
| 普通 visible-pages 含普通、不含 Manager；管理含 Manager | PASS |

### 13.2 BN-DP（JUnit）

```text
mvn test -DskipTests=false -Dtest=ModelProdSalesPlantBottleneckDpValidateSupportTest,ModelProdSalesEditedUploadBnDpGateTest
```

| 用例 | 结果 |
|------|------|
| 瓶颈>DP 标红并 warnings | PASS |
| 瓶颈≤DP 无警告 | PASS |
| 月列/Total 不参与 | PASS |
| 无厂别时回落「汇总」 | PASS |
| **空瓶颈≡0**；瓶颈有值且 DP 空→0 仍超限 | PASS |
| 瓶颈=0 且 DP>0 不超限 | PASS |
| 表头通过后的手改闸门：`need_bn_dp_confirm` / accept 后放行 | PASS |

说明：手改 HTTP 上传还须先过标准表头；最小假 xlsx 会被表头校验拦住。业务闸门与空≡0 以 JUnit 为准（与 `uploadRollupEditedWorkbook` / 生成产销表同源 `PlantBottleneckDpValidateSupport`）。

---

## 14. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-10-12 | 初版：汇总会话约定（普通/管理 pageKey、BN-DP 空≡0、禁假数据、生成下月异步 DeferredResult 且前端不轮询、列表归属与 Guard） |
| 2026-10-12 | 补自测：HTTP 普通/管理；JUnit BN-DP + 手改闸门 |
| 2026-10-12 | 讨论公式层 BN≤DP：拍板**不改公式**，维持求值后标红+提醒 |
| 2026-10-19 | 数据版只固化厂别表；「汇总」「集团汇总」保留公式 |
| 2026-11-02 | 汇总兼容旧「项目」远月表头；来源无「集团汇总」时终表自动补建 |
| 2026-11-02 | 「项目」S 列（业务分类）列宽 22→25 |
| 2026-11-03 | 飞书内置浏览器禁用上传并引导外开 Chrome/Edge；链接带 mpsUpload 直达上传口 |
| 2026-11-03 | DP：光良率改取结果周、模良率取销售周-|模周期|；投入/产出明确源周对齐 |
| 2026-11-03 | 操作说明书「厂别表·每一类别」补取周对照表；规则泳道同步 |
| 2026-11-05 | 千分位整数无小数点；项目/汇总浅灰页签（ARGB）；集团汇总物理删周列+仅月列组合；库存 SUM 撤回；汇总 Top Total=`SUM(月)`；项目冻结/隐藏覆盖填写模板等各步 |
| 2026-11-05 | 「操作说明书」迁到页内右上，不再占用壳/Main 顶栏 |
| 2026-11-06 | 集团汇总销售预测月列改为 SUM(厂别月)，不再按本表周求和 |
